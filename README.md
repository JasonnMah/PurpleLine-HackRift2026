# PurpleLine-HackRift2026
Team PurpleLine's repo for HackRift 2026

## Scout

Scout helps people in Singapore spot scams and fraud in messages, shopping listings and payment requests. Tap the floating **Check** pill or import a screenshot. Scout checks what it can see and reads its verdict aloud:

- **Green:** Scout identified the item and price, found supporting shop details, and detected no warning signs. Check the item and option before deciding.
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

The known JBL Flip 7 product page can be checked directly. Set **SEARCHAPI_API_KEY** in the ignored **.env** file and rebuild the debug app to enable scoped official-site searches and the market estimate. **Open Google Shopping** is available for manual comparison.

### Add a shop screenshot

After checking a listing with the floating pill, tap **Add shop screenshot**. Keep the same listing open or open its seller profile, show the seller name and ratings, then tap **Check** again. Scout keeps the item reviews, sales and price from the first view and adds shop evidence from the second. If Scout cannot link the views from what it can read, it asks you to confirm the seller. Conflicting listing details keep the checks separate.

### Overall trust score

The floating Check button and screenshot imports show and read aloud the same 0–100% score alongside the verdict. Gemini extracts visible details. Scout calculates the percentage locally using fixed rules. The percentage describes the evidence on this screen. It has not been calibrated as a probability that a purchase is safe.

The first matching row sets the score. Seller details cannot offset a warning.

| Visible evidence | Overall trust score |
|---|---|
| Explicit phishing or suspicious prize claim request | 0% |
| Giveaway invitation with a link and limited evidence about its sender | 30% |
| Seller asks to pay or move the deal outside the marketplace | 0% |
| Both a comparable-price warning and a shop-record warning | 20% |
| Comparable-price warning alone | 30% |
| Shop-record warning alone | 35% |
| Listing with no warnings | Start at 50%. Add 20 points for a visible marketplace badge. For a shop rated at least 4.5/5, add 20 points for 10–99 shop ratings or 25 points for 100 or more. Add 3 points for an item rated at least 4.5/5 with at least 100 reviews, and 2 points for at least 1,000 sold. |
| Otherwise, including a blocked screen or basic check with no detected warning | 50%, labelled as the starting point with too little evidence |

The score breakdown marks evidence Scout could not assess as **NIL**. Those checks contribute no points. For example, a visible price and an item with 4.8 stars from 262 reviews give 53% when no other signals are visible. An unseen shop rating is shown as NIL.

The 50% starting score appears with a yellow verdict. A higher score can also appear with yellow when the item, selected option, current price or shop still needs checking.

The debug APK built and all 30 Android unit tests passed. On a Huawei running Android 10, Gemini identified a black JBL Flip 7 cover from an imported synthetic listing. Scout showed a yellow 50% result with an explanation of the missing shop evidence. Both item-confirmation buttons worked without changing the score. Earlier offline emulator checks showed red and 0% for a direct PayNow request, and yellow and 50% for an unreadable screen. Testing with shoppers and measuring accuracy on labelled real listings are still open.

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

### Optional Shopee scrolling

In Scout, tap **Set up Shopee scrolling**, read the disclosure, and enable **Scout Shopee scrolling** in Android's Accessibility settings. With Gemini enabled, one Check tap on a supported Shopee Singapore listing captures the current view and up to two additional views below it. Scout sends the views in order as separate images in one request. The listing may stay scrolled after the check.

Scout starts scrolling when it recognises the add-to-cart and purchase controls and finds a large scrollable area. This includes **Buy with Voucher** and listings that show the cart control as an icon. Scout waits briefly for slower scrolls to render a fresh view. If the controls are missing, the window changes or scrolling stops, Scout uses the views it already captured. WhatsApp, other apps and manually imported screenshots use the single-image check. If Gemini fails, the basic offline check uses the first view. A family share attaches the first view.

All 35 unit tests passed. In a live Gemini test with synthetic images, Scout combined the item and price from the first view with shop details from the second. Automatic scroll and capture still needs testing on a live Shopee listing. The test emulator did not consistently deliver fresh projection frames after a Check tap.

Scout sends each new AI check with `store: false`. An exact repeat within 30 seconds reuses the last successful AI result in memory. Don't tap Check on screens that show card numbers, passwords or one-time passwords (OTPs). Some banking and payment apps block screen capture. Scout then says it can't see the screen.

### Test

- Unit tests: `gradlew testDebugUnitTest`
- Scam benchmark (needs a key and your own screenshots): see `tests/benchmark/README.md`, then run `node tests/benchmark/run.cjs` with Node 18 or later.
- User test with older shoppers: `docs/user-test-sheet.md`

The message-check build passed all 34 Android unit tests. A synthetic WhatsApp prize claim that asked for card details showed **Possible phishing message** and **0%** on a Huawei running Android 10.

### Change the AI check

The prompt and extraction schema are in `app/src/main/assets/scam_check.json`. The app and benchmark both read this file. The app uses `VerdictParser.java` to rank the evidence and compose the verdict, next step, and read-aloud reason. Set `GEMINI_MODEL` and `GEMINI_THINKING_LEVEL` in `.env` to try other models. The default is `gemini-3.5-flash-lite`, which is the fastest. `gemini-4-hydrogen` with `GEMINI_THINKING_LEVEL=low` is more careful but slower.
