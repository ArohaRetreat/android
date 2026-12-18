# Foundation handoff

[PR #16](https://github.com/ArohaRetreat/android/pull/16) merged at 0aeac02 after seven passing checks. The repository and [project](https://github.com/orgs/ArohaRetreat/projects/1) are public. The project applied Done to the merged PR and closed issue. Confirm auto-add separately under #15.

[Issue #18](https://github.com/ArohaRetreat/android/issues/18) adds per-change service documentation checks to the existing Foundation workflow. Review the linked PR for current Linux and Windows results. Run sh scripts/check.sh and verify that incomplete service changes fail the diff check. No app deployment or repository protection changes. Review skill accuracy manually before merge.

Local validation for #18 passed all 56 tests, including missing handoff, mixed-service and documentation-only coverage. The staged diff passed the service update check.
