"""Run NativeSmoke on an explicitly selected disposable Android emulator."""
import os
from pathlib import Path
import re
import subprocess

APP = 'com.aroharetreat.app.local'
RUNNER = APP + '.test/com.aroharetreat.app.NativeSmoke'
SUITES = {
    'booking': 'Native guest request, host approval, wallet, ID, calendar, inventory and reset passed',
    'appearance': 'All six accents in light and dark, chat request, host approval, guest status and isolation passed',
    'routes': 'All 24 routes: ',
    'setAccent': 'Indigo selected',
    'verifyAccent': 'Indigo persisted after restart and Plum restored',
}


def passed(suite, output):
    lines = output.strip().splitlines()
    expected = 'INSTRUMENTATION_RESULT: stream=' + SUITES[suite]
    return (len(lines) == 2 and lines[1] == 'INSTRUMENTATION_CODE: -1'
            and (lines[0].startswith(expected) if suite == 'routes' else lines[0] == expected))


def main():
    serial = os.environ.get('ANDROID_SERIAL', '')
    if not re.fullmatch(r'emulator-[0-9]+', serial):
        raise SystemExit('Select a disposable emulator using ANDROID_SERIAL')

    def adb(*args):
        return subprocess.check_output(['adb', '-s', serial, *args], timeout=180,
                                       encoding='utf-8').strip()

    if adb('shell', 'getprop', 'ro.kernel.qemu') != '1':
        raise SystemExit('Expected an emulator')
    for variant in ('emulator/debug', 'androidTest/emulator/debug'):
        apk, = (Path('app/build/outputs/apk') / variant).glob('*.apk')
        if not adb('install', '-r', '-t', str(apk)).endswith('Success'):
            raise SystemExit('Installation failed for ' + variant)
    for suite in SUITES:
        if suite == 'verifyAccent':
            adb('shell', 'am', 'force-stop', APP)
        elif adb('shell', 'pm', 'clear', APP) != 'Success':
            raise SystemExit('Could not reset the local demo')
        print('Running', suite, flush=True)
        result = adb('shell', 'am', 'instrument', '-w', '-r', '-e', 'suite', suite, RUNNER)
        if not passed(suite, result):
            raise SystemExit(f'{suite} failed: {result[:600]}')
        print('PASS', suite, flush=True)


if __name__ == '__main__':
    main()
