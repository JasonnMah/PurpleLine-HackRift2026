# Scout handover

Last updated: 7 December 2026. Nothing in this handover is committed to git yet.

## What Scout is

Scout is a scam check for older and first-time online shoppers in Singapore, built for HackRift 2026 (Community, Trust and Resilience). A purple **Check** pill floats over any app. When the shopper taps it, Scout takes one picture of the screen and checks it for scam warning signs. It then shows a large traffic-light verdict and reads it aloud. On yellow and red verdicts, **Ask family to check** sends the warning and the screenshot to a saved family member on WhatsApp.

The pitch is that Scout is an independent guide on the shopper's side. Platform assistants like Shopee's Migoo are built to sell, and they can't follow a scammer who moves the chat to WhatsApp. Scout works over any app.

Scope agreed with the team:
- **Scam signs checked:** requests to pay or chat outside the app, prices that look too good to be true, and new or unproven sellers.
- **Family escalation:** a pre-filled WhatsApp message with the screenshot.
- **Language:** English only, with large text and read-aloud.
- **Out of scope:** fake checkout and dark-pattern detection, fake-review detection, two-way family approval, other languages, and product-fit matching (the old monitor and budget features).

## Current status

| Area | Status |
|---|---|
| Floating pill over other apps | Works on the emulator (Android 16) |
| Screen capture on tap | Works on the emulator. The pill hides itself before the picture is taken |
| Offline basic check (on-device text reading and rules) | Works. Tested with the practice examples and the home screen |
| Gemini AI check | Built and unit-tested, **but never run against the real API**. Needs a key in `.env` |
| Verdict screen, read-aloud, Back to close | Works. Read-aloud audio wasn't heard on the emulator |
| Ask family to check | The share-sheet fallback works. Opening WhatsApp straight to the contact hasn't been tested (no WhatsApp on the emulator) |
| Practice examples (3 drawn screens) | Work |
| Choose or share a screenshot | Built, not tested on a device |
| Unit tests | 17 pass (`gradlew testDebugUnitTest`) |
| Benchmark script | Runs. Stops with a clear message when there's no key. No benchmark results yet |
| User test | A sheet is ready. Not run yet |

## Next steps, in order

1. **Add the key and test the AI check.** Copy `.env.example` to `.env`, set `GEMINI_API_KEY`, rebuild and install. Run the three practice examples. Expect red, red, green.
2. **Test on a real phone** with Shopee, Carousell and WhatsApp installed. Check the pill over live listings and seller chats. Also check that **Ask family to check** opens the saved contact's chat.
3. **Run the 20-screenshot benchmark** (see `tests/benchmark/README.md`). If accuracy is weak, try `GEMINI_MODEL=gemini-4-hydrogen` with `GEMINI_THINKING_LEVEL=low` and compare. Put the numbers in the pitch deck.
4. **Run the user test** with 3 to 5 older shoppers (see `docs/user-test-sheet.md`). Record scams spotted before and after, and one quote.
5. **Commit.** Check that `.env` isn't staged. Also decide whether to commit `gradlew`, `gradlew.bat` and `gradle/wrapper/`. These were already untracked before this work, and they're needed to build from the command line.
6. **After HackRift,** delete the Gemini key in Google AI Studio.

## Set up and run

- **Requirements:** Android Studio with JDK 17 or later and Android SDK 35. The phone or emulator must run Android 8.0 (API 26) or later. Node 18 or later is needed for the benchmark.
- **Key:** set it in `.env` at the repo root. Gradle reads it at build time into `BuildConfig`, so rebuild after any change.
- **Build:** `gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
- **Test:** `gradlew testDebugUnitTest`.
- **First run on a phone:** tap **Turn on the Check pill**, allow **Display over other apps**, allow notifications, then choose **Share entire screen**.

### `.env` settings

| Name | Default | Meaning |
|---|---|---|
| `GEMINI_API_KEY` | empty | Without a key, Scout only does the offline basic check |
| `GEMINI_MODEL` | `gemini-3.5-flash-lite` | The fastest model. `gemini-2.5-flash` is deprecated |
| `GEMINI_THINKING_LEVEL` | empty (the model's default) | For example `low` for `gemini-4-hydrogen` |

## How it works

```
Shopper taps the Check pill (PillService, a floating window over other apps)
  → pill hides, Scout takes one frame from the screen capture
  → ScamAnalyzer
       → screen all black? → "Scout can't see this screen" (the app blocks capture)
       → key set? → GeminiClient → Interactions API, structured JSON → VerdictParser
       → no key or the call failed? → ML Kit reads the text on the phone → LocalCheck rules
  → VerdictPanel shown in a full-screen overlay (ResultLayer) and read aloud (Speaker)
  → "Ask family to check" → FamilyShare → WhatsApp with the message and screenshot
