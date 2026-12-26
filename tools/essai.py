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
sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put global hide_error_dialogs 1"); sh("logcat -c")
subprocess.run(["adb", "logcat", "-c"])
cat = "LEANBACK_LAUNCHER" if TV else "LAUNCHER"
START = f"am start -W -a android.intent.action.MAIN -c android.intent.category.{cat} -n {PKG}/.MainActivity"
import json, urllib.request
S = "http://localhost:8080"
srv = subprocess.Popen(["node", "tools/serveur_test.js", "8080"], stdout=open("serveur.log", "w"), stderr=subprocess.STDOUT)
import atexit; atexit.register(srv.kill)
for _ in range(60):
    try: urllib.request.urlopen(S + "/_jeton"); break
    except OSError: time.sleep(0.5)
JETON = urllib.request.urlopen(S + "/_jeton").read().decode()
def admin(f, *a):
    r = json.loads(urllib.request.urlopen(urllib.request.Request(S + "/_appel?f=" + f, data=json.dumps([JETON, *a]).encode())).read())
    assert "e" not in r, r
    return r["r"]
admin("enregistrerBouquet", {"nom": "Bouquet VIP", "type": "m3u", "url": "http://10.0.2.2:8080/liste.m3u"})
IDS = [b["id"] for b in admin("tout")["bouquets"]]
CODE = admin("creerCodes", {"client": "Essai", "duree": 5, "unite": "jour", "appareilsMax": 1, "bouquets": IDS, "quantite": 1})[0]
def chiffres(c):
    for x in c: sh(f"input keyevent KEYCODE_{x}")
def ecran_code(): return find("Entre ton code") is not None
print(sh(START)); time.sleep(6)
size = re.search(r"(\d+)x(\d+)", sh("wm size")); W, H = int(size[1]), int(size[2])
shot("code", 2)
for _ in range(6): # Android peut poser un message à lui par-dessus au démarrage
    if ecran_code(): break
    tap("Wait"); sh("am force-stop com.google.android.apps.nexuslauncher"); time.sleep(6); sh(START)
else: raise SystemExit("l'écran de code devrait s'afficher")
if TV: key("DPAD_CENTER", "DPAD_UP", "DPAD_CENTER", "DPAD_LEFT", "DPAD_CENTER", gap=1); shot("telecommande", 0); assert find("Code : 521"), "le pavé doit marcher à la télécommande"; key("DEL", "DEL", "DEL")
assert find("Adresse du serveur") is None, "aucune adresse ne doit être demandée"
if KIND == "telephone": # appli neuve, rien de réglé : elle doit trouver le vrai serveur toute seule
    chiffres("0000000000")
    for _ in range(12):
        time.sleep(3)
        if find("Ce code n'existe pas. Vérifie les chiffres.") or find("Ce code n&apos;existe pas. Vérifie les chiffres."): print("VRAI SERVEUR JOINT SANS RÉGLAGE OK"); break
    else: shot("vrai_serveur", 0); print("VRAI SERVEUR NON JOINT")
    shot("vrai_serveur_fin", 0)
sh(f"am force-stop {PKG}"); print(sh(START + " --es annuaire http://10.0.2.2:8080/serveur.txt")); time.sleep(4)
chiffres("1234567890"); shot("mauvais_code", 5)
chiffres(CODE); time.sleep(3); shot("bon_code", 5)
assert not ecran_code(), "le bon code devrait ouvrir l'appli"
def mem(where):
    x = sh(f"dumpsys meminfo {PKG}")
    print("mémoire", where, "|", " ; ".join(" ".join(l.split()) for l in x.splitlines() if re.search(r"^ +(Java Heap|Native Heap|Graphics|Private Other|TOTAL PSS|TOTAL):", l)), flush=True)

def front(): sh(START); time.sleep(3)

