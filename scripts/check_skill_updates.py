"""Check service guidance and handoffs together for a PR or main push."""
import json
import os
from pathlib import Path
import subprocess
import sys

ANDROID_FILES = {
    'build.gradle', 'settings.gradle', 'gradle.properties', 'gradlew', 'gradlew.bat',
    'scripts/device_smoke.py', 'scripts/backend_smoke.py', 'docs/android.md', 'scripts/backend.sh', 'scripts/bundle-release.sh',
    'scripts/install-local.sh', 'scripts/verify-native-apk.py', 'scripts/verify-play-bundle.py',
}


def missing(paths):
    owners = set()
    for path in paths:
        if path in ANDROID_FILES or path.startswith(('app/', 'gradle/', 'skills/service-android/')):
            owners.add('android')
        elif path.startswith(('scripts/', 'tests/', '.github/', 'schemas/', 'skills/service-foundation-tooling/')):
            owners.add('foundation-tooling')
    if paths and not owners:
        owners.add('foundation-tooling')
    return sorted(f'skills/service-{service}/{file}' for service in owners
                  for file in ('SKILL.md', 'continuation.md')
                  if f'skills/service-{service}/{file}' not in paths)


def main():
    if len(sys.argv) == 2:
        revisions = [sys.argv[1]]
    elif os.getenv('GITHUB_EVENT_NAME') in ('pull_request', 'push'):
        event = json.loads(Path(os.environ['GITHUB_EVENT_PATH']).read_text(encoding='utf-8'))
        if 'pull_request' in event:
            pr = event['pull_request']
            revisions = [pr['base']['sha'] + '...' + pr['head']['sha']]
        else:
            revisions = [event['before'], event['after']]
    else:
        return
    raw = subprocess.check_output(['git', 'diff', '--no-renames', '--name-only', '-z',
                                   *revisions, '--'])
    paths = {os.fsdecode(p) for p in raw.split(b'\0') if p}
    absent = missing(paths)
    if absent:
        raise SystemExit('Update guidance and verification notes in this change:\n' + '\n'.join(absent))
    print('Service skill and continuation coverage passed.')


if __name__ == '__main__':
    main()
