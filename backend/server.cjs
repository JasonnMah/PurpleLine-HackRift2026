'use strict';

const http = require('node:http');
const { downloadPage } = require('./download.cjs');
const gemini = require('./gemini.cjs');

const MAX_IMAGE_BYTES = 1_000_000;
const MAX_REQUEST_BYTES = 4_100_000;
const MAX_CHECK_RESPONSE_BYTES = 256_000;
const MAX_PRICE_RESPONSE_BYTES = 2_000_000;
const SEARCH_ENDPOINT = 'https://www.searchapi.io/api/v1/search';
const BRAND_SCOPES = ['www.jbl.com.sg/', 'store.sony.com.sg/products/', 'www.apple.com/sg/shop/', 'www.samsung.com/sg/'];

// The whole Gemini check, including retries, must finish before the app gives up (24 s).
const CHECK_BUDGET_MS = 21_000;
const ATTEMPT_LIMIT_MS = 11_000;
const MIN_ATTEMPT_MS = 2_500;
const RETRY_PAUSE_MS = 600;

class RelayError extends Error {
    // hint: 'permanent' means retrying can't help (a rejected key or request).
    // 'switch_model' means the same model won't help but another one might (quota, unknown model).
    constructor(status, code, hint = '') {
        super(code);
        this.status = status;
        this.code = code;
        this.hint = hint;
    }
}

function reply(response, status, value) {
    response.writeHead(status, {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
        'X-Content-Type-Options': 'nosniff',
    });
    response.end(JSON.stringify(value));
}

async function readJson(stream, limit) {
    const chunks = [];
    let size = 0;
    for await (const chunk of stream) {
        size += chunk.length;
        if (size > limit) throw new RelayError(413, 'too_large');
        chunks.push(chunk);
    }
    return JSON.parse(Buffer.concat(chunks, size).toString('utf8'));
}

async function readImages(request) {
    if ((request.headers['content-type'] || '').split(';')[0].trim().toLowerCase() !== 'application/json') {
        throw new RelayError(415, 'expected_json');
    }
    if (Number(request.headers['content-length']) > MAX_REQUEST_BYTES) throw new RelayError(413, 'too_large');
    let body;
    try {
        body = await readJson(request.iterator({ destroyOnReturn: false }), MAX_REQUEST_BYTES);
    } catch (error) {
        if (error instanceof RelayError) throw error;
        throw new RelayError(400, 'invalid_images');
    }
    if (!Array.isArray(body?.images) || Object.keys(body).length !== 1 || body.images.length < 1 || body.images.length > 3) {
        throw new RelayError(400, 'invalid_images');
    }
    return body.images.map(data => {
        if (typeof data !== 'string' || data.length > Math.ceil(MAX_IMAGE_BYTES / 3) * 4) {
            throw new RelayError(400, 'invalid_images');
        }
        const bytes = Buffer.from(data, 'base64');
        if (bytes.length < 4 || bytes.length > MAX_IMAGE_BYTES || bytes.toString('base64') !== data
                || bytes[0] !== 0xff || bytes[1] !== 0xd8 || bytes[2] !== 0xff) {
            throw new RelayError(400, 'invalid_images');
        }
        return { mime_type: 'image/jpeg', data };
    });
}

function limiter(perMinute, perDay) {
    let minute = 0;
    let day = 0;
    let thisMinute = 0;
    let thisDay = 0;
    let active = 0;
    const clients = new Map();
    return address => {
        const now = Date.now();
        const minuteBucket = Math.floor(now / 60_000);
        const dayBucket = Math.floor(now / 86_400_000);
        if (minute !== minuteBucket) {
            minute = minuteBucket;
            thisMinute = 0;
            clients.clear();
        }
        if (day !== dayBucket) {
            day = dayBucket;
            thisDay = 0;
        }
        if (thisDay >= perDay) throw new RelayError(429, 'quota');
        const clientRequests = clients.get(address) || 0;
        if (active >= 3 || thisMinute >= perMinute || clientRequests >= 8) throw new RelayError(429, 'throttled');
        clients.set(address, clientRequests + 1);
        thisMinute++;
        thisDay++;
        active++;
        return () => { active--; };
    };
}

