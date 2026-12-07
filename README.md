# PurpleLine-HackRift2026
Team PurpleLine's repo for HackRift 2026

## Scout

Scout is a Shopee Singapore shopping guide prototype. Start with **Try the guided demo**. Tap the purple bubble, open a marked monitor and read the evidence and next step. Switch from the office monitor goal to the HDR editing goal and scan again to see how the fit changes while the payment warning stays.

For a real listing, open Shopee and take a screenshot of the product page. Share it to Scout or choose it under **Scan a screenshot**, then select one listing on the image. Scout reads the text on-device and explains what it found. The demo bubble runs inside Scout’s sample marketplace. Live Shopee scans use a screenshot chosen by the shopper. The evidence count describes visible listing information. Product authenticity remains unverified.

### Run

Open the repo in Android Studio with JDK 17 and Android SDK 35. Use Gradle 8.9 and run the **app** configuration on an Android phone or emulator running API 26 or later with an updated Android System WebView. With Gradle on your PATH, run:

`gradle :app:assembleDebug`

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. The sample marketplace can also be opened in a desktop browser using `app/src/main/assets/scout/index.html`. Shopee launch and screenshot OCR are Android features.

Run the listing decision checks with Node 18 or later:

`node --test tests/scout-engine.test.cjs`
