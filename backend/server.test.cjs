'use strict';

const assert = require('node:assert/strict');
const { once } = require('node:events');
const { request } = require('node:http');
const { test } = require('node:test');
const { createRelay } = require('./server.cjs');
const { evidenceFrom } = require('./gemini.cjs');

const image = number => Buffer.from([0xff, 0xd8, 0xff, number]).toString('base64');
const evidence = { screen_type: 'listing', listed_item: 'Example speaker', seller_name: 'Example shop' };

async function start(t, options) {
    const server = createRelay({ geminiKey: 'backend-test-only', ...options }).listen(0, '127.0.0.1');
    await once(server, 'listening');
    t.after(() => { server.closeAllConnections(); return new Promise(resolve => server.close(resolve)); });
    return `http://127.0.0.1:${server.address().port}`;
}

function check(baseUrl, body) {
    return fetch(`${baseUrl}/v1/check`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    });
}

test('The public landing page links to the configured HTTPS APK without serving a provider key', async t => {
    const baseUrl = await start(t, { apkUrl: 'https://downloads.example/scout.apk?version=1&platform=android' });
    const result = await fetch(baseUrl);
    assert.equal(result.status, 200);
    assert.match(result.headers.get('content-type'), /^text\/html/);
    const page = await result.text();
    assert(page.includes('href="https://downloads.example/scout.apk?version=1&amp;platform=android"'));
    assert(!page.includes('backend-test-only'));

    const unconfigured = await start(t, { apkUrl: 'javascript:alert(1)' });
    const pageWithoutApk = await (await fetch(unconfigured)).text();
    assert(!pageWithoutApk.includes('href='));
});

test('Check forwards ordered views with server-owned Gemini settings and returns only evidence', async t => {
    const images = [image(1), image(2), image(3)];
    let sent;
    const baseUrl = await start(t, {
        thinkingLevel: 'low',
        fetcher: async (url, options) => {
            sent = { url, headers: options.headers, body: JSON.parse(options.body) };
            return Response.json({ output_text: JSON.stringify(evidence), internal: 'backend-test-only' });
        },
    });
    const result = await check(baseUrl, { images });
    assert.equal(result.status, 200);
    assert.equal(result.headers.get('cache-control'), 'no-store');
    assert.deepEqual(await result.json(), evidence);
    assert.equal(sent.url, 'https://generativelanguage.googleapis.com/v1beta/interactions');
    assert.equal(sent.headers['x-goog-api-key'], 'backend-test-only');
    assert.equal(sent.body.response_format.mime_type, 'application/json');
    const schema = sent.body.response_format.schema;
    assert(schema.properties.screen_type.enum.includes('shop_profile'));
    assert(schema.required.includes('listing_title'));
    assert(schema.required.includes('price_search_variant_unclear'));
    assert.equal(sent.body.generation_config.thinking_level, 'low');
    assert.equal(sent.body.store, false);
    assert.match(sent.body.input[0].text, /same listing and option/);
    assert.deepEqual(sent.body.input.slice(1).map(part => part.data), images);
    assert(sent.body.input.slice(1).every(part => part.type === 'image' && part.mime_type === 'image/jpeg'));
});

test('Check rejects prompt overrides and invalid, excessive or non-JPEG uploads before calling Gemini', async t => {
    let calls = 0;
    const baseUrl = await start(t, { fetcher: async () => { calls++; } });
    for (const body of [{ images: [] }, { images: [image(1)], model: 'other' },
        { images: [image(1), image(2), image(3), image(4)] }, { images: ['not-a-jpeg'] }]) {
        assert.equal((await check(baseUrl, body)).status, 400);
    }
    // An oversized Content-Length is rejected before the client sends the body.
    const oversized = request(`${baseUrl}/v1/check`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Content-Length': '4200000' },
        signal: AbortSignal.timeout(3_000),
    });
    const reply = once(oversized, 'response');
    oversized.end();
    const [response] = await reply;
    assert.equal(response.statusCode, 413);
    response.resume();
    assert.equal(calls, 0);
});

test('Check reports quota and availability separately and strips provider errors', async t => {
    let providerStatus;
    const baseUrl = await start(t, {
        sleep: async () => {},
        fetcher: async () => Response.json({ error: { message: 'private provider details' } }, { status: providerStatus }),
    });
    for (const [status, error] of [[429, 'quota'], [503, 'unavailable'], [504, 'timeout'], [403, 'unavailable']]) {
        providerStatus = status;
        const result = await check(baseUrl, { images: [image(1)] });
        assert.equal(result.status, status === 403 ? 503 : status);
        assert.deepEqual(await result.json(), { error });
    }
});

const busy = () => Response.json({ error: { message: 'high demand' } }, { status: 503 });
const answer = () => Response.json({ output_text: JSON.stringify(evidence) });

test('A busy Gemini answer is retried once on the same model before the check fails', async t => {
    const calls = [];
    const baseUrl = await start(t, {
        sleep: async () => {},
        fetcher: async (url, options) => {
            calls.push(JSON.parse(options.body).model);
            return calls.length === 1 ? busy() : answer();
        },
    });
    const result = await check(baseUrl, { images: [image(1)] });
    assert.equal(result.status, 200);
    assert.deepEqual(await result.json(), evidence);
    assert.deepEqual(calls, ['gemini-3.5-flash-lite', 'gemini-3.5-flash-lite']);
});