async function callProvider(fetcher, url, options, maxResponseBytes, timeoutMs = 18_000) {
    try {
        const result = await fetcher(url, { ...options, redirect: 'error', signal: AbortSignal.timeout(timeoutMs) });
        if (!result.ok) {
            if (result.body) await result.body.cancel();
            if (result.status === 429) throw new RelayError(429, 'quota', 'switch_model');
            if (result.status === 504) throw new RelayError(504, 'timeout');
            if (result.status === 404) throw new RelayError(503, 'unavailable', 'switch_model');
            if (result.status === 400 || result.status === 401 || result.status === 403) {
                throw new RelayError(503, 'unavailable', 'permanent');
            }
            throw new RelayError(503, 'unavailable');
        }
        return await readJson(result.body, maxResponseBytes);
    } catch (error) {
        if (error instanceof RelayError && error.status !== 413) throw error;
        if (error.name === 'TimeoutError' || error.name === 'AbortError') throw new RelayError(504, 'timeout');
        throw new RelayError(503, 'unavailable');
    }
}

/**
 * Asks Gemini to read the screenshots. A busy model is common, so a failed attempt is retried once on
 * the same model after a short pause and then once on the fallback model. Rejected keys or requests
 * stop at once. Everything must fit in the time budget so the app still gets an answer.
 */
async function checkWithFallback({ fetcher, key, images, model, thinkingLevel, fallbackModel, sleep, log }) {
    const fallbackDiffers = fallbackModel && fallbackModel !== model;
    const attempts = [
        { model, thinkingLevel },
        { model, thinkingLevel },
        fallbackDiffers ? { model: fallbackModel, thinkingLevel: '' } : { model, thinkingLevel },
    ];
    const deadline = Date.now() + CHECK_BUDGET_MS;
    let last = new RelayError(503, 'unavailable');
    let skipModel = '';
    for (let index = 0; index < attempts.length; index++) {
        const attempt = attempts[index];
        if (attempt.model === skipModel) continue;
        if (index > 0 && attempt.model === attempts[index - 1].model) await sleep(RETRY_PAUSE_MS);
        const remaining = deadline - Date.now();
        if (remaining < MIN_ATTEMPT_MS) break;
        try {
            const result = await callProvider(fetcher, gemini.ENDPOINT, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key, 'Api-Revision': gemini.API_REVISION },
                body: JSON.stringify(gemini.requestBody(images, attempt.model, attempt.thinkingLevel)),
            }, MAX_CHECK_RESPONSE_BYTES, Math.min(ATTEMPT_LIMIT_MS, remaining));
            try {
                return gemini.evidenceFrom(result);
            } catch {
                // An answer that isn't valid evidence is worth another try.
                throw new RelayError(503, 'unavailable');
            }
        } catch (error) {
            last = error instanceof RelayError ? error : new RelayError(503, 'unavailable');
            log('check_retry', last.status);
            if (last.hint === 'permanent') break;
            if (last.hint === 'switch_model') skipModel = attempt.model;
        }
    }
    throw last;
}

function shoppingUrl(params) {
    const engine = params.get('engine');
    const query = params.get('q') || '';
    if (!query.trim() || query.length > 240 || /[\x00-\x1f\x7f]/.test(query)
            || (engine !== 'google_shopping' && (engine !== 'google'
                || !BRAND_SCOPES.some(scope => query.startsWith(`site:${scope} `))))) {
        throw new RelayError(400, 'invalid_price_query');
    }
    const url = new URL(SEARCH_ENDPOINT);
    url.search = new URLSearchParams({ engine, q: query, gl: 'sg', hl: 'en' });
    if (engine === 'google_shopping') url.searchParams.set('condition', 'new');
    return url;
}