if TV:
    shot("accueil", 14)
    key("DPAD_RIGHT", "DPAD_RIGHT"); shot("apercu", 9); mem("accueil")
    key("DPAD_DOWN", "DPAD_DOWN", "DPAD_RIGHT", gap=0.9); shot("rangees", 3)
    key("DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_CENTER", gap=1); shot("lecteur", 12); mem("lecteur")
    key("DPAD_RIGHT"); shot("commandes", 1); time.sleep(7)
    key("DPAD_LEFT"); shot("liste", 2)
    key("DPAD_RIGHT", "DPAD_DOWN", "DPAD_DOWN"); shot("liste_categorie", 1)
    key("DPAD_CENTER"); shot("choix", 10)
    for _ in range(3): key("DPAD_DOWN"); time.sleep(10)
    shot("fin_zapping"); key("KEYCODE_3", gap=0); shot("numero", 0); time.sleep(12); mem("après zapping")
    key("BACK"); time.sleep(4); key("BACK") if "PlayerActivity" in sh("dumpsys activity activities | grep -m1 -i resumed") else None
    shot("retour", 3); mem("retour accueil")
    for _ in range(14): key("DPAD_DOWN", gap=0.25); key("DPAD_RIGHT", "DPAD_RIGHT", gap=0.2)
    shot("bas", 2); mem("toutes les rangées")
    sh(f"am force-stop {PKG}"); front(); time.sleep(9)
    for _ in range(4): key("DPAD_LEFT")
    shot("menu_focus", 0.5)
    key("DPAD_DOWN", "DPAD_CENTER"); shot("chaines", 3)
    key("DPAD_DOWN", "DPAD_RIGHT", gap=1); shot("pays", 2)
    key("DPAD_DOWN", "DPAD_RIGHT", "DPAD_DOWN", "DPAD_RIGHT", gap=0.8); shot("grille", 1)
    key("DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_UP", gap=0.6); shot("remonte", 0.5)
    for lab, k in (("films", 1), ("recherche", 2), ("reglages", 3)):
        sh(f"am force-stop {PKG}"); front(); time.sleep(8)
        for _ in range(4): key("DPAD_LEFT", gap=0.4)
        for _ in range(k + 1): key("DPAD_DOWN", gap=0.4)
        key("DPAD_CENTER"); shot(lab, 3)
        if lab == "recherche": sh("input text nolly"); shot("resultats", 3); key("BACK")
        if lab == "films": key("DPAD_RIGHT", gap=1); shot("genre", 1)
else:
    shot("accueil", 9)
    sh(f"input swipe {W//2} {H*3//4} {W//2} {H//4} 400"); shot("accueil_bas", 3)
    tap("Chaînes"); shot("chaines", 4)
    tap("Tout"); sh(f"input tap {int(W*0.33)} {int(H*0.19)}"); shot("pays", 4)
    tap("Films", True); shot("films", 3)
    tap("Recherche"); time.sleep(1); sh("input text africa"); shot("recherche", 3)
    key("BACK"); tap("Réglages"); shot("reglages", 2)
    tap("Accueil"); time.sleep(1); tap("Accueil"); time.sleep(2); tap("Regarder"); shot("lecteur", 12); mem("lecteur")
    m = re.search(r"cur=(\d+)x(\d+)", sh("dumpsys window displays")); w, h = (int(m[1]), int(m[2])) if m else (H, W)
    next_ = f"input swipe {w*3//4} {h//2} {w//4} {h//2} 150"
    sh(f"input tap {w//2} {h//2}"); shot("commandes", 1.2); time.sleep(6)
    sh(next_); shot("chaine_suivante", 9)
    sh(f"input swipe {w//2} {h//2} {w//2} {h//2} 900"); shot("liste", 1.5)
    key("BACK"); time.sleep(1); key("HOME"); shot("petite_fenetre", 4)
    front(); shot("retour_pip", 1); tap("Regarder"); time.sleep(8)
    for _ in range(5): sh(next_); time.sleep(8)
    shot("fin_zapping"); key("BACK"); front(); mem("retour accueil")
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); shot("paysage", 4)
    sh("settings put system user_rotation 0"); time.sleep(3)
