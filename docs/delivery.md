# Delivery

- [Issue-to-merge and release procedure](../.agents/skills/app-launchpad/references/github-release.md)
- [Authorization and safety](../.agents/skills/app-launchpad/references/safety.md)
- [Evidence states](../.agents/skills/app-launchpad/references/evidence.md)
- [PR documentation and Pages workflow](../.agents/skills/app-launchpad/references/product-launch.md#documentation-on-every-pr)
- [Baseline repository ruleset](repository-ruleset.md)
- [Template versions and consumer upgrades](versioning.md)

## Android workflow

Use [Aroha Retreat](https://github.com/orgs/ArohaRetreat/projects/1) with the Android repository filter. Keep private details out of public issues and board fields. Use [planning](https://github.com/orgs/ArohaRetreat/projects/1/views/9), [milestones](https://github.com/orgs/ArohaRetreat/projects/1/views/7), [roadmap](https://github.com/orgs/ArohaRetreat/projects/1/views/4) and [Kanban](https://github.com/orgs/ArohaRetreat/projects/1/views/8).

Choose a native type, acceptance checks, outcome milestone and iteration. Record dependencies and keep cross-sprint parents unscheduled. Branch from main using the issue number. Link the PR, test both roles and update the service continuation. Close only accepted scope. Main receives reviewed code. Store distribution requires separate authorization.

[Setup #15](https://github.com/ArohaRetreat/android/issues/15) tracks automation verification. The [active main ruleset](https://github.com/ArohaRetreat/android/rules/29961144) requires an up-to-date PR, resolved review conversations and 15 passing checks including android-build, android-device and android-backend. See the [service guide](../skills/service-foundation-tooling/SKILL.md).
