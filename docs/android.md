# Aroha Retreat 0.1.9 (10)

This Android project was built from the local 0.1.8 source while the SUPERMAN checkout was offline. It includes the Gradle project, app code, artwork, tests and build scripts. It excludes the website, signing key and private Gradle settings. The separate HTML prototype uses fictional records and is never bundled in the APK.

## Appearance

Open Settings from the top bar. Under Appearance choose System, Light or Dark, then choose Plum, Grove, Lagoon, Indigo, Orchid or Clay. Changes apply to both workspaces and chat on this device. Launcher icons are separate. A selected swatch has a check and border.

## Chat

Open Ask AI from the center of the dock. Try “Find a stay for two this weekend” or “Show my upcoming stays”. The host view supports pending requests, arrival summaries and links to inventory. Chat uses a local phrase matcher and the same reservation endpoints as the app. It does not send messages to an LLM. The Android app uses backend quotes and available room names. The HTML preview uses example prices.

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

The android-build job requires all three APKs. It downloads build dependencies and uses ephemeral debug signing. It never starts the app, contacts the booking API, exports binaries or uses release credentials. Device tests and release signing remain separate.
