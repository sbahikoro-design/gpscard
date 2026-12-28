#!/bin/bash
# Lancé par la compilation : installe l'application, diffuse vers ffmpeg et garde les images reçues.
adb logcat -c; adb logcat -G 8M
(ffmpeg -v error -y -listen 1 -i rtmp://0.0.0.0:1935/live/essai -c copy essai/recu.flv > essai/serveur.log 2>&1) & 
(ffmpeg -v error -y -listen 1 -i rtmp://127.0.0.1:1937/live/FB-123-0-essai -c copy essai/chiffre.flv > essai/serveur2.log 2>&1) &
openssl req -x509 -newkey rsa:2048 -nodes -keyout /tmp/k.pem -out /tmp/c.pem -days 2 -subj "/CN=10.0.2.2" -addext "subjectAltName=IP:10.0.2.2" 2>/dev/null; cat /tmp/k.pem /tmp/c.pem > /tmp/kc.pem
sudo apt-get install -yq socat > /dev/null 2>&1; (socat openssl-listen:1936,reuseaddr,fork,cert=/tmp/kc.pem,verify=0 tcp:127.0.0.1:1937 > essai/tls.log 2>&1) &
adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put global hide_error_dialogs 1; adb shell settings put system accelerometer_rotation 1
(adb logcat -s BSTEST:I | while read -r l; do case "$l" in *TOURNER*) adb emu rotate < /dev/null;; *RETOURNER*) adb emu rotate < /dev/null; sleep 1; adb emu rotate < /dev/null;; *REDRESSER*) adb emu rotate < /dev/null;; esac; done) > /dev/null 2>&1 &
(ffmpeg -v error -y -listen 1 -i rtmp://0.0.0.0:1940/live/chaine-essai -t 26 -c copy essai/chaine1.flv; sleep 5; ffmpeg -v error -y -listen 1 -i rtmp://0.0.0.0:1940/live/chaine-essai -c copy essai/chaine2.flv) > essai/serveur3.log 2>&1 &
(ffmpeg -v error -y -listen 1 -i rtmp://0.0.0.0:1941/live/plusieurs -c copy essai/plusieurs.flv > essai/serveur4.log 2>&1) &
(node tools/serveur_test.js 8096 > essai/licences.log 2>&1) & (python3 tools/faux_studio.py 8787 essai > essai/faux_studio.log 2>&1) &
adb forward tcp:9787 tcp:8787; (adb logcat -s BSTEST:I | while read -r l; do case "$l" in *"CAMERAS "*) python3 tools/fausses_cameras.py 9787 ${l##*CAMERAS } < /dev/null > essai/cameras.log 2>&1 & ;; esac; done) > /dev/null 2>&1 &
gradle installDebug installDebugAndroidTest --no-daemon > essai/installation.log 2>&1 || { tail -40 essai/installation.log; exit 1; }
adb shell am instrument -w -e class com.bsinaly.bslive.PlusieursTest com.bsinaly.bslive.test/androidx.test.runner.AndroidJUnitRunner | tee essai/test2.log
adb pull /sdcard/Android/data/com.bsinaly.bslive/files/essai essai/ecrans2 2>/dev/null
adb logcat -d | grep -E -A28 "FATAL EXCEPTION|F DEBUG.*(Abort|signal|pid:)" | cut -c1-240 | head -120
if git log -1 --format=%s | grep -q rapide; then grep -E "BSTEST|BSLIVE  :" <(adb logcat -d) | tail -60; cat essai/faux_studio.log essai/cameras.log; ls essai/ecrans2; sudo apt-get install -yq imagemagick > /dev/null 2>&1; montage $(ls essai/ecrans2/[56]*.png) -resize 400x -tile 5x -geometry +6+6 -quality 72 essai/v.jpg; montage essai/ecrans2/29*.png -resize 1000x essai/h.jpg; for n in v h; do echo "IMG_$n"; base64 -w 60000 essai/$n.jpg; echo "FIN_$n"; done; exit 1; fi
adb shell pm clear com.bsinaly.bslive > /dev/null
adb shell am instrument -w -e class com.bsinaly.bslive.StudioTest com.bsinaly.bslive.test/androidx.test.runner.AndroidJUnitRunner | tee essai/test.log
cat essai/cameras.log essai/faux_studio.log; ffprobe -v error -show_entries stream=codec_name,width,height -of compact essai/camera.h264; ffprobe -v error -show_entries stream=codec_name:format=duration -of compact essai/plusieurs.flv
adb logcat -d > essai/logcat.txt; adb pull /sdcard/Android/data/com.bsinaly.bslive/files/essai essai/ecrans
sleep 3; grep -E "BSLIVE  :|BSTEST|E AndroidRuntime" essai/logcat.txt | tail -80
ffprobe -v error -show_entries stream=codec_name,width,height,avg_frame_rate,sample_rate:format=duration -of compact essai/recu.flv
ffprobe -v error -show_entries stream=codec_name:format=duration -of compact essai/chiffre.flv; cat essai/tls.log essai/serveur2.log
for k in 1 2; do ffprobe -v error -show_entries format=duration -of compact essai/chaine$k.flv; done
ffmpeg -v error -y -i essai/plusieurs.flv -vf fps=1/3 -q:v 4 essai/plus_%02d.jpg; ffmpeg -v error -y -i essai/camera.h264 -vf fps=1/3 -q:v 4 essai/cam_%02d.jpg
ffmpeg -v error -y -i essai/chaine1.flv -vf fps=1/3 -q:v 4 essai/chaine_%02d.jpg
ffmpeg -v error -y -i essai/recu.flv -vf fps=1 -q:v 4 essai/recu_%02d.jpg
# planches de contrôle écrites dans le journal
sudo apt-get install -yq imagemagick > /dev/null 2>&1
V=$(ls essai/ecrans2/[56]*.png essai/ecrans/*.png | grep -vE '/[24][0-9]_|/2[0-9][a-d]_'); H=$(ls essai/ecrans2/[24]*.png essai/ecrans/2*.png)
montage $V -resize 400x -tile 5x -geometry +6+6 -quality 72 essai/v.jpg; montage $H -resize 860x -tile 2x -geometry +6+6 -quality 72 essai/h.jpg
montage $(ls essai/plus_*.jpg) essai/cam_*.jpg $(ls essai/chaine_*.jpg | head -3) $(ls essai/recu_*.jpg | awk 'NR%8==2') -resize 640x -tile 3x -geometry +4+4 -quality 72 essai/r.jpg
for n in v h r; do echo "IMG_$n"; base64 -w 60000 essai/$n.jpg; echo "FIN_$n"; done
# La version distribuée, installée à neuf sans Internet : le code est demandé tout de suite ; puis le vrai serveur répond
adb uninstall com.bsinaly.bslive > /dev/null; adb shell svc wifi disable; adb shell svc data disable; sleep 3; adb install BS_LIVE.apk
vue() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml; }
adb shell am start -W -n com.bsinaly.bslive/.MainActivity; sleep 3; vue | grep -q "Entrez votre code de licence" && echo "VERROU SANS INTERNET OK" | tee essai/verrou.log; adb exec-out screencap -p > essai/verrou1.png
adb shell svc wifi enable; adb shell svc data enable; sleep 15
touche() { set -- $(vue | grep -oE "$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]$' | tr -c '0-9\n' ' '); adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
touche "class=\"android.widget.EditText"; sleep 1; adb shell input text 1000000000; sleep 1; adb shell input keyevent BACK; sleep 1
for i in 1 2 3; do touche "text=\"Activer"; sleep 15; vue | grep -q "existe pas" && { echo "VRAI SERVEUR OK" | tee -a essai/verrou.log; break; }; done; adb exec-out screencap -p > essai/verrou2.png
montage essai/verrou1.png essai/verrou2.png -resize 500x -tile 2x -geometry +6+6 -quality 75 essai/k.jpg; echo IMG_k; base64 -w 60000 essai/k.jpg; echo FIN_k
grep -q "^OK (" essai/test.log && grep -q "^OK (3" essai/test2.log && [ "$(wc -l < essai/verrou.log)" = 2 ]
