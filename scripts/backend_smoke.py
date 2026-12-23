"""Exercise the installed native client against disposable website Functions."""
import os
import re
import subprocess
from pathlib import Path

from device_smoke import APP, RUNNER


def main():
    serial = os.environ.get('ANDROID_SERIAL', '')
    if not re.fullmatch('emulator-[0-9]+', serial):
        raise SystemExit('A dedicated emulator is required')
    for key, port in [('FIREBASE_AUTH_EMULATOR_HOST', 9099), ('FIRESTORE_EMULATOR_HOST', 8080),
                      ('FIREBASE_STORAGE_EMULATOR_HOST', 9199)]:
        if os.environ.get(key) != f'127.0.0.1:{port}':
            raise SystemExit('Missing local service ' + key)

    def adb(*args):
        return subprocess.check_output(['adb', '-s', serial, *args], encoding='utf-8',
                                       timeout=300).strip()

    if adb('shell', 'getprop', 'ro.kernel.qemu') != '1':
        raise SystemExit('Use a disposable emulator')
    ports = []
    try:
        for port in ('tcp:9099', 'tcp:5001'):
            adb('reverse', '--no-rebind', port, port)
            ports.append(port)
        root = Path(__file__).resolve().parents[1] / 'app/build/outputs/apk'
        for directory in ['emulator/debug', 'androidTest/emulator/debug']:
            apk, = (root / directory).glob('*.apk')
            if not adb('install', '-r', '-t', str(apk)).endswith('Success'):
                raise SystemExit('Failed to install local APK')
        if adb('shell', 'pm', 'clear', APP) != 'Success':
            raise SystemExit('Reset failed')
        adb('shell', 'pm', 'grant', APP, 'android.permission.POST_NOTIFICATIONS')
        result = adb('shell', 'am', 'instrument', '-w', '-r', '-e', 'suite', 'backend', RUNNER)
        if result.splitlines() != ['INSTRUMENTATION_RESULT: stream=Backend guest and host passed',
                                  'INSTRUMENTATION_CODE: -1']:
            raise SystemExit('Backend test failed: ' + result[:220])
        print('PASS backend guest and host')
    finally:
        for port in ports:
            adb('reverse', '--remove', port)
        adb('shell', 'pm', 'clear', APP)


if __name__ == '__main__':
    main()
