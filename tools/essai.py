#!/usr/bin/env python3
"""Essai de BSIPTV sur un appareil virtuel : parcours complet, captures d'écran, puis actions au hasard.
Usage : essai.py telephone|tele   (échoue si l'appli plante)"""
import os, re, subprocess, sys, time
KIND = sys.argv[1]
TV = KIND.startswith("tele") and not KIND.startswith("telephone")
PKG = "com.bsinaly.bsiptv"
OUT = "captures"
os.makedirs(OUT, exist_ok=True)

def sh(c, t=90):
    try:
        return subprocess.run(["adb", "shell", c], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired:
        print("  (délai dépassé)", c); return ""

n = 0
def shot(name, wait=1.0):
    global n
    time.sleep(wait); n += 1
    f = f"{OUT}/{KIND}_{n:02d}_{name}.png"
    with open(f, "wb") as o:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=o, timeout=60)
    print("capture", f, flush=True)

def key(*ks, gap=0.5):
    for k in ks: sh(f"input keyevent {k}"); time.sleep(gap)

def find(text, last=False):
    sh("uiautomator dump /sdcard/u.xml")
    x = sh("cat /sdcard/u.xml")
    hits = []
    for m in re.finditer(r"<node [^>]*>", x):
        t = m[0]
        if f'text="{text}"' in t or f'content-desc="{text}"' in t:
            b = list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', t).groups()))
            hits.append(((b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
    if hits: return hits[-1 if last else 0]
    print("  introuvable :", text); return None

def tap(text, last=False):
    p = find(text, last)
    if p: sh(f"input tap {p[0]} {p[1]}")
    return p

def crashed():
    log = subprocess.run(["adb", "logcat", "-d", "-b", "crash"], capture_output=True).stdout.decode("utf-8", "replace")
    anr = subprocess.run(["adb", "logcat", "-d", "-s", "ActivityManager:E"], capture_output=True).stdout.decode("utf-8", "replace")
    bad = PKG in log or f"ANR in {PKG}" in anr
    if bad:
        i = max(0, log.rfind("FATAL EXCEPTION") - 60)
        print("===== PLANTAGE =====\n" + "\n".join(re.sub(r"^.*AndroidRuntime: ", "", l) for l in log[i:].splitlines()[:32]) + "\n" + "\n".join(l for l in anr.splitlines() if "ANR" in l or "Reason" in l))
    return bad

def results():
    log = subprocess.run(["adb", "logcat", "-d", "-s", "BSIPTV:I"], capture_output=True).stdout.decode("utf-8", "replace")
    return [re.sub(r"^.*BSIPTV *: ", "", l) for l in log.splitlines() if "BSIPTV" in l and "beginning" not in l]

subprocess.run(["adb", "install", "-r", "-g", "app-release.apk"], check=True)
sh("settings put secure immersive_mode_confirmations confirmed"); sh("logcat -c")
subprocess.run(["adb", "logcat", "-c"])
cat = "LEANBACK_LAUNCHER" if TV else "LAUNCHER"
START = f"am start -W -a android.intent.action.MAIN -c android.intent.category.{cat} -n {PKG}/.MainActivity"
print(sh(START))
size = re.search(r"(\d+)x(\d+)", sh("wm size")); W, H = int(size[1]), int(size[2])
if TV:
    shot("accueil", 8)
    key("DPAD_RIGHT", "DPAD_RIGHT"); shot("apercu", 9)
    key("DPAD_DOWN", "DPAD_DOWN", "DPAD_RIGHT"); shot("rangees", 2)
    key("DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_CENTER", gap=0.8); shot("lecteur", 9)
    key("DPAD_RIGHT"); shot("commandes", 1.5)
    key("BACK"); key("DPAD_DOWN"); shot("zapping", 7)
    key("DPAD_CENTER"); shot("liste", 2)
    key("DPAD_RIGHT", "DPAD_DOWN", "DPAD_DOWN"); shot("liste_categorie", 1)
    key("DPAD_CENTER"); shot("choix", 8)
    key("3"); shot("numero", 0.3); time.sleep(6)
    for _ in range(4): key("DPAD_DOWN"); time.sleep(9)
    shot("fin_zapping"); key("BACK"); shot("retour", 2)
    for _ in range(4): key("DPAD_LEFT")
    shot("menu_focus", 1)
    key("DPAD_DOWN", "DPAD_CENTER"); shot("chaines", 2)
    key("DPAD_RIGHT", gap=1); shot("chaines_suite", 1)
    key("DPAD_DOWN", "DPAD_RIGHT", "DPAD_DOWN", "DPAD_RIGHT", gap=0.7); shot("grille", 1)
    key("BACK"); shot("retour_accueil", 1.5)
    for lab in ("Films", "Recherche", "Réglages"):
        for _ in range(6): key("DPAD_LEFT", gap=0.3)
        for _ in range(5): key("DPAD_UP", gap=0.2)
        for _ in range({"Films": 2, "Recherche": 3, "Réglages": 4}[lab]): key("DPAD_DOWN", gap=0.3)
        key("DPAD_CENTER"); shot(lab, 2)
        if lab == "Recherche":
            sh("input text nolly"); shot("recherche_resultats", 2); key("BACK")
        key("BACK"); time.sleep(1)
else:
    shot("accueil", 7)
    sh(f"input swipe {W//2} {H*3//4} {W//2} {H//4} 400"); shot("accueil_bas", 3)
    tap("Chaînes"); shot("chaines", 4)
    (sh(f"input swipe {W*3//4} {int(H*0.17)} {W//4} {int(H*0.17)} 300"), tap("Afrique")); shot("cote_ivoire", 4)
    tap("Films", True); shot("films", 3)
    tap("Recherche"); time.sleep(1); sh("input text africa"); shot("recherche", 3)
    key("BACK"); tap("Réglages"); shot("reglages", 2)
    tap("Accueil"); time.sleep(1); tap("Accueil"); time.sleep(2); tap("Regarder") or tap("Surprends-moi"); shot("lecteur", 12)
    sz = sh("dumpsys window displays"); m = re.search(r"cur=(\d+)x(\d+)", sz); w, h = (int(m[1]), int(m[2])) if m else (H, W)
    sh(f"input tap {w//2} {h//2}"); shot("commandes", 1.2)
    sh(f"input tap {w//2} {h//3}"); time.sleep(1)
    sh(f"input swipe {w*3//4} {h//2} {w//4} {h//2} 150"); shot("chaine_suivante", 9)
    sh(f"input swipe {w//2} {h//2} {w//2} {h//2} 900"); shot("liste", 1.5)
    key("BACK"); time.sleep(1)
    for _ in range(5): sh(f"input swipe {w*3//4} {h//2} {w//4} {h//2} 150"); time.sleep(9)
    shot("fin_zapping"); key("HOME"); shot("petite_fenetre", 3)
    sh(START); time.sleep(3); shot("retour", 1)
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); shot("paysage", 4)
    sh("settings put system user_rotation 0"); time.sleep(3)
print("Résultats de lecture :"); [print("  ", r) for r in results()]
if crashed(): sys.exit(1)
print("Actions au hasard…", flush=True)
for seed in (11, 22, 33):
    sh(START); time.sleep(2)
    mix = "--pct-nav 55 --pct-majornav 40 --pct-syskeys 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-appswitch 5 --pct-anyevent 0" if TV \
        else "--pct-touch 50 --pct-motion 30 --pct-nav 10 --pct-majornav 5 --pct-syskeys 0 --pct-appswitch 5 --pct-anyevent 0 --pct-rotation 0"
    r = sh(f"monkey -p {PKG} -s {seed} --throttle 90 {mix} 1500", 400)
    print("  série", seed, ":", r.strip().splitlines()[-1] if r.strip() else "?", flush=True)
    if "CRASH" in r or "NOT RESPONDING" in r:
        print(r[-5000:])
    if crashed(): shot("plantage"); sys.exit(1)
sh(START); shot("apres_hasard", 3)
print("mémoire :", " ".join(sh(f"dumpsys meminfo {PKG} | grep -E 'TOTAL PSS|TOTAL:'").split()))
print("AUCUN PLANTAGE")
