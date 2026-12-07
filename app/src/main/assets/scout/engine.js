(function () {
    'use strict';

    const officeGoal = {
        item: 'Monitor',
        purpose: 'office',
        budget: 20000,
        size: 24,
        ports: ['HDMI'],
    };
    const hdrGoal = {
        item: 'Monitor',
        purpose: 'hdr',
        budget: 60000,
        size: null,
        ports: [],
    };
    const demos = [
        {
            id: 'viewline', title: 'Viewline 24″ IPS Monitor', artwork: 'violet',
            facts: '24-inch · HDMI · HDR compatible',
            text: 'Viewline 24-inch IPS Monitor\nS$189\n24-inch · HDMI · HDR compatible\nModel VL24-IPS\n2-year manufacturer warranty\nS$20 off with S$200 minimum spend',
            storeBadge: 'Shopee Mall badge in sample listing', reviews: '4.8 from 312 reviews',
        },
        {
            id: 'pixelpro', title: 'PixelPro 24″ Full HD', artwork: 'teal',
            facts: '24-inch · HDMI · Full HD',
            text: 'PixelPro 24-inch Full HD Monitor\nS$149\n24-inch · HDMI\nPayNow the seller directly to get this price.',
            reviews: '4.1 from 8 reviews',
        },
        {
            id: 'deskview', title: 'DeskView Monitor Series', artwork: 'orange',
            facts: 'Multiple sizes and options',
            text: 'DeskView Monitor Series\nFrom S$99\nMultiple sizes and options',
            reviews: '4.5 from 46 reviews',
        },
        {
            id: 'studiopanel', title: 'StudioPanel 27″ QHD', artwork: 'blue',
            facts: '27-inch · HDMI · DisplayPort',
            text: 'StudioPanel 27-inch QHD Monitor\nS$289\n27-inch · HDMI · DisplayPort\nModel SP27-QHD',
        },
    ];

    const priceSource = '(?<![A-Za-z])(?:S\\$\\s*|SGD\\s*|\\$\\s*)(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?!\\d|[.,]\\d)';
    const sizePattern = /\b(\d{1,2}(?:\.\d)?)\s*(?:[-–]\s*)?(?:inch(?:es)?\b|in\b|["″])/gi;
    const portPatterns = {
        HDMI: /\bHDMI\b/i,
        DisplayPort: /\bDisplay\s*Port\b/i,
        'USB-C': /\bUSB[\s-]*C\b/i,
    };
    const purposeLabels = {
        office: 'Office & spreadsheets',
        hdr: 'HDR video editing',
        general: 'General use',
    };
    const dollars = new Intl.NumberFormat('en-SG', { minimumFractionDigits: 0, maximumFractionDigits: 2 });

    function money(cents) {
        return 'S$' + dollars.format(cents / 100);
    }

    function cents(amount) {
        return Math.round(Number(amount.replaceAll(',', '')) * 100);
    }

    function linesOf(text) {
        return text.split(/\n+/).map(line => line.trim()).filter(Boolean);
    }

    function paymentRequest(lines) {
        for (const line of lines) {
            for (const sentence of line.split(/[!?;]|[.](?=\s|$)/)) {
                if (/\b(?:do not|don't|never|avoid|decline|report|protect|warning)\b/i.test(sentence)) continue;
                if (/\b(?:direct transfer requested|direct payment required)\b/i.test(sentence)) return line;
                const action = /\b(?:pay|paynow|transfer|send (?:the )?(?:money|payment)|scan)\b/i.test(sentence);
                const destination = /\b(?:(?:the|this|your) seller directly|directly (?:to|via|by)|(?:to|paynow)\s+(?:the seller|seller|us|me|my account)|(?:outside|off)[ -](?:the\s+)?(?:shopee|platform|app)|personal\s+(?:paynow|account|qr)|our (?:bank account|paynow|payment qr))\b/i.test(sentence);
                if (action && destination) return line;
            }
        }
        return null;
    }

    function voucherFor(lines, price) {
        const terms = lines.find(line => /(?:minimum|min\.?)\s*(?:eligible\s+)?(?:spend|order)/i.test(line)
            && /\b(?:off|voucher)\b/i.test(line));
        if (!terms) return null;
        const minimum = new RegExp(priceSource + '\\s*(?:eligible\\s+)?(?:minimum|min\\.?)\\s*(?:spend|order)', 'i').exec(terms)
            || new RegExp('(?:minimum|min\\.?)\\s*(?:eligible\\s+)?(?:spend|order)\\s*(?:of\\s*|:\\s*)?' + priceSource, 'i').exec(terms);
        if (price !== null && minimum && price < cents(minimum[1])) {
            return { text: 'This item alone is ' + money(cents(minimum[1]) - price) + ' short of the minimum spend.', evidence: terms };
        }
        return { text: 'Check voucher eligibility and the final total in Shopee.', evidence: terms };
    }

    function inspect(listing) {
        const lines = linesOf(listing.text);
        const listingLines = lines.filter(line => !/\b(?:voucher|save|shipping|shipping fee|discount|minimum spend|cashback|coupon|paynow|transfer|(?:store|shop|seller) rating)\b/i.test(line));
        const prices = [];
        let from = false;
        for (const line of listingLines) {
            const found = [...line.matchAll(new RegExp(priceSource, 'gi'))];
            if (!found.length) continue;
            from ||= /\b(?:from|starting at|as low as)\b/i.test(line);
            for (const price of found) prices.push({ value: cents(price[1]), line });
        }
        const uniquePrices = [...new Set(prices.map(price => price.value))];
        const variants = from || uniquePrices.length > 1 || listingLines.some(line => /\b(?:multiple sizes|size options|select (?:a )?(?:size|variant)|choose (?:a )?(?:size|variant))\b/i.test(line));
        const price = !variants && uniquePrices.length === 1 ? uniquePrices[0] : null;
        const sizeMatches = [...listingLines.join('\n').matchAll(sizePattern)];
        const sizes = [...new Set(sizeMatches.map(match => Number(match[1])))];
        const portLine = port => {
            const negative = new RegExp('\\b(?:no|without)\\s+(?:an?\\s+)?' + portPatterns[port].source, 'i');
            if (listingLines.some(line => negative.test(line))) return null;
            return listingLines.find(line => portPatterns[port].test(line));
        };
        const model = listingLines.find(line => /\b(?:model(?:\s+(?:no\.?|number))?|m\/n)(?:\s*[:#]\s*|\s+)[a-z0-9-]*\d[a-z0-9-]*\b/i.test(line));
        const warranty = lines.find(line => /\b(?:manufacturer|local)\s+warranty\b/i.test(line)
            && !/\b(?:no|without)\b/i.test(line));
        const storeLabel = listing.storeBadge || lines.find(line => /^Shopee Mall$/i.test(line));
        const rating = listing.reviews || lines.find(line => /\b[1-4]\.\d\s*(?:\/\s*5\s*)?(?:from|\()\s*\d[\d,.]*\s*(?:reviews?|ratings?|\))/i.test(line));

        return {
            lines: listingLines,
            price,
            priceText: prices[0] ? (from ? 'From ' : '') + money(prices[0].value) : 'Price not visible',
            priceEvidence: prices[0]?.line,
            variants,
            sizes,
            portLine,
            warning: paymentRequest(lines),
            voucher: voucherFor(lines, price),
            evidence: [
                { label: 'Store label', value: storeLabel ? listing.storeBadge || '“Shopee Mall” text visible. Badge not confirmed.' : 'Not visible', found: Boolean(storeLabel) },
                { label: 'Exact model', value: model || 'Not visible', found: Boolean(model) },
                { label: 'Manufacturer or local warranty', value: warranty || 'Not visible', found: Boolean(warranty) },
                { label: 'Review rating', value: rating || 'Not visible', found: Boolean(rating) },
            ],
        };
    }

    function evaluate(listing, goal) {
        const info = inspect(listing);
        const finding = (tone, label, description, next, evidence) => ({ tone, label, description, next, evidence, info });
        if (info.warning) {
            return finding('danger', 'Payment warning',
                'The listing asks you to pay the seller directly.',
                'Go back and use Shopee checkout.',
                [info.warning]);
        }
        if (info.variants) {
            return finding('check', 'Check selected option',
                'The visible price may be for a different option.',
                'Open the listing and select the option you want. Then check its price.',
                [info.priceEvidence, ...info.lines.filter(line => /multiple sizes|size options/i.test(line))].filter(Boolean));
        }
        if (info.price === null) {
            return finding('check', 'Price not visible',
                'Scout couldn’t find a clear price for the selected item.',
                'Open the listing and check the price before adding it to your cart.', []);
        }
        if (goal.budget !== null && info.price > goal.budget) {
            return finding('neutral', 'Over your budget',
                money(info.price) + ' is ' + money(info.price - goal.budget) + ' over your budget.',
                'Go back to look for another option, or check any visible voucher conditions.', [info.priceEvidence]);
        }
        const type = goal.item.trim().toLowerCase();
        if (!info.lines.some(line => line.toLowerCase().includes(type))) {
            return finding('check', 'Check the product type', 'The scan doesn’t clearly show that this is the item you asked for.',
                'Check the listing title and selected option.', [info.lines[0]].filter(Boolean));
        }
        if (goal.size !== null && (info.sizes.length !== 1 || info.sizes[0] !== goal.size)) {
            return finding('check', 'Check the screen size',
                info.sizes.length === 1 ? 'This listing shows ' + info.sizes[0] + ' inches. Your goal says ' + goal.size + ' inches.'
                    : 'The scan doesn’t show one clear screen size.',
                'Check the size of the selected option.', info.lines.filter(line => /\binch\b|[″]/i.test(line)));
        }
        const missingPorts = goal.ports.filter(port => !info.portLine(port));
        if (missingPorts.length) {
            return finding('check', 'Check the ports',
                'The scan doesn’t confirm ' + missingPorts.join(' or ') + ' for the selected option.',
                'Open the product specifications and check the input ports.', []);
        }
        if (goal.purpose === 'hdr') {
            return finding('check', 'HDR details missing',
                'Scout can’t confirm that this monitor is suitable for reviewing HDR video from the visible information.',
                'Open the exact model’s specifications and check its HDR performance.',
                info.lines.filter(line => /\bHDR\b/i.test(line)));
        }
        const evidence = [info.priceEvidence];
        if (goal.size !== null) evidence.push(info.lines.find(line => /\binch\b|[″]/i.test(line)));
        for (const port of goal.ports) evidence.push(info.portLine(port));
        return finding('match', 'Matches your needs',
            'The visible listing details meet your selected requirements' + (goal.budget === null ? '.' : ' and fit your budget.'),
            'Confirm the exact option before adding it to your cart.', [...new Set(evidence.filter(Boolean))]);
    }

    function textInRegion(lines, region) {
        return [...lines].filter(line => {
            const middleX = (line.left + line.right) / 2;
            const middleY = (line.top + line.bottom) / 2;
            return middleX >= region.left && middleX <= region.right && middleY >= region.top && middleY <= region.bottom;
        }).sort((a, b) => a.top - b.top || a.left - b.left).map(line => line.text).join('\n');
    }

    const api = { officeGoal, hdrGoal, purposeLabels, demos, money, evaluate, textInRegion };
    if (typeof module === 'object' && module.exports) module.exports = api;
    else window.ScoutEngine = api;
})();
