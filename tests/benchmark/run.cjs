#!/usr/bin/env node
// Scam benchmark. Sends every screenshot in tests/benchmark/images to Gemini with the same prompt,
// schema and model as the app, then reports detection rates and latency.
//
// Usage (Node 18 or later, from the repo root):
//   node tests/benchmark/run.cjs
//
// Needs GEMINI_API_KEY in .env (or the environment) and tests/benchmark/labels.csv.
// labels.csv has a header row "file,label". label is "scam" or "legit".
'use strict';

const fs = require('node:fs');
const path = require('node:path');

const root = path.resolve(__dirname, '..', '..');
const benchDir = __dirname;
const imagesDir = path.join(benchDir, 'images');
const labelsFile = path.join(benchDir, 'labels.csv');
const spec = JSON.parse(fs.readFileSync(path.join(root, 'app', 'src', 'main', 'assets', 'scam_check.json'), 'utf8'));
const ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/interactions';
const API_REVISION = '2026-05-20';

function readEnv() {
    const env = {};
    const file = path.join(root, '.env');
    if (!fs.existsSync(file)) return env;
    for (const raw of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
        const line = raw.trim();
        if (!line || line.startsWith('#') || !line.includes('=')) continue;
        const at = line.indexOf('=');
        let value = line.slice(at + 1).trim();
        if (value.length >= 2 && /^["']/.test(value) && value.endsWith(value[0])) value = value.slice(1, -1);
        env[line.slice(0, at).trim()] = value;
    }
    return env;
}

function readLabels() {
    if (!fs.existsSync(labelsFile)) {
        throw new Error(`Missing ${path.relative(root, labelsFile)}. Copy labels.example.csv and list your screenshots.`);
    }
    const rows = fs.readFileSync(labelsFile, 'utf8').split(/\r?\n/).map(line => line.trim()).filter(Boolean);
    return rows.slice(1).map((row, index) => {
        const [file, label] = row.split(',').map(cell => cell.trim());
        if (!file || !['scam', 'legit'].includes(label)) {
            throw new Error(`labels.csv line ${index + 2}: expected "file,scam" or "file,legit"`);
        }
        const full = path.join(imagesDir, file);
        if (!fs.existsSync(full)) throw new Error(`labels.csv line ${index + 2}: ${file} is not in images/`);
        return { file, label, full };
    });
}

function mimeType(file) {
    const ext = path.extname(file).toLowerCase();
    if (ext === '.png') return 'image/png';
    if (ext === '.webp') return 'image/webp';
    return 'image/jpeg';
}

function modelText(body) {
    if (typeof body.output_text === 'string' && body.output_text.trim()) return body.output_text;
    const text = (body.steps || [])
        .filter(step => step.type === 'model_output')
        .flatMap(step => step.content || [])
        .filter(part => part.type === 'text')
        .map(part => part.text)
        .join('');
    if (!text) throw new Error('No model output in response');
    return text;
}

async function check(item, key, model, thinkingLevel) {
    const request = {
        model,
        system_instruction: spec.system_instruction,
        input: [
            { type: 'text', text: spec.user_prompt },
            { type: 'image', mime_type: mimeType(item.file), data: fs.readFileSync(item.full).toString('base64') },
        ],
        response_format: { type: 'text', mime_type: 'application/json', schema: spec.schema },
        store: false,
    };
    if (thinkingLevel) request.generation_config = { thinking_level: thinkingLevel };
    const started = performance.now();
    const response = await fetch(ENDPOINT, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key, 'Api-Revision': API_REVISION },
        body: JSON.stringify(request),
        signal: AbortSignal.timeout(30_000),
    });
    const latencyMs = Math.round(performance.now() - started);
    const body = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(`HTTP ${response.status} ${body.error?.message || ''}`.trim());
    const answer = JSON.parse(modelText(body).trim().replace(/^```(?:json)?\s*|\s*```$/g, ''));
    return { verdict: verdictFor(answer), latencyMs };
}

