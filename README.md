# Aroha Retreat for Android

**0.1.10 · build 11**  |  Java 17 · Android 10+ · com.aroharetreat.app

Guests can request a stay, track reservations and prepare documents for check-in. Hosts review requests and manage arrivals. Both workspaces share the website API and native Android views.

**Agent mode matches phrases locally. Choose Normal to return to the same screen.** It can open flows and request quotes. The [AI concierge epic](https://github.com/ArohaRetreat/android/issues/4) tracks the model integration, role controls and confirmation tests.

## Run the demo

Install SDK 37, NDK 28.2.13676358 and a compatible JDK. With a signed-out emulator running, use the fictional demo workspace.

```sh
./gradlew :app:assembleEmulatorDebug :app:assembleEmulatorDebugAndroidTest
adb install -r app/build/outputs/apk/emulator/debug/*.apk
```

See the [test walkthrough](docs/android.md) for route and appearance checks. Keep real guest records, signing keys, local configuration and raw telemetry outside Git.

## Development

- [Issues](https://github.com/ArohaRetreat/android/issues) · [Milestones](https://github.com/ArohaRetreat/android/milestones) · [Sprint board](https://github.com/orgs/ArohaRetreat/projects/1/views/1?filterQuery=repo%3AArohaRetreat%2Fandroid)
- [Delivery](docs/delivery.md) · [Android service](skills/service-android/SKILL.md) · [Continuation](skills/service-android/continuation.md)
- Read [AGENTS.md](AGENTS.md) and [App Launchpad](.agents/skills/app-launchpad/SKILL.md) before implementation. Use an issue branch, test the affected flows and link the PR. Run `sh scripts/check.sh` with Python 3.11+.

Template version: **1.18.0**. [Foundation history](docs/template-changelog.md) is separate from [Android changes](CHANGELOG.md). Distribution and app licensing remain pending.
