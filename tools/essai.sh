#!/bin/bash
# Essai de l'APK sur le téléphone simulé ; chaque commande adb a une durée limite.
A="timeout 60 adb"
$A install -r app/build/outputs/apk/debug/app-debug.apk; $A install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
$A logcat -c; adb logcat > logcat.txt 2>/dev/null & L=$!
R=0
for t in t1_ranger t2_alarme t3_photo t4_voix_partage; do
  timeout 180 adb shell am instrument -w -e class com.bsinaly.bsnotes.AppTest#$t com.bsinaly.bsnotes.test/androidx.test.runner.AndroidJUnitRunner > r.txt 2>&1
  grep -q "^OK (1 test)" r.txt && echo "ESSAI $t OK" || { R=1; echo "ESSAI $t ECHEC"; head -30 r.txt; }
done
kill $L
grep -A22 -E "MonitoringInstr.*Exception|FATAL EXCEPTION" logcat.txt | sed "s/^/PLANTAGE /" | head -60
grep -E "BSTEST|FATAL EXCEPTION|AndroidRuntime|chromium.*(CONSOLE|ERROR)" logcat.txt | tail -60
free -m; sudo dmesg | tail -5
for n in 1vide 2notes 3faire 4note 5alarme 6reglages; do
  $A pull /sdcard/Pictures/bs_$n.png $n.png >/dev/null 2>&1 && ffmpeg -v error -y -i $n.png -vf scale=360:-1 -q:v 7 $n.jpg && echo "IMG $n $(base64 -w 0 $n.jpg)"
done
exit $R