test('A model that stays busy falls back to the default model without the primary thinking level', async t => {
    const calls = [];
    const retried = [];
    const baseUrl = await start(t, {
        model: 'gemini-4-hydrogen',
        thinkingLevel: 'low',
        sleep: async () => {},
        log: (route, status) => { if (route === 'check_retry') retried.push(status); },
        fetcher: async (url, options) => {
            const body = JSON.parse(options.body);
            calls.push({ model: body.model, thinking: body.generation_config?.thinking_level });
            return body.model === 'gemini-4-hydrogen' ? busy() : answer();
        },
    });
    const result = await check(baseUrl, { images: [image(1)] });
    assert.equal(result.status, 200);
    assert.deepEqual(await result.json(), evidence);
    assert.deepEqual(calls, [
        { model: 'gemini-4-hydrogen', thinking: 'low' },
        { model: 'gemini-4-hydrogen', thinking: 'low' },
        { model: 'gemini-3.5-flash-lite', thinking: undefined },
    ]);
    assert.deepEqual(retried, [503, 503]);
});

test('A configured fallback model is used instead of the default', async t => {
    const calls = [];
    const baseUrl = await start(t, {
        model: 'gemini-4-hydrogen',
        fallbackModel: 'gemini-4-neon',
        sleep: async () => {},
        fetcher: async (url, options) => {
            const model = JSON.parse(options.body).model;
            calls.push(model);
            return model === 'gemini-4-neon' ? answer() : busy();
        },
    });
    assert.equal((await check(baseUrl, { images: [image(1)] })).status, 200);
    assert.equal(calls.at(-1), 'gemini-4-neon');
});

test('A model out of quota skips the same-model retry and tries the fallback', async t => {
    const calls = [];
    const baseUrl = await start(t, {
        model: 'gemini-4-hydrogen',
        sleep: async () => {},
        fetcher: async (url, options) => {
            const model = JSON.parse(options.body).model;
            calls.push(model);
            return model === 'gemini-4-hydrogen' ? Response.json({}, { status: 429 }) : answer();
        },
    });
    assert.equal((await check(baseUrl, { images: [image(1)] })).status, 200);
    assert.deepEqual(calls, ['gemini-4-hydrogen', 'gemini-3.5-flash-lite']);
});

test('A rejected key or request is not retried', async t => {
    let calls = 0;
    const baseUrl = await start(t, {
        sleep: async () => {},
        fetcher: async () => { calls++; return Response.json({}, { status: 403 }); },
    });
    const result = await check(baseUrl, { images: [image(1)] });
    assert.equal(result.status, 503);
    assert.deepEqual(await result.json(), { error: 'unavailable' });
    assert.equal(calls, 1);
});

test('An answer that is not valid evidence is retried', async t => {
    let calls = 0;
    const baseUrl = await start(t, {
        sleep: async () => {},
        fetcher: async () => {
            calls++;
            return calls === 1 ? Response.json({ output_text: 'This looks fine to me.' }) : answer();
        },
    });
    const result = await check(baseUrl, { images: [image(1)] });
    assert.equal(result.status, 200);
    assert.deepEqual(await result.json(), evidence);
    assert.equal(calls, 2);
});

test('Every attempt fails with a plain unavailable error after three tries', async t => {
    let calls = 0;
    const baseUrl = await start(t, {
        model: 'gemini-4-hydrogen',
        sleep: async () => {},
        fetcher: async () => { calls++; return busy(); },
    });
    const result = await check(baseUrl, { images: [image(1)] });
    assert.equal(result.status, 503);
    assert.deepEqual(await result.json(), { error: 'unavailable' });
    assert.equal(calls, 3);
});

test('The relay stops sending requests when its daily demo limit is reached', async t => {
    let calls = 0;
    const baseUrl = await start(t, {
        perDay: 1,
        fetcher: async () => { calls++; return Response.json({ output_text: JSON.stringify(evidence) }); },
    });
    assert.equal((await check(baseUrl, { images: [image(1)] })).status, 200);
    const second = await check(baseUrl, { images: [image(2)] });
    assert.equal(second.status, 429);
    assert.deepEqual(await second.json(), { error: 'quota' });
    assert.equal(calls, 1);
});

test('Price search sends the server key to the fixed provider and limits the query', async t => {
    let call;
    const baseUrl = await start(t, {
        searchKey: 'price-test-only',
        fetcher: async (url, options) => {
            call = { url, headers: options.headers };
            return Response.json({ shopping_results: [{ title: 'Speaker' }], search_metadata: 'price-test-only' });
        },
    });
    assert.equal((await fetch(`${baseUrl}/v1/prices?engine=google&q=site:unlisted.example+Speaker`)).status, 400);
    assert.equal(call, undefined);
    const result = await fetch(`${baseUrl}/v1/prices?engine=google_shopping&q=Speaker&gl=us&condition=used`);
    assert.deepEqual(await result.json(), { shopping_results: [{ title: 'Speaker' }] });
    assert.equal(call.url.origin, 'https://www.searchapi.io');
    assert.equal(call.url.searchParams.get('gl'), 'sg');
    assert.equal(call.url.searchParams.get('condition'), 'new');
    assert.equal(call.headers.Authorization, 'Bearer price-test-only');
});

test('Evidence parser reads the final API text and ignores thought steps', () => {
    assert.deepEqual(evidenceFrom({ steps: [
        { type: 'thought', content: [{ type: 'text', text: 'private reasoning' }] },
        { type: 'model_output', content: [{ type: 'text', text: `\`\`\`json\n${JSON.stringify(evidence)}\n\`\`\`` }] },
    ] }), evidence);
    assert.throws(() => evidenceFrom({ steps: [] }));
});
