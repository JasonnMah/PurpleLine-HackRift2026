# PurpleLine-HackRift2026
Team PurpleLine's repo for HackRift 2026

## Scout

Scout helps people in Singapore spot scams and fraud in messages, shopping listings and payment requests. Tap the floating **Check** pill or import a screenshot. Scout checks what it can see and reads its verdict aloud:

- **Green:** Scout could identify the item, current price and seller. The shop has a visible Shopee Mall badge or a strong rating supported by enough reviews, and Scout saw no concrete warning in the captured views. Confirm the option and use marketplace checkout if you decide to buy.
- **Yellow:** a warning needs verification, or there is too little visible evidence to judge. A message or checkout-only check stays yellow when Scout finds no explicit warning.
- **Red:** stop, this looks like a scam.

On yellow and red, **Ask family to check** opens WhatsApp with the warning and the screenshot, ready to send to a saved family member.

For WhatsApp, SMS, email and other messages, Scout looks for phishing signs such as a link to claim a prize the sender says you won, a prize fee, or a request for passwords or one-time codes. It explains the warning using the visible wording and hides links in the result. A giveaway invitation with a link and no stronger warning gets a yellow result with steps to verify the organiser independently.

For shopping, Scout looks for requests to pay or move the deal off the marketplace and checks visible shop and item details. The screenshot score uses prices visible on the screen. The result can also show a separate online price comparison for a recognisable new product.

The AI check uses Google Gemini. If Gemini can't be reached, Scout reads the text on the phone and looks for direct payment, contact and common prize requests. Scout evaluates the screenshot. It cannot verify the sender or open and check a link's destination.

### Confirm the item

**What Scout sees** names the item from the listing and shows a visibly selected option when available. Gemini uses the title, included-items wording and selected option to distinguish an accessory, such as a cover for a JBL Flip 7, from the speaker itself. Both answers close the check result. **I wanted something else** also displays a brief reminder to find the intended item and check it before paying.

If Scout can't tell what the listing includes, it asks the shopper to show the full title or select an option and check again. Item identification requires the AI check. The offline check still looks for off-platform requests in the text.

### Compare online prices

In a listing result with an identifiable new product, tap **Compare online prices**. Scout first looks for the same model and variant on the brand's official Singapore site. The initial brand list covers JBL, Sony, Apple and Samsung. One matching official price is enough for a direct comparison when the selected option and listing price are clear.

When the option or listing price is unclear, Scout can show prices across known options for that exact model. It links to the source prices and waits for the selected option and listing price before flagging a price gap.

When Scout cannot confirm an official price, it searches Singapore Google Shopping. It needs comparable offers from at least three sellers to show an average, median and range. A large price difference is a reason to check what the seller will send and whether the seller is authorised. Promotions and differences in condition or options can affect the price.

The known JBL Flip 7 and JBL Go 4 product pages can be checked directly. To enable scoped official-site searches and market estimates, set **SEARCHAPI_API_KEY** on the relay and **SCOUT_PRICE_SEARCH=true** for the Android build. **Open Google Shopping** is available for manual comparison.

### Add a shop screenshot

After checking a listing with the floating pill, tap **Add shop screenshot**. Keep the same listing open or open its seller profile, show the seller name and ratings, then tap **Check** again. Scout keeps the item reviews, sales and price from the first view and adds shop evidence from the second. If Scout cannot link the views from what it can read, it asks you to confirm the seller. Conflicting listing details keep the checks separate.

### Trust score

The floating Check button and screenshot imports show and read aloud the same 0–100% score alongside the verdict. Gemini extracts visible details. Scout calculates the percentage locally using fixed rules. The percentage describes the evidence on this screen. It has not been calibrated as a probability that a purchase is safe.

The first matching row sets the score. Direct requests take priority over seller reviews and price. A small number of shop ratings means limited history. Price and shop-record concerns prompt the shopper to check further, even when both appear.

| Visible evidence | Trust score |
|---|---|
| Explicit phishing or suspicious prize claim request | 0% |
| Giveaway invitation with a link and limited evidence about its sender | 30% |
| Seller asks to pay or move the deal outside the marketplace | 0% |
| Both a comparable-price warning and a shop-record warning | 20% |
| Current price at least 30% below a visible comparable offer for the same item, option, quantity and condition | 30% |
| Shop rated below 3/5 from at least 10 shop ratings | 35% |
| Listing with at least one qualifying signal and no warnings | Start at 50%. For an item rated at least 4.5/5, add 1 point for 10–49 ratings, 2 for 50–99, or 3 for 100 or more. Add 1 point for 100–999 sold or 2 for 1,000 or more. Once the item, price and seller are clear, add 15 points for a visible Shopee Mall badge and 20 points for a shop rated at least 4.5/5 from 10–99 ratings, or 25 points from 100 or more. The maximum is 95%. |
| Too little evidence to score, including a blocked screen or an unreadable listing | Trust score unavailable |

The score breakdown marks missing or ambiguous details as **NIL**. A listing with 4.8 stars from 262 item ratings and no other qualifying evidence scores 53% and stays yellow. The brand name and the seller name can differ.

A listing stays yellow when the item, selected option, current price or shop still needs checking. The online price comparison displays its evidence in a separate card.

Earlier prototype tests included a Huawei running Android 10 and an Android emulator. The phone identified a black JBL Flip 7 cover from an imported synthetic listing and both item-confirmation buttons worked. The emulator showed red for a direct PayNow request and yellow for an unreadable screen. Testing with shoppers and measuring accuracy on labelled real listings are still open.
Unit tests cover the decision rules. The screenshot benchmark below measures what Gemini reads from the images you provide. Use listings whose outcome you can verify to measure accuracy.

