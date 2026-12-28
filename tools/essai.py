#!/usr/bin/env python3
"""Essai de BS LIVE GES sur téléphone virtuel : connexion, création d'un code, WhatsApp, retour, coupure d'Internet, vraie page Google."""
import atexit, json, os, re, subprocess, sys, time, urllib.request
PKG = "com.bsinaly.bsliveges"; KIND = sys.argv[1]; n = 0
os.makedirs("captures", exist_ok=True)
def sh(c, t=90):
    try: return subprocess.run(["adb", "shell", c], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired: print("  (délai dépassé)", c); return ""
def shot(nom, w=1):
    global n; n += 1; time.sleep(w)
    with open(f"captures/{n:02}_{nom}.png", "wb") as o: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=o, timeout=60)
    print("capture", n, nom, flush=True)
def vue(): sh("uiautomator dump /sdcard/u.xml"); return sh("cat /sdcard/u.xml").replace("&apos;", "'").replace("&#39;", "'")
CHERCHE = """(function(t,p,d){var c=[...document.querySelectorAll('body *')].filter(e=>{if(e.matches('script,style'))return false;var r=e.getBoundingClientRect();if(!r.width||!r.height||r.bottom<0||r.top>innerHeight)return false;
var g=document.querySelector('dialog[open]');if(g&&!g.contains(e))return false;
var x=(e.innerText||e.getAttribute('aria-label')||'').replace(/\\s+/g,' ').trim();return p?x.startsWith(t):x===t});
c=c.filter(e=>!c.some(f=>f!==e&&e.contains(f)));if(!c.length)return null;var r=c[d?c.length-1:0].getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})(%s,%s,%s)"""
def haut():
    """Haut de la page à l'écran : sous la barre d'état."""
    m = re.search(r'class="android.webkit.WebView"[^>]*?bounds="\[\d+,(\d+)\]', vue()) or re.search(r'resource-id="android:id/content"[^>]*?bounds="\[\d+,(\d+)\]', vue())
    return int(m[1]) if m else 0
def page(t, last):
    """Demande à la page d'essai où se trouve un texte ; None si elle n'est pas là."""
    import websocket
    n = sh(f"pidof {PKG}").strip().split()
    if not n or not devant(): return None
    subprocess.run(["adb", "forward", "tcp:9333", f"localabstract:webview_devtools_remote_{n[0]}"], capture_output=True)
    try:
        c = [x for x in json.loads(urllib.request.urlopen("http://localhost:9333/json", timeout=5).read()) if x["type"] == "page" and "10.0.2.2" in x["url"]]
        if not c: return None
        w = websocket.create_connection(c[-1]["webSocketDebuggerUrl"], timeout=6, suppress_origin=True)
    except Exception: return None
    try:
        k = [0]; ctx = []
        def appel(m, **a):
            k[0] += 1; w.send(json.dumps({"id": k[0], "method": m, "params": a}))
            while True:
                r = json.loads(w.recv())
                if r.get("method") == "Runtime.executionContextCreated": ctx.append(r["params"]["context"]["id"])
                if r.get("id") == k[0]: return r.get("result", {}).get("result", {}).get("value")
        appel("Runtime.enable")
        for x in list(ctx):
            f = appel("Runtime.evaluate", expression="var f=document.querySelector('iframe');f?[f.getBoundingClientRect().left+screenX,f.getBoundingClientRect().top,devicePixelRatio]:null", contextId=x, returnByValue=True)
            if f: cadre = f
        for x in ctx:
            r = appel("Runtime.evaluate", expression=CHERCHE % (json.dumps(t.rstrip("…")), json.dumps(t.endswith("…")), json.dumps(last)), contextId=x, returnByValue=True)
            if r: return int((r[0] + cadre[0]) * cadre[2]), int((r[1] + cadre[1]) * cadre[2]) + haut()
    except Exception as e: print("  page :", type(e).__name__, e)
    finally: w.close()
