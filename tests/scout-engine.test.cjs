const test = require('node:test');
const assert = require('node:assert/strict');
const { officeGoal, hdrGoal, demos, evaluate, textInRegion } = require('../app/src/main/assets/scout/engine');

const [viewline, pixelpro, deskview] = demos;

test('the shopping goal changes fit without changing payment warnings', () => {
    assert.equal(evaluate(viewline, officeGoal).label, 'Matches your needs');
    assert.equal(evaluate(viewline, hdrGoal).label, 'HDR details missing');
    for (const goal of [officeGoal, hdrGoal]) {
        const result = evaluate(pixelpro, goal);
        assert.equal(result.label, 'Payment warning');
        assert.deepEqual(result.evidence, ['PayNow the seller directly to get this price.']);
    }
});

test('a starting price prompts variant selection instead of confirming fit', () => {
    const result = evaluate(deskview, officeGoal);
    assert.equal(result.label, 'Check selected option');
    assert.equal(result.info.price, null);
    assert.equal(result.info.evidence.find(item => item.label === 'Store label').value, 'Not visible');
});

test('voucher minimum uses the item price, with no claim to voucher eligibility', () => {
    const result = evaluate(viewline, officeGoal);
    assert.equal(result.info.price, 18900);
    assert.equal(result.info.voucher.text, 'This item alone is S$11 short of the minimum spend.');
});

test('a warning or a normal platform-payments note does not become a seller payment request', () => {
    const listing = { text: '24-inch monitor · HDMI\nS$189.\nDo not pay the seller directly.' };
    const result = evaluate(listing, officeGoal);
    assert.equal(result.info.warning, null);
    assert.equal(result.label, 'Matches your needs');
});

test('a payment warning takes priority even when the product price is missing or over budget', () => {
    const result = evaluate({ text: 'Monitor\nS$349\nPlease transfer the payment to our bank account.' }, officeGoal);
    assert.equal(result.label, 'Payment warning');
    assert.equal(evaluate({ text: 'Monitor\nDirect transfer requested' }, officeGoal).label, 'Payment warning');
});

test('multiple prices and conflicting specs never count as a confirmed match', () => {
    assert.equal(evaluate({ text: 'Monitor · HDMI · 24-inch\nS$199\nS$189' }, officeGoal).label, 'Check selected option');
    assert.equal(evaluate({ text: 'Monitor · HDMI · 24-inch\nS$189\nNo HDMI input' }, officeGoal).label, 'Check the ports');
    assert.equal(evaluate({ text: 'Monitor · HDMI · 24-inch\nUS$100' }, officeGoal).label, 'Price not visible');
});

test('marketplace badge text is distinguished from a confirmed badge', () => {
    const result = evaluate({ text: 'Shopee Mall\n24-inch monitor · HDMI\nS$189' }, officeGoal);
    assert.match(result.info.evidence[0].value, /text visible.*Badge not confirmed/);
});

test('screenshot selection uses text from only the chosen listing, in reading order', () => {
    const lines = [
        { text: 'S$189', left: .04, right: .15, top: .4, bottom: .46 },
        { text: 'Pay the seller directly', left: .64, right: .91, top: .39, bottom: .44 },
        { text: '24-inch monitor · HDMI', left: .04, right: .33, top: .2, bottom: .26 },
    ];
    const region = { left: 0, right: .49, top: .1, bottom: .51 };
    const text = textInRegion(lines, region);
    assert.equal(text, '24-inch monitor · HDMI\nS$189');
    assert.equal(evaluate({ text }, officeGoal).label, 'Matches your needs');
});
