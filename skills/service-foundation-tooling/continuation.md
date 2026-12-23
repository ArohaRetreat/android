# Foundation handoff

[PR #16](https://github.com/ArohaRetreat/android/pull/16) merged at 0aeac02 after seven passing checks. The repository and [project](https://github.com/orgs/ArohaRetreat/projects/1) are public. The project applied Done to the merged PR and closed issue. Confirm auto-add separately under #15.

[Issue #18](https://github.com/ArohaRetreat/android/issues/18) adds per-change service documentation checks to the existing Foundation workflow. Review the linked PR for current Linux and Windows results. Run sh scripts/check.sh and verify that incomplete service changes fail the diff check. No app deployment or repository protection changes. Review skill accuracy manually before merge.

Local validation for #18 passed all 56 tests, including missing handoff, mixed-service and documentation-only coverage. The staged diff passed the service update check.

## Main protection

[Issue #20](https://github.com/ArohaRetreat/android/issues/20) follows merged PR #19 at 71b3800. GitHub accepted active ruleset 29961144 with eight GitHub Actions contexts and no bypass actors. The linked implementation PR adds the base-revision skills job and makes documentation validation unconditional on PRs. Pages remains disabled. Verify the live rules, blocked outdated PRs and successful candidate checks before handoff. Android build automation remains tracked separately in #17.

Local checks passed all 56 tests and the service diff check. The existing dependency PR #1 showed failed required checks.

## Android CI

[Issue #17](https://github.com/ArohaRetreat/android/issues/17) adds a required android-build job to the eight existing checks at d719c02. Verify failed and passing candidates in the linked PR. No release or device execution is part of this change.

[PR #22](https://github.com/ArohaRetreat/android/pull/22) was BLOCKED with all eight prior required checks passing when [the Android run](https://github.com/ArohaRetreat/android/actions/runs/50439999907) rejected a deliberately invalid Java file. The fixture was removed for the final candidate. All three APKs built locally without upload signing credentials and all 56 foundation tests passed. Use the final PR head checks for hosted build evidence.

## Guest and host automation

[Issue #23](https://github.com/ArohaRetreat/android/issues/23) adds android-device alongside the nine existing checks at 19a7bdc. The new runner installs only local test APKs, resets fictional sessions and checks booking, chat, routes and persistence. Verify the linked PR for hosted results. Live backend verification remains #12.

The active ruleset 29961144 was read back with ten required Actions contexts and no bypass actors. The initial workflow lint identified an unused boot-loop variable, fixed on the final candidate. All 58 local tests passed, including incomplete, crashed and incorrect instrumentation output cases.

Hosted setup needs the SDK platform-tools directory explicitly on PATH. Check adb discovery before diagnosing emulator or test failures.

Use the same ANDROID_AVD_HOME and absolute device path for the SDK manager and emulator. The hosted tools disagreed about the default location.

Run 50442008298 verified that the mandatory device failure blocked merge with the other nine checks successful.

The App Launchpad Android rollout adds artifact and report validation in scripts/check_android_release.py. The tooling gate checks the associated changes against the PR base. Verify the debug and release aggregate, device gate, and test provenance on the resulting commit.

## Website integration and mode switching

[Issue #12](https://github.com/ArohaRetreat/android/issues/12) and [#26](https://github.com/ArohaRetreat/android/issues/26) follow Android 30d569a and website 953ea57. The 0.1.10 candidate uses explicit Agent and Normal controls, draft restoration and context-sensitive commands. Provider choice stays open in #5. The new android-backend matrix entry runs the website API in isolated Firebase services. Local API 37 tests verified both roles, booking notifications, approval, decline, access denials, image removal and sign-out. All five offline suites passed. Check the linked PR for final hosted CI. Separate authenticated testing on a deployed site and Play distribution remain unverified.