```

Safety rules built into the code:
- **The offline check never shows green.** It can only spot requests to pay or chat outside the app, not price or seller problems.
- **A green answer that lists warning signs is shown as yellow.**
- **Missing or invalid AI fields fall back to cautious wording.**
- **"Can't check" results are always yellow and tell the shopper not to pay yet.**

## File map

All Java files are in `app/src/main/java/sg/purpleline/scout/`.

| File | Purpose |
|---|---|
| `MainActivity.java` | Setup screen: turn the pill on or off, save the family contact, practice examples, choose or share a screenshot |
| `PillService.java` | Foreground service. Runs screen capture, the draggable pill, the verdict overlay and the stop notification |
| `ScamAnalyzer.java` | Picks the AI check or the offline check. Detects blocked (black) screens |
| `GeminiClient.java` | HTTP call to the Gemini Interactions API. Turns failures into plain notes such as "no internet" or "service busy" |
| `VerdictParser.java` | Reads Gemini's JSON into a `Verdict` and fails towards caution |
| `LocalCheck.java` | Offline rules for PayNow, bank transfer, deposit, WhatsApp, Telegram, phone-number and link lures |
| `Verdict.java` | The result model, its labels and the spoken text |
| `VerdictPanel.java`, `ResultLayer.java`, `Ui.java` | Large high-contrast verdict card, the dimmed full-screen layer that Back closes, and shared styles |
| `Speaker.java` | Text-to-speech (English, slightly slower than normal) |
| `FamilyShare.java`, `FamilyMessage.java` | Saves the contact, builds the message, opens WhatsApp or falls back to the share sheet, cleans up the shared screenshot |
| `DemoSamples.java` | Draws the three practice screens for a made-up shop called "ShopLane" |
| `Images.java` | Image decoding, resizing, JPEG output and the black-screen check |

Other files:

| File | Purpose |
|---|---|
| `app/src/main/assets/scam_check.json` | **The AI prompt, warning-sign rules and JSON schema.** The app and the benchmark both read it. Edit this to tune the AI |
| `app/build.gradle` | `.env` loader, `BuildConfig` fields, dependencies (a Kotlin BOM fixes an ML Kit and androidx.core clash) |
| `app/src/main/AndroidManifest.xml` | Permissions (internet, overlay, screen-capture service, notifications), the share-screenshot intent, FileProvider |
| `app/src/test/java/sg/purpleline/scout/` | JUnit tests for the offline rules, the parser, the request format and the family message |
| `tests/benchmark/` | `run.cjs` benchmark, an example labels file and instructions. Images, labels and results are ignored by git |
| `docs/user-test-sheet.md` | Script and results table for the senior user test |
| `.env.example` | Template for `.env` |

Removed: the old WebView UI (`app/src/main/assets/scout/`) and `tests/scout-engine.test.cjs`. The useful part of that code, the "pay the seller directly" detector, now lives in `LocalCheck.java`.

## Decisions and why

| Decision | Reason |
|---|---|
| Use a floating pill plus on-demand screen capture, not an Accessibility Service | Works over any app with a one-time consent. It avoids the sensitive Accessibility permission, and the shopper controls when a picture is taken |
| Use the Gemini Interactions API with `store: false` | Google recommends it for new projects, and `store: false` asks Google not to keep screenshots |
| Default to `gemini-3.5-flash-lite` | `gemini-2.5-flash` is deprecated. Flash-Lite is the fastest option, which matters for a pill |
| Key in `.env` built into the APK | The team chose this as a demo shortcut. The key can be extracted from the APK. The fix is a small backend proxy |
| Native Android views instead of the WebView | One verdict card is shared by the overlay and the app, which is simpler and steadier on stage |
| A full-screen pause overlay | Makes the shopper stop and read before carrying on |
| Practice screens drawn in code | The demo works offline with no real scam screenshots, and it doesn't copy any real marketplace's design |

## Known limitations and risks

- **API key exposure:** the key can be extracted from the APK. Don't publish the APK, and delete the key after the event.
- **Privacy:** each tap sends one screenshot to Google. The app tells the shopper not to tap it on screens with card numbers, passwords or OTPs.
- **Blocked apps:** banking and payment apps often block screen capture. Scout then says it can't see the screen.
- **Screen sharing can stop:** Android may end the sharing session, for example when the user taps the system "stop sharing" chip. The pill then stops and asks the shopper to turn it on again in Scout.
- **Rotation:** capture is sized when the pill starts, so landscape screens may come out scaled or letterboxed.
- **WhatsApp direct chat** relies on an undocumented WhatsApp option (`jid`). If it fails, WhatsApp opens and the shopper picks the contact.
- **AI accuracy is unmeasured** until the benchmark runs. Scout can't verify that a product is genuine, and the app says so on every verdict.
- **Singapore scam patterns weren't checked against official sources.** The Singapore Police Force and ScamShield e-commerce scam pages returned 404 during research. The rules come from well-known patterns.

## Testing tips

- The development tool's PowerShell terminal sometimes returned before a command finished, or showed no output. Write output to a file and read the file.
- PowerShell scripts are blocked on this PC by its execution policy, so run commands inline.
- To grant permissions on an emulator without tapping through Settings:
  - `adb shell appops set sg.purpleline.scout SYSTEM_ALERT_WINDOW allow`
  - `adb shell pm grant sg.purpleline.scout android.permission.POST_NOTIFICATIONS`
- Take screenshots on the device, then copy them to the PC:
  - `adb shell screencap -p /sdcard/s.png`
  - `adb pull /sdcard/s.png`
- Don't use `adb exec-out` with PowerShell's `>`, because it corrupts the image.
