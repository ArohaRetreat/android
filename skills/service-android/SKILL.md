---
name: service-android
description: Maintain native Android views, backend integration, appearance, telemetry, tests and packaging. Use for Android changes. Route website implementations to their own repository.
---

# Android

Owner is ArohaRetreat. Read the [continuation](continuation.md) and [build guide](../../docs/android.md).

- LauncherActivity and MainActivity own startup and workspace navigation. NativeViews and Accent own visual presentation. Preserve system appearance, dark mode, six accents and launcher aliases.
- NativeSession and ResortAuth use the website API and Firebase identity. Enforce host access server-side. Keep document handling outside ArohaChat. Confirm writes, isolate sessions and clear state on sign-out. DemoStay uses fictional data. No database migration in this import.
- Run NativeSmoke on the emulator variant. Verify routes, accent persistence, sign-out and guest/host isolation. Measure release frame timing on hardware separately.
- Inspect Monitoring and production AppAnalytics on startup. Check masked replay, authenticated identity, action and booking events with synthetic accounts. If signals are absent check consent, variant and ingestion before retrying. Never log credentials or messages.
- Build with the Gradle wrapper. Keep signing settings local. No store CI or cloud provisioning authorized. For a regression revert the offending change, rebuild with a higher version code and verify before any authorized rollout.

## 0.1.9 maintenance

Use the [Android handoff](continuation.md) for current scope. Update this guide and that record together on every Android change.

- For a new chat action, inspect ArohaChat, the role gate in MainActivity and the request in NativeSession. Exercise denied host access and repeated confirmation. Local phrase matching remains the shipped source behavior until the [AI epic](https://github.com/ArohaRetreat/android/issues/4) gates pass.
- For theme or motion changes test splash, guest and host screens and the chat dock. Run the appearance, setAccent and verifyAccent suites across a restart. Check launcher icons separately from the accent.
- For booking changes verify BookingUpdates and both sides of the reservation using fictional accounts. Keep device evidence, personal information and credentials out of the public repository and issue tracker.

## Mandatory compilation

Follow the [build guide](../../docs/android.md) for the android-build check. When changing flavors or Gradle versions, update the pinned CI dependencies and verify the emulator, production debug and emulator instrumentation APK paths. A successful compile provides no device execution evidence.

## Emulator acceptance

Run [the five NativeSmoke suites](../../docs/android.md) on a disposable emulator. Keep guest request, host confirmation, guest status and cross-role isolation assertions intact. Update scripts/device_smoke.py and its tests when changing success messages. Keep the local-only guard and fictional data. Device CI does not verify the live backend, physical motion or production monitoring.

Assert splash creation independently of first-draw timing and use the visible Confirm button for host approval. Keep the confirmation and guest booking reference assertions in the same run.

The required android-build context combines both debug APKs, the instrumentation APK, release lint, JVM tests and the unsigned minified production bundle with its R8 mapping. The required android-device context covers the isolated guest and host journeys. Verify both contexts on the tested commit before reporting PR readiness.

## Agent and backend acceptance

Follow [the device and website guide](../../docs/android.md) after any role, alert, authentication or document change. Test Agent → Normal → Agent with an unsent draft. Preserve the underlying screen, separate role state and explicit confirmation. Use only synthetic data and the emulator flavor for BackendFlow. Test guest denial, host approval and decline, alert delivery and removal of test images. Report hosted-environment evidence separately.

Wait for the Agent overlay to detach before asserting the Normal page or role. Keep the route and draft assertions after the bounded wait.
