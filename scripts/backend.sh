#!/usr/bin/env bash
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
site=${1:-"$root/../ArohaRetreat/Website"}
test -f "$site/functions/booking/loyalty.mjs" || { echo "Pass a checkout of the Aroha website with the booking functions."; exit 1; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for file in firebase.json firestore.rules firestore.indexes.json storage.rules; do cp "$site/$file" "$work/"; done
mkdir "$work/functions"
rsync -r --exclude=node_modules --exclude='.env*' --exclude='.secret*' --exclude='*.log' "$site/functions/" "$work/functions/"
cd "$work"
cat >functions/.env.local <<'ENV'
SUPER_ADMIN_EMAILS=owner@example.test
DT_EXPORT_ENABLED=false
MAIL_ENABLED=false
BILLING_ADDRESS=Synthetic lane
BILLING_PAYMENT_INSTRUCTIONS=Test only
ENV
(cd functions && npm ci --no-audit --no-fund)
args=(--only auth,firestore,functions,storage --project demo-aroha)
if [[ "${2:-}" == "--test" ]]; then
  export AROHA_TEST_ROOT="$root"
  firebase emulators:exec "${args[@]}" 'python3 "$AROHA_TEST_ROOT/scripts/backend_smoke.py"'
else
  firebase emulators:start "${args[@]}"
fi
