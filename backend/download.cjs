'use strict';

function downloadLink(value) {
    try {
        const url = new URL(value);
        if (url.protocol === 'https:' && !url.username && !url.password) {
            return url.href.replaceAll('&', '&amp;').replaceAll('"', '&quot;');
        }
    } catch {
        // The app download becomes available once the release is attached.
    }
    return '';
}

function downloadPage(apkUrl) {
    const link = downloadLink(apkUrl);
    return `<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Download Scout for Android</title>
<style>
  :root { font-family: system-ui, sans-serif; color: #211731; background: #f7f2fb; }
  body { margin: 0; padding: 12vh 1.25rem 2rem; }
  main { max-width: 32rem; margin: auto; background: #fff; padding: clamp(1.5rem, 6vw, 3rem); border: 1px solid #d9cce8; border-radius: 1.5rem; }
  h1 { color: #4d1fbb; font-size: 2.75rem; margin: 0; }
  p { font-size: 1.0625rem; line-height: 1.6; }
  a { display: inline-block; margin: .5rem 0; padding: .875rem 1.25rem; border-radius: .75rem; color: #fff; background: #4d1fbb; font-weight: 700; }
  a:focus-visible { outline: 3px solid #211731; outline-offset: 4px; }
</style>
<main>
  <h1>Scout</h1>
  <p>Check a screenshot for signs of a scam or a risky shopping listing.</p>
  ${link ? `<a href="${link}">Download Scout APK</a>
  <p>Android 8.0 or newer. If Android asks, allow your browser to install this download.</p>
  <p>Open Scout and upload a screenshot, or choose a practice example under <strong>More options</strong>. AI checks require internet access.</p>`
        : '<p>The Android download is being prepared.</p>'}
</main>
</html>`;
}

module.exports = { downloadPage };