def find(t, last=False, attente=1):
    for i in range(attente):
        p = page(t, last)
        if p: return p
        h = []
        for m in re.finditer(r"<node [^>]*>", vue()):
            tx = re.findall(r'(?:text|content-desc)="([^"]*)"', m[0])
            if any(x.strip() == t for x in tx):
                b = list(map(int, re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', m[0]).groups()))
                if b[2] > b[0] and b[3] > b[1]: h.append(((b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
        if h: return h[-1 if last else 0]
        time.sleep(1)
        if i == 6 and devant(): sh("input keyevent HOME"); time.sleep(1.5); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2)
    return None
def tap(t, last=False, attente=8):
    p = find(t, last, attente); assert p, "introuvable : " + t
    sh(f"input tap {p[0]} {p[1]}"); time.sleep(1.2)
def devant(): return PKG in sh("dumpsys activity activities | grep -iE 'mResumedActivity|topResumedActivity'")
def retour(): sh("input keyevent BACK"); time.sleep(1.2)
def arret(): sh(f"am force-stop {PKG}"); time.sleep(1)
def ouvre(x=""): print(sh(f"am start -W -n {PKG}/.MainActivity {x}").strip().splitlines()[-2:])
def plante(): 
    l = subprocess.run(["adb", "logcat", "-d", "-b", "crash"], capture_output=True).stdout.decode("utf-8", "replace")
    if PKG in l: print("===== PLANTAGE =====\n" + l[-4000:]); shot("plantage"); sys.exit(1)

def bilan(t, v, tb):
    import traceback; traceback.print_exception(t, v, tb); shot("echec", 0)
    l = subprocess.run(["adb", "logcat", "-d", "-b", "main,system,crash,events"], capture_output=True).stdout.decode("utf-8", "replace").splitlines()
    k = [x for x in l if re.search(r"FATAL|Fatal signal|(Killing|has died|am_kill|am_proc_died|am_crash|Force removing|wm_finish).*" + PKG, x)]
    print("===== JOURNAL =====\n" + "\n".join(x[:230] for x in k[-90:]), flush=True)
sys.excepthook = bilan

srv = subprocess.Popen(["node", "tools/serveur_test.js", "8080"], stdout=open("serveur.log", "w"), stderr=subprocess.STDOUT); atexit.register(srv.kill)
for _ in range(60):
    try: JETON = urllib.request.urlopen("http://localhost:8080/_jeton").read().decode(); break
    except OSError: time.sleep(.5)
def admin(f, *a):
    r = json.loads(urllib.request.urlopen(urllib.request.Request("http://localhost:8080/_appel?f=" + f, data=json.dumps([JETON, *a]).encode())).read()); assert "e" not in r, r; return r["r"]
subprocess.run(["adb", "install", "-r", "app-release.apk"], check=True)
sh("settings put global hide_error_dialogs 1"); sh("settings put global heads_up_notifications_enabled 0"); sh("settings put secure immersive_mode_confirmations confirmed"); sh("am force-stop com.google.android.apps.nexuslauncher"); sh("logcat -c")
sh("pm disable-user --user 0 com.google.android.gms"); time.sleep(5) # sur un appareil virtuel neuf, ils redémarrent sans cesse et ferment les applis web
print("WebView :", sh("dumpsys webviewupdate | grep -i 'current webview'").strip())

if KIND == "ancien": # composant web trop vieux : un message clair, pas une page blanche
    ouvre("--es essai http://10.0.2.2:8080/exec"); shot("ancien", 5); assert find("Mise à jour nécessaire", attente=5), "le message de mise à jour doit s'afficher"
    plante(); print("AUCUN PLANTAGE"); sys.exit()

# 1. La vraie page Google, appli neuve, sans se connecter
ouvre(); shot("ouverture", 0)
assert find("Vos licences vous attendent.", attente=60), "la vraie page doit s'ouvrir"
shot("vraie_page"); print("VRAIE PAGE GOOGLE OK"); arret()

# 2. Tout le reste sur la copie du serveur
ouvre("--es essai http://10.0.2.2:8080/exec"); assert find("Mot de passe", attente=20) or find("Entrer", attente=5); shot("connexion")
p = find("Entrer"); d = int(sh("wm density").split()[-1]) / 160
sh(f"input tap {p[0]} {int(p[1] - 62 * d)}"); time.sleep(1.5); sh("input text essai-essai"); shot("clavier"); sh("input keyevent ENTER")
assert find("Codes de licence", attente=25), "la connexion doit ouvrir les codes"; shot("codes")
tap("Créer un code"); shot("nouveau"); retour(); shot("apres_retour"); print("devant :", devant(), "| fiche :", find("Nouveau code"), "| codes :", find("Codes de licence", attente=5), "|", sh("dumpsys activity activities | grep -i resumedactivity").split("\n")[:3]); print("logs :", "\n".join(subprocess.run(["adb","logcat","-d","-t","60","chromium:V","WindowManager:W","*:S"],capture_output=True).stdout.decode("utf-8","replace").splitlines()[-12:]))
assert find("Codes de licence", attente=5), "retour doit fermer la fiche"; assert devant(), "retour ne doit pas quitter"
tap("Créer un code"); tap("Nom du client"); sh("input text Awa"); retour(); time.sleep(1); shot("rempli", 0)
if KIND == "telephone2": # moteur web d'origine d'Android 12 (version 91) : l'essentiel doit marcher
    plante(); print("ANCIEN MOTEUR WEB OK"); print("AUCUN PLANTAGE"); sys.exit()
c = admin("creerCodes", {"client": "Awa Kone", "telephone": "0701020304", "duree": 1, "unite": "mois", "quantite": 1})[0]
retour() if not find("Codes de licence") else None
assert devant(), "l'appli ne doit pas se fermer"
arret(); ouvre(); assert find("Codes de licence", attente=20), "la connexion doit être gardée"; print("CONNEXION GARDÉE OK"); shot("reouverture")
tap("Awa Kone…") if find("Awa Kone…") else tap(f"{c[:3]} {c[3:6]} {c[6:]}…"); shot("fiche")
tap("Copier"); shot("copie", 0); assert "Copiez le message" not in vue(), "la copie doit être directe"
tap("Envoyer par WhatsApp"); time.sleep(4); shot("whatsapp", 0); assert not devant(), "WhatsApp doit s'ouvrir dans une autre appli"; print("WHATSAPP OK")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2); assert find("Envoyer par WhatsApp", attente=5), "on doit retrouver la fiche"
tap("Suspendre"); assert find("Suspendre cette licence ?", attente=5), "la question doit s'afficher"; shot("question", 0)
o = re.search(r'text="(?:Oui|OUI)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', vue()); o = list(map(int, o.groups())); sh(f"input tap {(o[0] + o[2]) // 2} {(o[1] + o[3]) // 2}")
assert find("Réactiver", attente=10), "la licence doit être suspendue"; shot("suspendue"); assert admin("tout")["codes"][0]["statut"] == "suspendu"; tap("Réactiver"); assert find("Suspendre", attente=10); print("SUSPENDRE ET RÉACTIVER OK")
retour(); assert not find("Envoyer par WhatsApp"), "retour doit fermer la fiche"
p = find("Codes de licence"); d = int(sh("wm density").split()[-1]) / 160; q = re.search(r'class="android.widget.EditText"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', vue())
if q: q = list(map(int, q.groups())); sh(f"input tap {(q[0] + q[2]) // 2} {(q[1] + q[3]) // 2}"); time.sleep(1); sh("input keyevent 279"); time.sleep(1); print("COLLÉ :", "voici votre code BS LIVE" in vue()); shot("colle", 0); arret(); ouvre(); assert find("Codes de licence", attente=20)
for o in ("Journal", "Réglages"): tap(o, last=True); shot(o.lower())
retour(); assert find("Codes de licence", attente=5), "retour doit ramener aux codes"; print("RETOUR OK")
sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); shot("paysage", 4); assert find("Codes de licence", attente=5); sh("settings put system user_rotation 0"); time.sleep(3)

def pid(): return sh(f"pidof {PKG}").strip()
arret(); ouvre(); assert find("Codes de licence", attente=20); avant = pid()
print("lien avec les polices Google :", [l.strip()[:160] for l in sh("dumpsys activity providers | grep -i -A12 FontsProvider").splitlines() if PKG in l] or "aucun")
sh("pm enable com.google.android.gms"); sh("am force-stop com.google.android.gms"); time.sleep(4); print("même processus :", pid() == avant); ouvre(); assert find("Codes de licence", attente=20), "l'appli doit revenir connectée"; print("SERVICES GOOGLE REDÉMARRÉS OK"); sh("pm disable-user --user 0 com.google.android.gms"); time.sleep(3)
for i in range(8): # la fermeture inattendue vue une fois ne doit jamais revenir
    arret(); ouvre(); assert find("Codes de licence", attente=20), f"ouverture {i}"
    tap("Awa Kone…") if find("Awa Kone…") else tap(f"{c[:3]} {c[3:6]} {c[6:]}…"); assert find("Copier", attente=5) and devant(), f"fiche {i}"
    retour(); assert find("Codes de licence", attente=5) and devant(), f"retour {i}"
print("HUIT OUVERTURES OK")
# 3. Sans Internet, puis avec
arret(); srv.kill(); srv.wait(); ouvre(); assert find("Pas de connexion", attente=20), "la panne doit être expliquée"; shot("hors_ligne")
srv = subprocess.Popen(["node", "tools/serveur_test.js", "8080"], stdout=open("serveur.log", "w"), stderr=subprocess.STDOUT); atexit.register(srv.kill); time.sleep(3)
tap("Réessayer"); assert find("Entrer", attente=25) , "l'appli doit repartir (nouvelle session demandée)"; shot("repartie"); print("PANNE OK")
if "mInputShown=true" in sh("dumpsys input_method"): retour() # ferme d'abord le clavier
retour(); assert devant(), "un seul retour ne doit pas quitter"; sh("input keyevent BACK; sleep 0.4; input keyevent BACK"); time.sleep(1.5); assert not devant(), "deux retours doivent quitter"
arret(); ouvre(); time.sleep(6); print(sh(f"monkey -p {PKG} -s 7 --throttle 120 --pct-syskeys 0 --pct-appswitch 5 700", 300).strip().splitlines()[-1:])
plante(); print("AUCUN PLANTAGE")
