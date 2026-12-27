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
gradle installDebug installDebugAndroidTest --no-daemon > essai/installation.log 2>&1 || { tail -40 essai/installation.log; exit 1; }
adb shell am instrument -w com.bsinaly.bslive.test/androidx.test.runner.AndroidJUnitRunner | tee essai/test.log
adb logcat -d > essai/logcat.txt; adb pull /sdcard/Android/data/com.bsinaly.bslive/files/essai essai/ecrans
sleep 3; grep -E "BSLIVE  :|BSTEST|E AndroidRuntime" essai/logcat.txt | tail -80
ffprobe -v error -show_entries stream=codec_name,width,height,avg_frame_rate,sample_rate:format=duration -of compact essai/recu.flv
ffprobe -v error -show_entries stream=codec_name:format=duration -of compact essai/chiffre.flv; cat essai/tls.log essai/serveur2.log
for k in 1 2; do ffprobe -v error -show_entries format=duration -of compact essai/chaine$k.flv; done
ffmpeg -v error -y -i essai/chaine1.flv -vf fps=1/3 -q:v 4 essai/chaine_%02d.jpg
ffmpeg -v error -y -i essai/recu.flv -vf fps=1 -q:v 4 essai/recu_%02d.jpg
# planches de contrôle écrites dans le journal
sudo apt-get install -yq imagemagick > /dev/null 2>&1
V=$(ls essai/ecrans/*.png | grep -vE '/2[0-9]_'); H=$(ls essai/ecrans/2*.png)
montage $V -resize 400x -tile 5x -geometry +6+6 -quality 72 essai/v.jpg; montage $H -resize 860x -tile 2x -geometry +6+6 -quality 72 essai/h.jpg
montage $(ls essai/chaine_*.jpg) $(ls essai/recu_*.jpg | awk 'NR%6==2') -resize 640x -tile 3x -geometry +4+4 -quality 72 essai/r.jpg
for n in v h r; do echo "IMG_$n"; base64 -w 60000 essai/$n.jpg; echo "FIN_$n"; done
grep -q "^OK (" essai/test.log
