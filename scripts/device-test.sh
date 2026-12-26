#!/usr/bin/env bash
# Installiert App und Tests auf dem Emulator, führt sie aus und holt die Bildschirmfotos.
set -uo pipefail
APP=$(sed -n "s/^id=//p" app.properties | tr -d "\r")
RUN=$APP.test/androidx.test.runner.AndroidJUnitRunner
# Hängt der Startbildschirm des Emulators, soll das keine Tests verdecken.
adb shell settings put global hide_error_dialogs 1
adb shell settings put system time_12_24 24
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
# Die Tests sagen über das Protokoll, was im simulierten Netz passieren soll.
( adb logcat -v raw -s NFDCUE:I | while read -r cmd number; do
    number=$(tr -d '\r' <<< "$number")
    case "$cmd" in
      clear) adb shell input keyevent KEYCODE_ENDCALL < /dev/null
        adb emu gsm list < /dev/null | tr -d '\r' | sed -n 's/^ *\(inbound from\|outbound to\) *\([0-9+*#]*\).*/\2/p' | while read -r n; do echo "NET clear $n: $(adb emu gsm cancel "$n" < /dev/null | tr -d '\r')"; done;;
      call|cancel|accept) echo "NET $cmd $number: $(adb emu gsm "$cmd" "$number" < /dev/null | tr -d '\r' | tr '\n' ' ')";; esac
  done ) &
NET=$!
adb shell am instrument -w $RUN | tee result.txt | sed 's/^/RESULT /'
kill $NET 2>/dev/null
mkdir -p shots
adb exec-out run-as $APP tar c -C files shots 2>/dev/null | tar x -C . || true
adb logcat -d -s AndroidRuntime:E NFD:E NFD:W > shots/log.txt
sed "s/^/RESULT LOG /" shots/log.txt | head -80
cp result.txt shots/
# Tempo mit 500 Kontakten und 1500 Anrufen, zum Vergleichen zwischen zwei Versionen.
adb shell am instrument -w -e seed yes -e class com.xaytag.app.PerfSeed $RUN > /dev/null
{
  for i in 1 2 3 4 5 6; do
    adb shell am force-stop $APP; sleep 1
    adb shell am start -W -n $APP/com.xaytag.app.MainActivity | tr -d '\r' | grep TotalTime
    sleep 2
  done
  for x in 135 405; do
    adb shell input tap $x 2210; sleep 2
    adb shell dumpsys gfxinfo $APP reset > /dev/null
    for i in 1 2 3 4 5 6; do adb shell input swipe 500 1800 500 500 150; sleep 1; done
    adb exec-out screencap -p > shots/98-perf-$x.png
    adb shell dumpsys gfxinfo $APP | tr -d '\r' | grep -E 'Total frames|Janky frames:|50th percentile|90th percentile' | head -4
  done
} | tee shots/perf.txt | sed 's/^/PERF /'
# Nach einem Neustart, noch vor dem ersten Entsperren: Ein Anruf muss trotzdem ankommen.
adb shell locksettings set-pin 1234
adb reboot
adb wait-for-device
for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 25
adb emu gsm call 0985555021; sleep 8
adb exec-out screencap -p > shots/70-before-first-unlock.png
adb shell dumpsys telecom | grep -iE 'InCallService|BOUND|xaytag' | head -12 | sed 's/^/BOOT /'
adb logcat -d -s AndroidRuntime:E NFD:E | sed 's/^/BOOT LOG /' | head -40
adb emu gsm cancel 0985555021
grep -q '^OK (' result.txt
