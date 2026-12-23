# Android handoff

Reviewed [0aeac02](https://github.com/ArohaRetreat/android/commit/0aeac02ff9131f99fab39c63d6a707492f05548e) for [#18](https://github.com/ArohaRetreat/android/issues/18). [PR #16](https://github.com/ArohaRetreat/android/pull/16) merged 0.1.9 build 10 into main. The repository and board are public.

The import matched 93 saved build inputs. Production debug, emulator debug and instrumentation APKs compiled locally. No runtime code changed in this maintenance update. No new device run or Play rollout.

Chat still matches local phrases. Resolve [provider approval](https://github.com/ArohaRetreat/android/issues/5) before integration. Open checks include frame timing (#11), shared booking flows (#12), telemetry (#13) and Play eligibility (#14).

## Android CI

[Issue #17](https://github.com/ArohaRetreat/android/issues/17) adds a required android-build job to the eight existing checks at d719c02. Verify failed and passing candidates in the linked PR. No release or device execution is part of this change.

[PR #22](https://github.com/ArohaRetreat/android/pull/22) was BLOCKED with all eight prior required checks passing when [the Android run](https://github.com/ArohaRetreat/android/actions/runs/50439999907) rejected a deliberately invalid Java file. The fixture was removed for the final candidate. All three APKs built locally without upload signing credentials and all 56 foundation tests passed. Use the final PR head checks for hosted build evidence.

## Guest and host automation

[Issue #23](https://github.com/ArohaRetreat/android/issues/23) adds android-device alongside the nine existing checks at 19a7bdc. The new runner installs only local test APKs, resets fictional sessions and checks booking, chat, routes and persistence. Verify the linked PR for hosted results. Live backend verification remains #12.

All five suites passed locally on a disposable API 37 emulator, including the 24-route assertion and the force-stop persistence check. The hosted workflow targets API 35. Use the final checks on [PR #24](https://github.com/ArohaRetreat/android/pull/24) for hosted results.

[Device run](https://github.com/ArohaRetreat/android/actions/runs/50442008298) reported a process crash and GitHub blocked the PR with all nine other checks green. The crash did not prove the temporary wrong confirmation assertion was reached. The corrected suite observes intro creation during activity startup and presses the real positive dialog button directly.

The App Launchpad rollout adds JVM room-choice tests, release lint and unsigned production bundle verification under the existing required android-build context. Existing offline android-device coverage remains the guest and host flow check.

## Website integration and mode switching

[Issue #12](https://github.com/ArohaRetreat/android/issues/12) and [#26](https://github.com/ArohaRetreat/android/issues/26) follow Android 30d569a and website 953ea57. The 0.1.10 candidate uses explicit Agent and Normal controls, draft restoration and context-sensitive commands. Provider choice stays open in #5. The new android-backend matrix entry runs the website API in isolated Firebase services. Local API 37 tests verified both roles, booking notifications, approval, decline, access denials, image removal and sign-out. All five offline suites passed. Check the linked PR for final hosted CI. Separate authenticated testing on a deployed site and Play distribution remain unverified.

[Initial backend run](https://github.com/ArohaRetreat/android/actions/runs/51417369875/job/158876790290) passed. Offline mode switching exposed a timing-sensitive assertion. NativeSmoke now waits for actual overlay dismissal before verifying route and draft.
