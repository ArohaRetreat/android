#!/usr/bin/env bash
set -eu
serial=$1
adb -s "$serial" reverse tcp:9099 tcp:9099
adb -s "$serial" reverse tcp:5001 tcp:5001
adb -s "$serial" install -r app/build/outputs/apk/emulator/debug/app-emulator-debug.apk
sleep 1
adb -s "$serial" shell am force-stop com.aroharetreat.app.local
adb -s "$serial" shell am start -W -n com.aroharetreat.app.local/com.aroharetreat.app.MainActivity
