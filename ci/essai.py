"""Essai réel sur émulateur : analyse, suppression, corbeille, restauration, applications."""
import os, random, re, subprocess, sys, time, html
api = int(sys.argv[1]); P = "com.bs.cleaner"; os.makedirs("captures", exist_ok=True); k = 0
def sh(*a): return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout
def adb(*a):
    for n in range(30):
        if subprocess.run(["adb", *a]).returncode == 0: return
        time.sleep(3)
    sys.exit("ECHEC adb " + " ".join(a))
def shot(n):
    global k; k += 1
    open(f"captures/{k:02d}-{n}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def nodes():
    for _ in range(6):
        sh("rm", "-f", "/data/local/tmp/u.xml"); sh("uiautomator", "dump", "/data/local/tmp/u.xml")
        x = sh("cat", "/data/local/tmp/u.xml")
        if "<node" in x: break
        time.sleep(1)
    out = []
    for m in re.finditer(r"<node[^>]*>", x):
        t = re.search(r' text="([^"]*)"', m[0])[1] or re.search(r'content-desc="([^"]*)"', m[0])[1]
        b = list(map(int, re.findall(r"\d+", re.search(r'bounds="([^"]*)"', m[0])[1])))
        out.append((html.unescape(t), b))
    return out
def find(t, wait=25, scroll=False):
    end = time.time() + wait
    while time.time() < end:
        ns = nodes()
        for s, b in ns:
            if t.lower() in s.lower() and b[3] > b[1]: return s, b
        if any("isn't responding" in s for s, _ in ns): tap("Wait", 5)
        if scroll: sh("input", "swipe", "500", "1600", "500", "900", "300")
        time.sleep(.7)
    shot("echec"); print([s for s, _ in nodes() if s]); print(sh("logcat", "-d", "-t", "150", "AndroidRuntime:E", "*:S"))
    sys.exit(f"ECHEC : « {t} » introuvable")
def tap(t, wait=25, scroll=False):
    s, b = find(t, wait, scroll); sh("input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1); print("appui :", s)
def exists(p): return "oui" in sh(f'[ -e "{p}" ] && echo oui')
def check(c, m):
    if not c: shot("echec"); sys.exit("ECHEC : " + m)
    print("OK", m)
def up(): 
    for _ in range(4): sh("input", "swipe", "500", "700", "500", "1900", "150")

from PIL import Image, ImageDraw
os.makedirs("/tmp/f", exist_ok=True)
im = Image.new("RGB", (1600, 1200)); d = ImageDraw.Draw(im); random.seed(4)
for _ in range(60):
    x, y = random.randrange(1600), random.randrange(1200); d.ellipse([x-200, y-200, x+200, y+200], fill=tuple(random.randrange(256) for _ in range(3)))
im.save("/tmp/f/a.jpg", quality=95); im.resize((1200, 900)).save("/tmp/f/b.jpg", quality=70)
S = "/sdcard"
for _ in range(40):  # mémoire partagée pas toujours prête au démarrage
    sh(f"mkdir -p {S}/DCIM/Camera {S}/Download {S}/Pictures {S}/Movies {S}/Documents/Projet/vide")
    if exists(f"{S}/DCIM/Camera") and exists(f"{S}/Documents/Projet/vide"): break
    time.sleep(2)
adb("push", "/tmp/f/a.jpg", f"{S}/DCIM/Camera/photo.jpg"); adb("push", "/tmp/f/a.jpg", f"{S}/Download/photo-copie.jpg")
adb("push", "/tmp/f/b.jpg", f"{S}/Pictures/photo-petite.jpg"); adb("push", "BS_CLEANER.apk", f"{S}/Download/app.apk")
sh(f"dd if=/dev/zero of={S}/Movies/video.mp4 bs=1048576 count=60")
adb("install", "BS_CLEANER.apk"); sh("logcat", "-c")
sh("am", "start", "-W", "-n", f"{P}/.MainActivity"); find("Analyser mon téléphone", 60); shot("accueil-sans-acces")
if api >= 30: sh("appops", "set", P, "MANAGE_EXTERNAL_STORAGE", "allow")
else:
    for q in ("READ", "WRITE"): sh("pm", "grant", P, f"android.permission.{q}_EXTERNAL_STORAGE")
sh("appops", "set", P, "GET_USAGE_STATS", "allow")
sh("am", "force-stop", P); sh("am", "start", "-W", "-n", f"{P}/.MainActivity")
tap("Analyser mon téléphone", 60); find("à nettoyer sans risque", 90); shot("resultats")
tap("Gros fichiers", scroll=True); find("video.mp4"); shot("gros"); tap("‹")
tap("Photos similaires", scroll=True); find("meilleure qualité", 60); shot("similaires"); tap("‹")
tap("Doublons", scroll=True); find("photo-copie"); shot("doublons")
tap("Tout"); find("Supprimer 1"); tap("photo.jpg"); find("Supprimer 1"); print("OK dernière copie protégée")
tap("Supprimer 1"); find("Corbeille"); shot("confirmation"); tap("Annuler"); tap("‹")
up(); tap("Nettoyage intelligent", scroll=True); find("Nettoyer la sélection")
# le titre et le texte contiennent aussi « Corbeille » : viser le bouton
ns = [b for s, b in nodes() if s.strip().lower() == "corbeille"]
if ns: b = ns[-1]; sh("input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2))
time.sleep(4)
check(not exists(f"{S}/Download/photo-copie.jpg") and exists(f"{S}/DCIM/Camera/photo.jpg"), "copie retirée, original gardé")
check(not exists(f"{S}/Documents/Projet/vide") and not exists(f"{S}/Download/app.apk"), "dossier vide et APK installé retirés")
check(exists(f"{S}/Movies/video.mp4") and exists(f"{S}/Pictures/photo-petite.jpg"), "le reste est intact")
shot("apres-nettoyage")
tap("Restaurer ou libérer", scroll=True); find("photo-copie"); shot("corbeille"); tap("photo-copie"); tap("Restaurer"); time.sleep(3)
check(exists(f"{S}/Download/photo-copie.jpg"), "restauration")
tap("Tout"); tap("Effacer"); find("définitivement"); 
b = [b for s, b in nodes() if s.strip().lower() == "effacer"][-1]; sh("input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(3)
find("corbeille est vide"); tap("‹")
tap("Taille, dernière utilisation", scroll=True); find("applications, de la plus"); find("préinstallée"); shot("applications"); tap("préinstallée"); find("Vider le cache (écran"); tap("FERMER"); tap("‹")
if api >= 30:
    tap("Sans toucher à tes comptes", scroll=True); find("Clear temporary"); shot("cache")
    b = [b for s, b in nodes() if s.strip() == "Clear"][-1]; sh("input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(3); shot("cache-vide"); find("Outils", scroll=True)
crash = sh("logcat", "-d", "AndroidRuntime:E", "*:S")
check(P not in crash, "aucun plantage"); print("ESSAI RÉUSSI, Android API", api)