### Set up

1. For local testing, copy `.env.example` to `.env`, set `GEMINI_API_KEY`, and run `node --env-file=.env backend/server.cjs` with Node 22 or later. The relay listens on `127.0.0.1:8787` by default.
2. Connect a single Android device or emulator and run `adb reverse tcp:8787 tcp:8787`. Build and install the debug app with Android Studio and SDK 35. `gradlew assembleDebug` also produces `app/build/outputs/apk/debug/app-debug.apk`. By default the debug app reaches the local relay through the USB or emulator connection.
3. For an install that works away from your computer, host `node backend/server.cjs` behind HTTPS. Set `GEMINI_API_KEY` in the host’s secret settings, and set `SCOUT_RELAY_URL` to the host’s HTTPS base URL when building the APK. Set `SCOUT_RELAY_HOST=0.0.0.0` only when the host’s ingress needs it. `GET /health` reports whether the backend has a Gemini key configured.

For Render, the root `render.yaml` defines a free Singapore web service. Create the Blueprint from the feature branch and enter `GEMINI_API_KEY` in Render’s secret settings. Build the APK with the service’s HTTPS URL, then attach the signed APK to a GitHub Release. Set `SCOUT_APK_URL` on the relay to the direct release asset link. The root page then gives judges a single link to open and wakes the relay before installation on a free instance.

For a demo APK downloaded in a browser, set `SCOUT_RELAY_URL` to the public relay URL and run `gradlew :app:assembleDemo`. Sign `app/build/outputs/apk/demo/app-demo-unsigned.apk` with the Scout release key. The demo build supports the floating Check button for one screen, screenshot uploads and practice examples. The debug and release builds also support Shopee auto-scroll. The demo APK excludes the Android Accessibility service used for auto-scroll because Google Play Protect can block browser installs of apps that declare that service.

Users can tap **Check** as soon as the app has a reachable relay. The relay accepts up to three JPEG views per check and logs only the route category and status. Its connection, per-minute and daily limits apply per server instance. Use restricted ingress for a demo and enforce shared limits at the ingress if running multiple instances. Configure `SCOUT_RELAY_PER_MINUTE` and `SCOUT_RELAY_PER_DAY` to suit the provider quota.

### Use

1. Open Scout and tap **Turn on the Check pill**. Allow **Display over other apps**, then allow screen sharing and choose **Entire screen**.
2. Tap **Choose from contacts** to fill in one family member’s name and phone number. Pick their WhatsApp number and tap **Save**. You can also enter the details by hand.
3. Open Shopee, Carousell or WhatsApp and tap **Check** on any screen. Drag the pill to move it.

You can also try the three practice examples, choose a screenshot, or share a screenshot to Scout from another app. The pill checks the visible screen. Scroll to details farther down and tap Check again. On supported Android 12+ screens, use the phone's **Capture more** option and import the result. If the text is very small, crop to the relevant details or check separate screens.

### Optional Shopee scrolling

In Scout, tap **Set up Shopee scrolling**, read the disclosure, and enable **Scout Shopee scrolling** in Android's Accessibility settings. With Gemini enabled, one Check tap on a supported Shopee Singapore listing captures the current view and up to two additional views below it. Scout sends the views in order as separate images in one request. The listing may stay scrolled after the check.

Scout starts scrolling when it recognises the add-to-cart and purchase controls and finds a large scrollable area. This includes **Buy with Voucher** and listings that show the cart control as an icon. Scout waits briefly for slower scrolls to render a fresh view. If the controls are missing, the window changes or scrolling stops, Scout uses the views it already captured. WhatsApp, other apps and manually imported screenshots use the single-image check. If Gemini fails, the basic offline check uses the first view. A family share attaches the first view.

All 35 unit tests passed. In a live Gemini test with synthetic images, Scout combined the item and price from the first view with shop details from the second. Automatic scroll and capture still needs testing on a live Shopee listing. The test emulator did not consistently deliver fresh projection frames after a Check tap.

Scout sends each new AI check with `store: false`. An exact repeat within 30 seconds reuses the last successful AI result in memory. Don't tap Check on screens that show card numbers, passwords or one-time passwords (OTPs). Some banking and payment apps block screen capture. Scout then says it can't see the screen.

### Test

- Unit tests: `gradlew testDebugUnitTest`
- Relay tests: `node --test backend/server.test.cjs`
- Scam benchmark (needs a key and your own screenshots): see `tests/benchmark/README.md`, then run `node tests/benchmark/run.cjs` with Node 18 or later.
- User test with older shoppers: `docs/user-test-sheet.md`

The message-check build passed all 34 Android unit tests. A synthetic WhatsApp prize claim that asked for card details showed **Possible phishing message** and **0%** on a Huawei running Android 10.

### Change the AI check

The prompt and extraction schema are in `backend/scam_check.json`. The relay and benchmark share this file. The app uses `VerdictParser.java` to rank the evidence and compose the verdict, next step, and read-aloud reason. Set `GEMINI_MODEL` and `GEMINI_THINKING_LEVEL` in the relay environment to try other models. The default is `gemini-3.5-flash-lite`.

When Gemini is busy, the relay retries the same model once after a short pause and then tries a fallback model (`GEMINI_FALLBACK_MODEL`, default `gemini-3.5-flash-lite`). A rejected key or request stops at once, and a model that is out of quota goes straight to the fallback. The whole check has a 21-second budget so the app still gets an answer before its own 24-second timeout. Each failed attempt prints `check_retry <status>` in the relay console. If every attempt fails, the app shows its basic offline check and the "Trust score unavailable" label.
