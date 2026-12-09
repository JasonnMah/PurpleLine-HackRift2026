'use strict';

const spec = require('./scam_check.json');

const ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/interactions';
const API_REVISION = '2026-05-20';
const DEFAULT_MODEL = 'gemini-3.5-flash-lite';

function requestBody(images, model, thinkingLevel) {
    let prompt = spec.user_prompt;
    if (images.length > 1) prompt += '\n\n' + spec.multiple_images_prompt;
    const body = {
        model,
        system_instruction: spec.system_instruction,
        input: [{ type: 'text', text: prompt }, ...images.map(image => ({ type: 'image', ...image }))],
        response_format: { type: 'text', mime_type: 'application/json', schema: spec.schema },
        store: false,
    };
    if (thinkingLevel) body.generation_config = { thinking_level: thinkingLevel };
    return body;
}

function evidenceFrom(body) {
    const direct = typeof body.output_text === 'string' ? body.output_text.trim() : '';
    const text = direct || (body.steps || [])
        .filter(step => step.type === 'model_output')
        .flatMap(step => step.content || [])
        .filter(part => part.type === 'text' && typeof part.text === 'string')
        .map(part => part.text)
        .join('');
    const evidence = JSON.parse(text.trim().replace(/^```(?:json)?\s*|\s*```$/g, ''));
    if (!spec.schema.properties.screen_type.enum.includes(evidence?.screen_type)) {
        throw new Error('The model returned no screen classification');
    }
    return evidence;
}

module.exports = { API_REVISION, DEFAULT_MODEL, ENDPOINT, evidenceFrom, requestBody };
