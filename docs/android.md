# Aroha Retreat 0.1.10 (11)

This Android project was built from the local 0.1.8 source while the SUPERMAN checkout was offline. It includes the Gradle project, app code, artwork, tests and build scripts. It excludes the website, signing key and private Gradle settings. The separate HTML prototype uses fictional records and is never bundled in the APK.

## Appearance

Open Settings from the top bar. Under Appearance choose System, Light or Dark, then choose Plum, Grove, Lagoon, Indigo, Orchid or Clay. Changes apply to both workspaces and chat on this device. Launcher icons are separate. A selected swatch has a check and border.

## Chat

Open Agent from the center of the dock. Try “Find a stay for two this weekend” or “Show my upcoming stays”. The host view supports pending requests, arrival summaries and links to inventory. Chat uses a local phrase matcher and the same reservation endpoints as the app. It does not send messages to an LLM. The Android app uses backend quotes and available room names. The HTML preview uses example prices.

Guest and host conversations are separate, held in memory and cleared on sign-out. Switching to the host workspace uses the existing access check. Writes require a button tap to submit the displayed request or confirm the host decision. ID uploads stay in Quick check-in. The demo uses fictional data and does not modify resort reservations.

## Build and checks

Use an Android SDK 37 installation with NDK 28.2.13676358 and a compatible JDK. The release script reads the local signing settings. A new machine needs its own credentials for signed builds.

```sh
./gradlew :app:assembleEmulatorDebug :app:assembleEmulatorDebugAndroidTest
adb install -r app/build/outputs/apk/emulator/debug/app-emulator-debug.apk
adb install -r app/build/outputs/apk/androidTest/emulator/debug/*.apk
runner=com.aroharetreat.app.local.test/com.aroharetreat.app.NativeSmoke
adb shell am instrument -w "$runner"
adb shell am instrument -w -e suite routes "$runner"
adb shell am instrument -w -e suite appearance "$runner"
adb shell am instrument -w -e suite setAccent "$runner"
adb shell am force-stop com.aroharetreat.app.local
adb shell am instrument -w -e suite verifyAccent "$runner"
```

Use a signed-out test emulator. The instrumentation suites use the local flavor. The production APK uses the original Firebase and website configuration and contains no test runner. The included scripts/backend.sh requires a separate website checkout.

## Required Android build

Every PR runs one standard GitHub-hosted Ubuntu 24.04 job with a 25-minute timeout. New commits cancel superseded runs. The public repository uses a standard runner without paid larger runners, artifact uploads or shared caches. Budget up to 25 runner minutes per attempt plus the separate foundation checks.

Use Temurin 17.0.18+8, SDK platform android-37.0, Build Tools 36.0.0, NDK 28.2.13676358 and the checked-in Gradle 9.3.1 wrapper. From a clean checkout run

```sh
./gradlew --no-daemon :app:assembleEmulatorDebug :app:assembleProductionDebug :app:assembleEmulatorDebugAndroidTest
```

The required android-build status combines verification of all three APKs, the unsigned minified production AAB and its R8 mapping, production release lint, and nonempty JVM tests. CI uses ephemeral debug signing and logs check evidence without exporting binaries. The separate required android-device check runs the offline guest and host flows.

## Required guest and host device tests

Every PR runs android-device on an independent Ubuntu runner with KVM and a disposable Android 15 Pixel 5 emulator. Allow up to 30 additional standard Linux runner minutes. CI compiles the local app and instrumentation without signing secrets. It disables network connectivity inside the emulator before launching the app. No APK, screenshot or device log is uploaded.

To reproduce, build the local and test APKs above, start a dedicated disposable emulator and run `ANDROID_SERIAL=emulator-5554 python3 scripts/device_smoke.py` with its actual serial. **This replaces the local test apps and clears com.aroharetreat.app.local data.** Never target a personal device.

The booking suite follows a demo guest request through host approval and guest confirmation, ID selection, calendar, inventory and session reset. The appearance suite checks chat cancellation, approval, role isolation, sign-out and themes. The routes suite covers 24 screens. Two further runs check accent persistence across process death. These tests exercise fictional records, not production accounts. Frame numbers from shared runners are diagnostic only.

## Agent and Normal

Choose Agent in the dock. The first suggestion follows the current screen. Try “help” or “booking updates”. Use Normal or the system back gesture to resume the underlying page. Drafts stay separate by role and clear on logout. The agent uses on-device commands and fetches booking data through the same client as Normal mode.

## Required website integration

The android-backend check uses the [website Functions revision](https://github.com/ArohaRetreat/website/tree/953ea576efb54bcfca40f5881bf31cf4c62799d1) and its Firebase rules. It runs on every PR with a separate Android 15 emulator and up to 30 additional standard runner minutes. Only loopback authentication and API ports are forwarded. Firebase Auth, Functions, Firestore and Storage run in a temporary demo-aroha project, with mail and telemetry export disabled.

Compile both emulator APKs first. Use a fresh disposable emulator with notifications supported, Node 22, Java 21 or newer, Firebase CLI 15.39.0, rsync and adb. Run the following from the Android checkout. The command replaces local test packages and clears local app data.

```sh
ANDROID_SERIAL=emulator-5554 bash scripts/backend.sh /path/to/website --test
```

The test signs in through the native local guest and host controls. Short-lived emulator tokens simulate two clients. It uses the native HTTP client to create two requests and decide them. Foreground refresh must deliver actual Android booking notifications and corresponding guest and host screens. It verifies access denials, synthetic image consent, post-confirmation preview, removal and sign-out. It exercises role-specific Agent queries. The command disposes of emulator records, removes adb forwards and clears local session data. It does not verify production sign-in, background scheduling or physical devices. Never supply production credentials to a PR.
