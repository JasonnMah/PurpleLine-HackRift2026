# PurpleLine-HackRift2026
Team PurpleLine's repo for HackRift 2026

## Scout

Scout is a scam check for older and first-time online shoppers in Singapore. A purple **Check** pill floats over any app. When a shopper is unsure about a listing, a checkout page or a seller's message, they tap it. Scout takes one picture of the screen, checks it for scam warning signs, and shows a large, plain-English verdict that it also reads aloud:

- **Green:** no warning signs seen.
- **Yellow:** be careful, or there isn't enough on screen to judge.
- **Red:** stop, this looks like a scam.

On yellow and red, **Ask family to check** opens WhatsApp with the warning and the screenshot, ready to send to a saved family member.

Scout checks for direct requests to pay or move the deal outside the marketplace first. For a listing, it looks for the shop name and badge, shop rating and review count, item rating, quantity sold and price. A different retailer name or missing badge does not raise a warning by itself. Price warnings need a comparable price visible on the screen.

The AI check uses Google Gemini. If Gemini can't be reached, Scout reads the screen's text on the phone and does a basic check for requests to pay or chat outside the app. The basic check never shows green. Scout looks for warning signs only. It can't confirm that a seller or product is genuine.

### Overall trust score

The floating Check button and screenshot imports show and read aloud the same 0–100% score alongside the verdict. Gemini extracts visible details. Scout calculates the percentage locally using fixed rules. The percentage describes the evidence on this screen. It has not been calibrated as a probability that a purchase is safe.

The first matching row sets the score. Seller details cannot offset a warning.

| Visible evidence | Overall trust score |
|---|---|
| Seller asks to pay or move the deal outside the marketplace | 0% |
| Both a comparable-price warning and a shop-record warning | 20% |
| Comparable-price warning alone | 30% |
| Shop-record warning alone | 35% |
| Priced listing with no warnings | Start at 50%. Add 20 points for a visible marketplace badge. For a shop rated at least 4.5/5, add 20 points for 10–99 shop ratings or 30 points for 100 or more. |
| Otherwise, including a blocked screen or basic check with no detected warning | 50%, labelled as the starting point with too little evidence |

Product ratings and units sold appear in the evaluation but do not earn shop-rating points. Identical extracted evidence always gives the same percentage. A different crop or a different reading of the image can change which rules apply.

On 8 December 2026, all 27 Android unit tests passed and the debug APK built. In an emulator with the offline check, importing a test screenshot that said “Please PayNow me directly” showed a red verdict and 0%. Tapping the floating Check button on a screen without readable text showed a yellow verdict and 50%, with the limited-evidence explanation. Testing the score with shoppers and measuring its accuracy on labelled real listings are still open.

### Set up

1. Copy `.env.example` to `.env` in the repo root and set `GEMINI_API_KEY`. Get a key from Google AI Studio. `.env` is ignored by git.
2. Open the repo in Android Studio with JDK 17 or later and Android SDK 35. Run the **app** configuration on an Android 8.0 (API 26) or later phone or emulator. From the command line, run `gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
3. After changing `.env`, rebuild. The key is read at build time.

The key is built into the APK, so anyone who has the APK can extract it. This is a prototype shortcut. Use a key made only for this demo, don't publish the APK, and delete the key after HackRift.

### Use

1. Open Scout and tap **Turn on the Check pill**. Allow **Display over other apps**, then allow screen sharing and choose **Entire screen**.
2. Tap **Choose from contacts** to fill in one family member’s name and phone number. Pick their WhatsApp number and tap **Save**. You can also enter the details by hand.
3. Open Shopee, Carousell or WhatsApp and tap **Check** on any screen. Drag the pill to move it.

You can also try the three practice examples, choose a screenshot, or share a screenshot to Scout from another app. The pill checks the visible screen. Scroll to details farther down and tap Check again. On supported Android 12+ screens, use the phone's **Capture more** option and import the result. If the text is very small, crop to the relevant details or check separate screens.

Scout sends one screenshot per new AI check with `store: false`. An exact repeat within 30 seconds reuses the last successful AI result in memory. Don't tap it on screens that show card numbers, passwords or one-time passwords (OTPs). Some banking and payment apps block screen capture. Scout then says it can't see the screen.

### Test

- Unit tests: `gradlew testDebugUnitTest`
- Scam benchmark (needs a key and your own screenshots): see `tests/benchmark/README.md`, then run `node tests/benchmark/run.cjs` with Node 18 or later.
- User test with older shoppers: `docs/user-test-sheet.md`

### Change the AI check

The prompt and extraction schema are in `app/src/main/assets/scam_check.json`. The app and benchmark both read this file. The app uses `VerdictParser.java` to rank the evidence and compose the verdict, next step, and read-aloud reason. Set `GEMINI_MODEL` and `GEMINI_THINKING_LEVEL` in `.env` to try other models. The default is `gemini-3.5-flash-lite`, which is the fastest. `gemini-4-hydrogen` with `GEMINI_THINKING_LEVEL=low` is more careful but slower.