function createRelay({ geminiKey, model = gemini.DEFAULT_MODEL, thinkingLevel = '', fallbackModel = '',
    searchKey = '', apkUrl = '', perMinute = 12, perDay = 100, fetcher = fetch, log = () => {},
    sleep = ms => new Promise(resolve => setTimeout(resolve, ms)) }) {
    // With no fallback configured, a busy primary model falls back to the fastest default model.
    const backupModel = fallbackModel || gemini.DEFAULT_MODEL;
    const admit = limiter(perMinute, perDay);
    const landing = downloadPage(apkUrl);
    return http.createServer({ requestTimeout: 15_000, headersTimeout: 10_000 }, async (request, response) => {
        let finishRequest;
        try {
            const url = new URL(request.url, 'http://localhost');
            if (request.method === 'GET' && url.pathname === '/') {
                response.writeHead(200, {
                    'Content-Type': 'text/html; charset=utf-8',
                    'Cache-Control': 'no-store',
                    'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'",
                    'X-Content-Type-Options': 'nosniff',
                });
                return response.end(landing);
            }
            if (request.method === 'GET' && url.pathname === '/health') return reply(response, 200, { ready: !!geminiKey });
            const check = request.method === 'POST' && url.pathname === '/v1/check';
            const prices = request.method === 'GET' && url.pathname === '/v1/prices';
            if (!check && !prices) return reply(response, 404, { error: 'not_found' });
            response.once('finish', () => log(check ? 'check' : 'prices', response.statusCode));
            if ((check && !geminiKey) || (prices && !searchKey)) throw new RelayError(503, 'unavailable');
            finishRequest = admit(request.socket.remoteAddress);
            if (check) {
                const images = await readImages(request);
                reply(response, 200, await checkWithFallback({
                    fetcher, key: geminiKey, images, model, thinkingLevel, fallbackModel: backupModel, sleep, log,
                }));
            } else {
                const result = await callProvider(fetcher, shoppingUrl(url.searchParams), {
                    headers: { Authorization: `Bearer ${searchKey}`, Accept: 'application/json' },
                }, MAX_PRICE_RESPONSE_BYTES);
                const list = url.searchParams.get('engine') === 'google' ? 'organic_results' : 'shopping_results';
                reply(response, 200, { [list]: Array.isArray(result[list]) ? result[list] : [] });
            }
        } catch (error) {
            if (!request.complete) response.setHeader('Connection', 'close');
            if (!response.destroyed) {
                const failure = error instanceof RelayError ? error : new RelayError(503, 'unavailable');
                reply(response, failure.status, { error: failure.code });
            }
        } finally {
            if (finishRequest) finishRequest();
        }
    });
}

if (require.main === module) {
    const host = process.env.SCOUT_RELAY_HOST || '127.0.0.1';
    const port = Number(process.env.PORT || 8787);
    const limit = (name, fallback) => {
        const value = Number(process.env[name]);
        return Number.isSafeInteger(value) && value > 0 ? value : fallback;
    };
    createRelay({
        geminiKey: (process.env.GEMINI_API_KEY || '').trim(),
        model: process.env.GEMINI_MODEL || gemini.DEFAULT_MODEL,
        thinkingLevel: process.env.GEMINI_THINKING_LEVEL || '',
        fallbackModel: process.env.GEMINI_FALLBACK_MODEL || '',
        searchKey: (process.env.SEARCHAPI_API_KEY || '').trim(),
        apkUrl: process.env.SCOUT_APK_URL || '',
        perMinute: limit('SCOUT_RELAY_PER_MINUTE', 12),
        perDay: limit('SCOUT_RELAY_PER_DAY', 100),
        log: (route, status) => console.info(`${route} ${status}`),
    }).listen(port, host, () => console.info(`Scout relay listening on ${host}:${port}`));
}

module.exports = { createRelay };
