#!/bin/bash
# Lancé par la compilation : installe l'application, diffuse vers ffmpeg et garde les images reçues.
adb logcat -c; adb logcat -G 8M
(ffmpeg -v error -y -listen 1 -i rtmp://0.0.0.0:1935/live/essai -c copy essai/recu.flv > essai/serveur.log 2>&1) & 
gradle installDebug installDebugAndroidTest --no-daemon > essai/installation.log 2>&1 || { tail -40 essai/installation.log; exit 1; }
adb shell am instrument -w com.bsinaly.bslive.test/androidx.test.runner.AndroidJUnitRunner | tee essai/test.log
adb logcat -d > essai/logcat.txt; adb pull /sdcard/Android/data/com.bsinaly.bslive/files/essai essai/ecrans
sleep 3; grep -E "BSLIVE|BSTEST|AndroidRuntime" essai/logcat.txt | tail -80
ffprobe -v error -show_entries stream=codec_name,width,height,avg_frame_rate,sample_rate:format=duration -of compact essai/recu.flv
ffmpeg -v error -y -i essai/recu.flv -vf fps=1 -q:v 4 essai/recu_%02d.jpg
grep -q "^OK (" essai/test.log
