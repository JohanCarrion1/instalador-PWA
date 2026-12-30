#!/usr/bin/env bash
set -euo pipefail
package=$1
adb logcat -c
adb shell am start -W -n "$package/com.johancarrion.tubeweb.MainActivity" --ez testAudio true
time_now() {
  adb logcat -d -s AudioProbe:I | sed -n 's/.*time=\([0-9.]*\).*/\1/p' | tail -1
}
for i in {1..25}; do
  before=$(time_now)
  if [[ -n "$before" ]]; then break; fi
  sleep 1
done
test -n "$before"
adb shell input keyevent KEYCODE_HOME
sleep 6
home=$(time_now)
adb shell input keyevent KEYCODE_SLEEP
sleep 8
locked=$(time_now)
if [[ "$package" == com.johancarrion.tubemusic ]]; then
  for i in {1..50}; do
    if adb logcat -d -s AudioProbe:I | grep -F 'QUEUE_OK'; then break; fi
    sleep 1
  done
  adb logcat -d -s AudioProbe:I | grep -F 'QUEUE_OK'
fi
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
echo "$package audio: $before -> $home -> $locked"
adb shell am force-stop "$package"
awk -v a="$before" -v b="$home" -v c="$locked" 'BEGIN {exit !(b-a>2 && c-b>3)}'