// Match the app's VerdictParser policy for the same structured evidence.
function verdictFor(answer) {
    const { screen_type: screen } = answer;
    const text = key => typeof answer[key] === 'string' ? answer[key].trim() : '';
    const rating = answer.seller_rating;
    const count = answer.seller_rating_count;
    const hasRating = Number.isFinite(rating) && rating >= 0 && rating <= 5;
    const hasCount = Number.isInteger(count) && count >= 0 && count <= 2147483647;
    if (text('phishing_request')) return 'red';
    if (screen === 'message') return 'yellow';
    if (!['listing', 'seller_chat', 'checkout'].includes(screen)) return 'yellow';
    if (text('payment_request') || text('contact_request')) return 'red';
    if (screen !== 'listing') return 'yellow';
    const price = text('price');
    const reference = text('price_reference');
    const priceFlag = price && reference && price.toLowerCase() !== reference.toLowerCase();
    const sellerFlag = (hasRating && rating < 3) || (hasCount && count < 3) || text('seller_recent');
    if (priceFlag && sellerFlag) return 'red';
    if (priceFlag || sellerFlag || !price) return 'yellow';
    const itemIdentified = ['product', 'accessory'].includes(answer.listing_kind)
        && text('listed_item') && text('item_evidence');
    const shopEvidence = text('store_badge') || (hasRating && rating >= 4.5 && hasCount && count >= 10);
    return itemIdentified && shopEvidence ? 'green' : 'yellow';
}

function percentile(values, p) {
    if (!values.length) return null;
    const sorted = [...values].sort((a, b) => a - b);
    return sorted[Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1)];
}

function rate(count, total) {
    return total ? `${count}/${total} (${Math.round((100 * count) / total)}%)` : 'n/a';
}

async function main() {
    const env = { ...process.env, ...readEnv() };
    const key = (env.GEMINI_API_KEY || '').trim();
    if (!key) throw new Error('GEMINI_API_KEY is empty. Add it to .env first.');
    const model = env.GEMINI_MODEL || 'gemini-3.5-flash-lite';
    const thinkingLevel = env.GEMINI_THINKING_LEVEL || '';
    const items = readLabels();
    console.log(`Checking ${items.length} screenshots with ${model}${thinkingLevel ? ` (thinking ${thinkingLevel})` : ''}…\n`);

    const results = [];
    for (const item of items) {
        try {
            const result = await check(item, key, model, thinkingLevel);
            results.push({ ...item, ...result });
            console.log(`${item.label.padEnd(5)}  ${result.verdict.padEnd(6)}  ${String(result.latencyMs).padStart(5)} ms  ${item.file}`);
        } catch (error) {
            results.push({ ...item, verdict: 'error', error: error.message });
            console.log(`${item.label.padEnd(5)}  error   ${item.file}: ${error.message}`);
        }
    }

    const scams = results.filter(r => r.label === 'scam' && r.verdict !== 'error');
    const legit = results.filter(r => r.label === 'legit' && r.verdict !== 'error');
    const latencies = results.filter(r => r.latencyMs).map(r => r.latencyMs);
    const summary = {
        model,
        thinkingLevel: thinkingLevel || 'default',
        ranAt: new Date().toISOString(),
        screenshots: results.length,
        errors: results.filter(r => r.verdict === 'error').length,
        scamsMarkedRed: rate(scams.filter(r => r.verdict === 'red').length, scams.length),
        scamsWarned: rate(scams.filter(r => r.verdict !== 'green').length, scams.length),
        legitMarkedGreen: rate(legit.filter(r => r.verdict === 'green').length, legit.length),
        legitFalseAlarms: rate(legit.filter(r => r.verdict === 'red').length, legit.length),
        medianLatencyMs: percentile(latencies, 50),
        p95LatencyMs: percentile(latencies, 95),
    };

    console.log('\nScams marked red (stop):          ', summary.scamsMarkedRed);
    console.log('Scams warned (red or yellow):      ', summary.scamsWarned);
    console.log('Genuine listings marked green:     ', summary.legitMarkedGreen);
    console.log('Genuine listings marked red:       ', summary.legitFalseAlarms);
    console.log('Median / p95 time:                 ', `${summary.medianLatencyMs} ms / ${summary.p95LatencyMs} ms`);
    if (summary.errors) console.log('Failed calls (not counted above):  ', summary.errors);

    const outDir = path.join(benchDir, 'results');
    fs.mkdirSync(outDir, { recursive: true });
    const outFile = path.join(outDir, `results-${summary.ranAt.replace(/[:.]/g, '-')}.json`);
    fs.writeFileSync(outFile, JSON.stringify({ summary, results: results.map(({ full, ...rest }) => rest) }, null, 2));
    console.log(`\nSaved ${path.relative(root, outFile)}`);
}

main().catch(error => {
    console.error(error.message);
    process.exitCode = 1;
});