# Un code ne se déplace pas : ni vers un autre appareil, ni avec les données de l'appli
def autre(): return json.loads(urllib.request.urlopen(f"{S}/exec?api=acces&code={CODE}&appareil=autre-box-1&modele=Autre").read())
assert autre().get("erreur") == "appareils", "un second appareil doit être refusé"
if KIND.startswith("telephone_ancien"): # sur Android 7, on peut simuler un autre appareil avec les mêmes données
    vrai = sh("settings get secure android_id").strip()
    sh(f"am force-stop {PKG}"); sh("settings put secure android_id 0123456789abcdef"); front(); time.sleep(6); shot("donnees_copiees", 0)
    assert ecran_code(), "des données copiées ne doivent rien ouvrir"
    chiffres(CODE); time.sleep(6); shot("code_deplace", 0); assert ecran_code(), "le code ne doit pas s'activer ailleurs"
    sh(f"am force-stop {PKG}"); sh(f"settings put secure android_id {vrai}"); front(); time.sleep(5); chiffres(CODE); time.sleep(8)
    assert not ecran_code(), "le vrai propriétaire doit pouvoir revenir"
    print("CODE LIÉ À L'APPAREIL OK")
# L'administrateur coupe, rend et limite l'accès
sh(f"am force-stop {PKG}"); admin("agir", CODE, "suspendre"); front(); time.sleep(9); shot("suspendu", 0)
assert ecran_code(), "un accès suspendu doit fermer l'appli"
admin("agir", CODE, "reactiver"); tap("Ouvrir BSIPTV"); time.sleep(8); assert not ecran_code(), "un accès rendu doit rouvrir l'appli"
b = admin("tout")["bouquets"]; b[0]["categories"] = ["Sport"]; admin("enregistrerBouquet", {**b[0], "categories": ["Sport"]})
sh(f"am force-stop {PKG}"); front(); time.sleep(10); shot("sport_seulement", 0)
admin("enregistrerBouquet", {**b[0], "categories": []}); sh(f"am force-stop {PKG}"); front(); time.sleep(8)
urllib.request.urlopen(f"{S}/_fin?code={CODE}&s=80"); fin = time.time() + 80
def lecteur(): return "PlayerActivity" in sh("dumpsys activity activities | grep -i resumedActivity")
sh(f"am force-stop {PKG}"); front(); time.sleep(8)
if TV: key("DPAD_CENTER")
else: tap("Regarder")
time.sleep(5); assert lecteur() and time.time() < fin - 5, "la chaîne devrait être en lecture avant la fin de l'accès"
time.sleep(max(0, fin - time.time()) + 6); shot("duree_finie", 0)
assert not lecteur() and ecran_code(), "la lecture doit s'arrêter à la fin de la durée"
admin("agir", CODE, "prolonger", 2, "jour"); tap("Ouvrir BSIPTV"); time.sleep(8); assert not ecran_code(), "un accès prolongé doit rouvrir l'appli"
print("ACCÈS PAR CODE OK")
print("Résultats de lecture :"); [print("  ", r) for r in results()]
if crashed(): sys.exit(1)
print("Actions au hasard…", flush=True)
for seed in (11, 22, 33):
    sh(f"am force-stop {PKG}"); sh(START); time.sleep(8)
    mix = "--pct-nav 55 --pct-majornav 40 --pct-syskeys 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-appswitch 5 --pct-anyevent 0" if TV \
        else "--pct-touch 50 --pct-motion 30 --pct-nav 10 --pct-majornav 5 --pct-syskeys 0 --pct-appswitch 5 --pct-anyevent 0 --pct-rotation 0"
    r = sh(f"monkey -p {PKG} -s {seed} --throttle 90 {mix} 1500", 400)
    print("  série", seed, ":", r.strip().splitlines()[-1] if r.strip() else "?", flush=True)
    if "CRASH" in r or "NOT RESPONDING" in r:
        print(r[-5000:])
    if crashed(): shot("plantage"); sys.exit(1)
    mem(f"série {seed}")
    x = sh(f"dumpsys meminfo {PKG}")
    print("   objets :", " ".join(re.findall(r"(?:Views|ViewRootImpl|Activities|AppContexts|WebViews): +\d+", x)),
          "| fils :", sh(f"ps -T -p $(pidof {PKG}) | wc -l").strip(), "|", " ".join(sh("dumpsys activity activities | grep -m1 -i resumed").split())[:110])
    shot(f"serie{seed}", 0)
sh(START); shot("apres_hasard", 3)
mem("après hasard")
srv.kill(); print("AUCUN PLANTAGE")
