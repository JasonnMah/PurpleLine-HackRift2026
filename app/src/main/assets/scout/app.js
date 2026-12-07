(function () {
    'use strict';

    const { officeGoal, hdrGoal, purposeLabels, demos, money, evaluate, textInRegion } = window.ScoutEngine;
    const app = document.getElementById('app');
    const sheet = document.getElementById('finding');
    const toast = document.getElementById('toast');
    const native = window.ScoutAndroid;
    const icons = { match: '✓', danger: '!', check: '!', neutral: '•' };
    const lens = '<span class="lens" aria-hidden="true"><i></i></span>';
    const portOptions = ['HDMI', 'DisplayPort', 'USB-C'];
    const storageKey = 'scout-shopping-goal-v1';
    let goal = readGoal();
    let page = 'home';
    let editFrom = 'home';
    let screenshot = null;
    let scanTimer;
    let toastTimer;

    function escapeHtml(value) {
        return String(value).replace(/[&<>"']/g, character => ({
            '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
        })[character]);
    }

    function readGoal() {
        try {
            const saved = JSON.parse(localStorage.getItem(storageKey));
            if (saved && typeof saved.item === 'string' && saved.item.trim() && Object.hasOwn(purposeLabels, saved.purpose)
                && (saved.budget === null || Number.isInteger(saved.budget))
                && (saved.size === null || Number.isFinite(saved.size))
                && Array.isArray(saved.ports) && saved.ports.every(port => portOptions.includes(port))) return saved;
        } catch {
            // The demo also runs when storage is unavailable.
        }
        return { ...officeGoal };
    }

    function saveGoal(nextGoal) {
        goal = nextGoal;
        try {
            localStorage.setItem(storageKey, JSON.stringify(goal));
        } catch {
            // Keep the new goal for the current session.
        }
    }

    function showToast(text) {
        window.clearTimeout(toastTimer);
        toast.textContent = text;
        toast.hidden = false;
        toastTimer = window.setTimeout(() => { toast.hidden = true; }, 6500);
    }

    function show(next, html) {
        window.clearTimeout(scanTimer);
        if (sheet.open) sheet.close();
        page = next;
        app.innerHTML = html;
        window.scrollTo(0, 0);
    }

    function header(title, options = {}) {
        const { brand = false, extra = '', market = false } = options;
        const leading = brand
            ? '<div class="brand"><span class="brand-mark">' + lens + '</span><strong>Scout</strong></div>'
            : '<button class="icon-button" type="button" data-action="back" aria-label="Go back">‹</button>'
                + '<span class="topbar-title">' + escapeHtml(title) + '</span>';
        return `<header class="topbar${market ? ' market-header' : ''}">${leading}${extra ? `<div class="topbar-end">${extra}</div>` : ''}</header>`;
    }

    function goalLabels() {
        return [
            goal.item,
            purposeLabels[goal.purpose],
            goal.budget === null ? '' : money(goal.budget) + ' max',
            goal.size === null ? '' : goal.size + ' inches',
            ...goal.ports,
        ].filter(Boolean);
    }

    function home() {
        screenshot = null;
        show('home', header('', { brand: true }) + `
            <div class="screen">
                <section class="hero" aria-labelledby="home-title">
                    <span class="eyebrow">Shopee shopping guide</span>
                    <h1 id="home-title">What are you shopping for?</h1>
                    <p>Check a listing for product fit, payment warnings and voucher conditions.</p>
                </section>
                <section class="goal-card" aria-labelledby="current-goal">
                    <div class="goal-heading">
                        <h2 id="current-goal">Your shopping goal</h2>
                        <button class="text-button" type="button" data-action="edit">Edit goal</button>
                    </div>
                    <div class="tags">${goalLabels().map(label => `<span class="tag">${escapeHtml(label)}</span>`).join('')}</div>
                </section>
                <div class="stack">
                    <button class="button" type="button" data-action="demo">Try the guided demo <span class="arrow" aria-hidden="true">›</span></button>
                    <button class="button secondary" type="button" data-action="open-shopee">Open Shopee</button>
                    <button class="button secondary" type="button" data-action="pick">Scan a screenshot</button>
                </div>
                <section class="guide-box">
                    <h2>Check a real listing</h2>
                    <p>Take a screenshot of a listing in Shopee and share it to Scout or choose it here. Use a product page without personal or payment details.</p>
                </section>
            </div>`);
    }

    function editGoal(draft = goal) {
        show('goal', header('Shopping goal') + `
            <div class="screen">
                <h1>What should Scout look for?</h1>
                <div class="presets" aria-label="Example goals">
                    <button class="button light preset" data-action="office" type="button">Office monitor</button>
                    <button class="button light preset" data-action="hdr" type="button">HDR editing monitor</button>
                </div>
                <form id="goal-form" class="form">
                    <label class="field">Item
                        <input type="text" name="item" maxlength="48" required value="${escapeHtml(draft.item)}" placeholder="Monitor">
                    </label>
                    <label class="field">What will you use it for?
                        <select name="purpose">
                            ${Object.entries(purposeLabels).map(([key, label]) => `<option value="${key}"${draft.purpose === key ? ' selected' : ''}>${label}</option>`).join('')}
                        </select>
                    </label>
                    <div class="field-pair">
                        <label class="field">Budget (S$)
                            <input type="number" name="budget" min="0.01" max="100000" step="0.01" inputmode="decimal" value="${draft.budget === null ? '' : draft.budget / 100}" placeholder="Optional">
                        </label>
                        <label class="field">Screen size (inches)
                            <input type="number" name="size" min="1" max="99" step="0.1" inputmode="decimal" value="${draft.size ?? ''}" placeholder="Optional">
                        </label>
                    </div>
                    <fieldset class="port-options">
                        <legend>Required inputs <span class="option-label">(optional)</span></legend>
                        ${portOptions.map(port => `<label><input type="checkbox" name="ports" value="${port}"${draft.ports.includes(port) ? ' checked' : ''}> ${port}</label>`).join('')}
                    </fieldset>
                    <button class="button" type="submit">Save shopping goal</button>
                </form>
            </div>`);
    }

    function demoMarket() {
        show('demo', `<section class="market" aria-label="Demo marketplace">
            ${header('Market Lane', { extra: '<span class="tag">Demo market</span>', market: true })}
            <div class="goal-strip">
                <div><strong>${escapeHtml(goal.item)}</strong><span>${escapeHtml(purposeLabels[goal.purpose])}</span></div>
                <button class="text-button" type="button" data-action="edit">Switch goal</button>
            </div>
            <p class="scan-status" id="scan-status" role="status">Tap the purple bubble to check the listings you can see.</p>
            <div class="market-scroll" id="market-scroll">
                <div class="market-grid">
                    ${demos.map(listing => `<button type="button" class="listing-card" data-listing="${listing.id}">
                        <span class="product-art ${listing.artwork}" aria-hidden="true"><span class="monitor"><i></i></span></span>
                        <span class="listing-title">${listing.title}</span>
                        <span class="price">${escapeHtml(evaluate(listing, goal).info.priceText)}</span>
                        <span class="facts">${listing.facts}</span>
                    </button>`).join('')}
                </div>
            </div>
            <button type="button" class="bubble" id="scan-bubble" data-action="scan" aria-label="Check visible listings. Drag to move.">${lens}</button>
        </section>`);
        attachBubbleDrag(app.querySelector('#scan-bubble'));
    }

    function attachBubbleDrag(bubble) {
        let start;
        let dragged = false;
        bubble.addEventListener('pointerdown', event => {
            if (bubble.disabled || event.button !== 0) return;
            const box = bubble.getBoundingClientRect();
            start = { id: event.pointerId, x: event.clientX, y: event.clientY, left: box.left, top: box.top };
            dragged = false;
            bubble.setPointerCapture(event.pointerId);
        });
        bubble.addEventListener('pointermove', event => {
            if (!start || event.pointerId !== start.id) return;
            const dx = event.clientX - start.x;
            const dy = event.clientY - start.y;
            if (!dragged && Math.hypot(dx, dy) < 8) return;
            dragged = true;
            const frame = app.getBoundingClientRect();
            bubble.style.left = Math.max(8, Math.min(frame.width - bubble.offsetWidth - 8, start.left + dx - frame.left)) + 'px';
            bubble.style.top = Math.max(68, Math.min(frame.height - bubble.offsetHeight - 8, start.top + dy - frame.top)) + 'px';
            bubble.style.right = 'auto';
            bubble.style.bottom = 'auto';
        });
        bubble.addEventListener('pointerup', () => { start = null; });
        bubble.addEventListener('pointercancel', () => { start = null; dragged = false; });
        bubble.addEventListener('click', event => {
            if (!dragged || event.detail === 0) return;
            event.stopPropagation();
            dragged = false;
        });
    }

    function findingLabel(finding) {
        return `<span class="label ${finding.tone}"><span aria-hidden="true">${icons[finding.tone]}</span>${escapeHtml(finding.label)}</span>`;
    }

    function scanDemo() {
        const scroller = app.querySelector('#market-scroll');
        const frame = scroller.getBoundingClientRect();
        const bubble = app.querySelector('#scan-bubble');
        const status = app.querySelector('#scan-status');
        const cards = [...app.querySelectorAll('[data-listing]')];
        const visible = cards.filter(card => {
            const details = card.querySelector('.facts').getBoundingClientRect();
            const title = card.querySelector('.listing-title').getBoundingClientRect();
            return title.top >= frame.top && details.bottom <= frame.bottom;
        });
        if (visible.length === 0) {
            showToast('Scroll until you can see a listing’s name, price and details.');
            return;
        }
        status.textContent = 'Checking the visible demo listings…';
        bubble.classList.add('scanning');
        bubble.disabled = true;
        scanTimer = window.setTimeout(() => {
            for (const card of cards) {
                card.classList.remove('match', 'danger', 'check', 'neutral');
                delete card.dataset.scanned;
                card.querySelector('.label')?.remove();
                card.querySelector('.listing-evidence')?.remove();
            }
            for (const card of visible) {
                const finding = evaluate(demos.find(listing => listing.id === card.dataset.listing), goal);
                card.classList.add(finding.tone);
                card.dataset.scanned = 'true';
                const details = finding.info.evidence;
                const count = details.filter(item => item.found).length;
                card.insertAdjacentHTML('beforeend', findingLabel(finding)
                    + `<span class="listing-evidence">${count} of ${details.length} details found</span>`);
            }
            status.textContent = 'Scan complete. Tap a marked listing to see what Scout found.';
            bubble.classList.remove('scanning');
            bubble.disabled = false;
        }, 420);
    }

    function displayFinding(listing, sample, returnLabel) {
        const finding = evaluate(listing, goal);
        const { evidence, info } = finding;
        const count = info.evidence.filter(item => item.found).length;
        sheet.innerHTML = `<div class="sheet-content">
            <div class="sheet-handle" aria-hidden="true"></div>
            <div class="sheet-head">
                <div><span class="eyebrow">${sample ? 'Sample listing' : 'Shopee screenshot'}</span>
                <h2 id="finding-title">${escapeHtml(listing.title)}</h2>
                <p class="price">${escapeHtml(info.priceText)}</p></div>
                <button type="button" class="icon-button" data-action="close" aria-label="Close finding" autofocus>×</button>
            </div>
            ${findingLabel(finding)}
            <p class="sheet-detail">${escapeHtml(finding.description)}</p>
            <aside class="next-step ${finding.tone}"><strong>What to do next</strong>${escapeHtml(finding.next)}</aside>
            ${evidence.length ? `<details class="evidence"><summary>Show evidence</summary>
                <ul>${evidence.map(line => `<li>“${escapeHtml(line)}”</li>`).join('')}</ul></details>` : ''}
            ${info.voucher && finding.tone !== 'danger' ? `<section class="voucher">
                <strong>Voucher check</strong><small>${escapeHtml(info.voucher.evidence)}</small>
                <p>${escapeHtml(info.voucher.text)}</p></section>` : ''}
            <details class="evidence">
                <summary>Listing evidence · ${count} of ${info.evidence.length} details found</summary>
                <dl>${info.evidence.map(item => `<div><dt>${escapeHtml(item.label)}</dt><dd>${escapeHtml(item.value)}</dd></div>`).join('')}</dl>
                <p class="evidence-note">Product authenticity remains unverified.</p>
            </details>
            <button class="button" type="button" data-action="close">${escapeHtml(returnLabel)}</button>
        </div>`;
        sheet.showModal();
    }

    function screenshotPage() {
        show('screenshot', header('Scan a listing') + `<div class="screen">
            <h1>Choose one listing</h1>
            <p class="lede">Drag a box around its title, price and details.</p>
            <div class="snapshot-frame selecting" id="snapshot">
                <img id="screen-image" alt="Your Shopee screenshot" draggable="false">
                <button type="button" class="snapshot-selection" aria-label="Open the finding for this listing" data-action="snapshot-finding" disabled hidden></button>
            </div>
            <button type="button" class="button" data-action="scan-region" disabled>Check selected listing</button>
            <button type="button" class="button secondary" data-action="full-image">My screenshot shows one listing</button>
            <button type="button" class="text-button" data-action="pick">Choose another screenshot</button>
        </div>`);
        const frame = app.querySelector('#snapshot');
        frame.querySelector('img').src = screenshot.image;
        let start;
        const point = event => {
            const rect = frame.getBoundingClientRect();
            const clamp = value => Math.max(0, Math.min(1, value));
            return { x: clamp((event.clientX - rect.left) / rect.width), y: clamp((event.clientY - rect.top) / rect.height) };
        };
        frame.addEventListener('pointerdown', event => {
            if (event.target.closest('button:not(:disabled)') || event.button !== 0) return;
            start = point(event);
            setRegion({ left: start.x, top: start.y, right: start.x, bottom: start.y });
            frame.setPointerCapture(event.pointerId);
        });
        frame.addEventListener('pointermove', event => {
            if (!start) return;
            const end = point(event);
            setRegion({ left: Math.min(start.x, end.x), right: Math.max(start.x, end.x),
                top: Math.min(start.y, end.y), bottom: Math.max(start.y, end.y) });
        });
        frame.addEventListener('pointerup', () => { start = null; });
        frame.addEventListener('pointercancel', () => { start = null; });
    }

    function setRegion(region) {
        screenshot.region = region;
        screenshot.listing = null;
        const marker = app.querySelector('.snapshot-selection');
        marker.className = 'snapshot-selection';
        marker.disabled = true;
        marker.hidden = false;
        marker.style.left = region.left * 100 + '%';
        marker.style.top = region.top * 100 + '%';
        marker.style.width = (region.right - region.left) * 100 + '%';
        marker.style.height = (region.bottom - region.top) * 100 + '%';
        app.querySelector('[data-action="scan-region"]').disabled = region.right - region.left < .06 || region.bottom - region.top < .04;
    }

    function scanRegion() {
        if (!screenshot?.region) return;
        const text = textInRegion(screenshot.lines, screenshot.region);
        if (!text.trim()) {
            showToast('Scout couldn’t read any text here. Select a larger area or try a clearer screenshot.');
            return;
        }
        screenshot.listing = { title: 'Selected listing', text };
        const marker = app.querySelector('.snapshot-selection');
        marker.classList.add(evaluate(screenshot.listing, goal).tone);
        marker.disabled = false;
        displayFinding(screenshot.listing, false, 'Back to screenshot');
    }

    function back() {
        if (sheet.open) {
            sheet.close();
            return true;
        }
        if (page === 'goal' && editFrom === 'demo') demoMarket();
        else if (page !== 'home') home();
        else return false;
        return true;
    }

    app.addEventListener('submit', event => {
        if (event.target.id !== 'goal-form') return;
        event.preventDefault();
        const form = new FormData(event.target);
        const item = form.get('item').trim();
        if (!item) {
            showToast('Enter the item you want to find.');
            return;
        }
        saveGoal({
            item,
            purpose: form.get('purpose'),
            budget: form.get('budget') === '' ? null : Math.round(Number(form.get('budget')) * 100),
            size: form.get('size') === '' ? null : Number(form.get('size')),
            ports: form.getAll('ports'),
        });
        if (editFrom === 'demo') demoMarket();
        else home();
    });

    app.addEventListener('click', event => {
        const button = event.target.closest('button');
        if (!button || button.disabled) return;
        if (button.dataset.listing) {
            if (!button.dataset.scanned) {
                showToast('Tap the purple bubble to check this listing first.');
                return;
            }
            displayFinding(demos.find(listing => listing.id === button.dataset.listing), true, 'Back to listings');
            return;
        }
        switch (button.dataset.action) {
            case 'back': back(); break;
            case 'demo': demoMarket(); break;
            case 'edit': editFrom = page; editGoal(); break;
            case 'office': editGoal(officeGoal); break;
            case 'hdr': editGoal(hdrGoal); break;
            case 'scan': scanDemo(); break;
            case 'open-shopee':
                if (native) native.openShopee();
                else showToast('Open the Android app to launch Shopee from Scout.');
                break;
            case 'pick':
                if (native) native.pickScreenshot();
                else showToast('Open the Android app to read screenshots from your phone.');
                break;
            case 'scan-region': scanRegion(); break;
            case 'full-image':
                setRegion({ top: 0, left: 0, right: 1, bottom: 1 });
                scanRegion();
                break;
            case 'snapshot-finding':
                if (screenshot?.listing) displayFinding(screenshot.listing, false, 'Back to screenshot');
                break;
        }
    });
    sheet.addEventListener('click', event => {
        if (event.target.closest('[data-action="close"]')) sheet.close();
    });

    window.scoutNative = {
        back,
        imageLoading() {
            screenshot = null;
            show('loading', header('Shopee screenshot') + '<div class="screen"><h1>Reading the screenshot…</h1><p class="lede" role="status">Scout is looking for text on your phone.</p></div>');
        },
        imageReady(image, lines) {
            if (page !== 'loading') return;
            if (!image.startsWith('data:image/jpeg;base64,') || !Array.isArray(lines)) return;
            screenshot = { image, lines, region: null, listing: null };
            screenshotPage();
        },
        showError(message) {
            if (page === 'loading') home();
            showToast(message);
        },
    };
    home();
})();
