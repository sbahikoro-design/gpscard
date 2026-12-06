# Essai automatique : ouvre chaque écran, touche partout, échoue si l'appli plante.
mkdir -p shots; K=com.bsinaly.bsbtremote
adb install -g BS_BT_REMOTE.apk
adb shell svc bluetooth enable; sleep 5
adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
go(){ adb shell am start -W -n $K/.MainActivity --es open $1 >/dev/null; sleep 3; adb exec-out screencap -p > shots/$1.png; }
for s in connexion croix souris clavier plus; do go $s; done
go game
adb shell input swipe 400 650 520 560 600; adb exec-out screencap -p > shots/game2.png
for m in Course Tir Rétro; do
  adb shell am force-stop $K
  adb root >/dev/null; sleep 2
  adb shell "printf '<?xml version=\"1.0\" encoding=\"utf-8\"?><map><string name=\"model\">$m</string><boolean name=\"kbm\" value=\"$([ $m = Tir ] && echo true || echo false)\"/></map>' > /data/data/$K/shared_prefs/bsbt.xml"
  adb shell am start -W -n $K/.MainActivity --es open game >/dev/null; sleep 4; adb exec-out screencap -p > shots/game_$m.png
done
adb shell monkey -p $K --throttle 40 -s 7 --pct-syskeys 0 900 > shots/monkey.txt 2>&1 || true
sleep 2; adb logcat -d > shots/log.txt
adb shell dumpsys bluetooth_manager | grep -iE 'enabled|state|hid' | head -20 > shots/bt.txt || true
if grep -A25 'FATAL EXCEPTION' shots/log.txt | grep -q $K; then grep -A30 'FATAL EXCEPTION' shots/log.txt; exit 1; fi
