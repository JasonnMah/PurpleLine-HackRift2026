# Scout handover

Updated 9 December 2026 · Team Purple Line · HackRift 2026

## Hackathon context

We built Scout after our parents asked us to help them buy things online. They use their phones every day and still reach out when they feel unsure about a listing, a seller’s message or how to pay. Scout gives them a second opinion while they still have time to pause before opening a link, sharing details or paying.

Scout helps less confident Android users in Singapore check shopping listings, messages and payment requests. The prototype supports the Community, Trust and Resilience themes. HackRift judges the problem and impact (25%), prototype and technical execution (25%), solution and innovation (20%), feasibility and future potential (15%), and demo and pitch (15%). Use the demo to show the AI extracting evidence from a real-looking screen and helping someone decide what to do next.

## Submission

The team’s submission window is 9 December at 12:00 a.m. to 10 December at 11:00 a.m. SGT. The team lead submits one project after all teammates have accepted the invitation and appear on the project.

| Devpost field | What to use |
| --- | --- |
| Project name | Scout |
| Registered team name | Purple Line, as entered in the draft. Verify spelling against the event registration. |
| Elevator pitch and project story | Start with our parents’ experience and explain what Scout does before someone pays or follows a link. |
| Upload a File | Pitch deck PDF under the 35 MB limit. The signed APK is about 46 MB and is available from the deployed link. |
| Demo video | Playable link, 3 minutes maximum. Check access from a signed-out browser. |
| GitHub repository | [PurpleLine-HackRift2026](https://github.com/JasonnMah/PurpleLine-HackRift2026) |
| Deployed project link | [Scout download page](https://scout-purpleline.onrender.com/) |

The public APK link is ready. Confirm the final pitch deck, demo video, teammate acceptance and submitted Devpost status with the team lead.

## Current progress

- **Public Android demo.** The download page serves signed `2.1.1-demo` as `Scout.apk`. It supports Android 8.0 or newer. Users can install it from the browser and update an older signed demo in place. [GitHub release](https://github.com/JasonnMah/PurpleLine-HackRift2026/releases/tag/hackrift-2026-demo)
- **Live backend.** The `scout-purpleline` Render service hosts the download page and calls Gemini. The public page returned HTTP 200 and the relay reported ready when checked for this handover. The last confirmed backend deployment used `e76074b`. Live synthetic checks returned the new listing and seller fields after that deployment.
- **Demo source.** `scout-public-demo` is at `b7befdd`, which adds Scout’s Android request identifier and supplies the published APK. GitHub `main` is at `bd834fa` and contains a separate relay retry and fallback-model change. That change is not confirmed live. Review and test it before making it part of the demo deployment. [Demo branch](https://github.com/JasonnMah/PurpleLine-HackRift2026/tree/scout-public-demo) · [Fallback commit](https://github.com/JasonnMah/PurpleLine-HackRift2026/commit/bd834fafd1f9c3d8d270b36362e871a67202ed38)
- **Local checkout.** The shared checkout is detached at `6a3fa3c` for the pre-Render Huawei test. Use `scout-public-demo` as the starting point for judge APK work.

## What works in the demo

1. **Check a screen.** Use the floating **Check** button after granting overlay and screen-sharing permissions, or use **Upload screenshot** from Scout’s home. A screenshot can also be shared to Scout from another app.
2. **Read the result.** Gemini extracts evidence such as the item, seller, ratings, price and suspicious requests. Scout applies fixed rules to show a trust score and a next step. It can identify an accessory sold separately, flag a request to pay outside a marketplace, or explain a phishing message in its own context. The score describes visible evidence and has not been calibrated as a probability of safety.
3. **Add seller context.** After the floating check successfully identifies an eligible listing, tap **Add shop screenshot**. Show the seller name and ratings for the same listing, then tap **Check** again. Scout keeps the first view’s item and price and adds the second view’s shop evidence when the views match. It may ask the user to confirm the seller. Conflicting evidence stays in separate checks.
4. **Get help.** Scout can read the result aloud and prepare a message and screenshot for the saved trusted contact. The user decides whether to send it.

## Issues and verification

| Issue | What we know |
| --- | --- |
| Play Protect blocked the browser install on Huawei | The full APK declares an Accessibility service for Shopee auto-scroll. The signed public demo omits that service and captures one view per tap. The release retains `Scout-Full.apk` for team testing. |
| Some phones cannot grant **Display over other apps** | Android settings or device restrictions can prevent the floating button from running. Use Scout’s screenshot upload or share flow on those phones. |
| Checks kept showing **Be careful** and **Trust score unavailable** | Requests from the previous Android build returned HTTP 503 and fell back to the basic text check. The same synthetic request succeeded after identifying the client as Scout for Android. The signed `2.1.1-demo` update returned a 55% score on the emulator’s official-store example. Users on the older APK need to install the update. |
| One view can miss seller details | Live synthetic Shopee views returned the JBL Flip 7 listing in the first view and Gain City’s shop rating and badge in the second. Still verify the full two-tap flow on a real marketplace listing and check that Scout keeps unrelated screenshots separate. |
| Pre-Render rollback still has problems | Commit `6a3fa3c` passed 59 unit tests on the PC and installed separately on the Huawei P30 Pro. A direct Gemini HTTP 200 response was followed by an Android 10 crash when the official-store verdict tried to render price comparison. `OfficialPrices` uses an unsupported regex flag in that commit. A separate seller-chat test got HTTP 503 directly from Gemini and displayed the basic red 0% result. The current demo app and its settings were preserved, and the temporary test key was removed. |

The public demo branch passed 69 Android tests in each of the debug and demo variants and 7 relay tests. Live examples prove that the prototype can return useful results. Accuracy, latency across representative cases and usability with older shoppers still need measured results. [Benchmark instructions](tests/benchmark/README.md) · [User-test worksheet](docs/user-test-sheet.md)

## Build and deployment

- Use the Gradle wrapper on `scout-public-demo` with Android SDK 35. Set `SCOUT_RELAY_URL` to the public Render URL when building the demo. Run `./gradlew :app:testDemoUnitTest :app:assembleDemo` and `node --test backend/server.test.cjs`. On Windows use `.\gradlew.bat`.
- Sign the demo APK with Scout’s existing release key and verify the APK before replacing `Scout.apk` on GitHub Releases. Android app updates require users to download and install the new APK.
- Keep `GEMINI_API_KEY` in Render’s environment settings. The public APK contains the relay URL. A backend or key update at the same URL takes effect without an app reinstall.
- AI checks send the selected screenshot through the relay to Gemini. Use synthetic or redacted screens for demos and testing. Skip screens that show card numbers, passwords or one-time codes.
- Render’s Blueprint has automatic deployment turned off. To apply a tested backend change, use **Manual Deploy → Deploy a specific commit** on `scout-purpleline`, then verify both `/health` and a synthetic `/v1/check` request. `/health` reports key readiness. A successful AI check also verifies the provider and response.
- The backend prompt and response schema are in `backend/scam_check.json`. The Android implementation is under `app/src/main/java/sg/purpleline/scout/`, including `PillService`, `RelayClient`, `VerdictParser` and `TrustScore`.
