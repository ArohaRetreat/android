#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
export AROHA_UPLOAD_STORE="${AROHA_UPLOAD_STORE:-$HOME/Library/Application Support/ArohaRetreat/upload.p12}"
if [ -z "${AROHA_UPLOAD_PASSWORD:-}" ]; then
  AROHA_UPLOAD_PASSWORD=$(security find-generic-password -s com.aroharetreat.app.upload -a aroha-upload -w)
  export AROHA_UPLOAD_PASSWORD
fi
test -s "$AROHA_UPLOAD_STORE"
./gradlew :app:assembleProductionRelease :app:bundleProductionRelease :app:lintProductionRelease "$@"
python3 scripts/verify-play-bundle.py \
  app/build/outputs/bundle/productionRelease/app-production-release.aab \
  app/build/outputs/mapping/productionRelease/mapping.txt

python3 scripts/verify-native-apk.py app/build/outputs/apk/production/release/app-production-release.apk
