# Decisions and unresolved questions

Record machine-readable decision status and selected value in `project.json`. Use this guide for rationale, alternatives, approval source and consequences.

Decision areas: product rules, stack/runtime versions, deployment/cloud/project/region, auth/roles/tenancy, storage/jobs/integrations, design/brand, repository owner/visibility/main, Dynatrace tenant/RUM consent/identity, costs/retention, release/merge permissions.

None are pre-approved by this template. Ask the user directly when the answer is missing. Never paste secret values here.

## Android baseline

The owner requested the private Android repository and native guest and host flows on the existing website backend. Preserve masked replay and authenticated email tagging in Dynatrace. Keep user identifiers out of Analytics. AI provider, costs and retention are pending #5. License and distribution remain undecided.
