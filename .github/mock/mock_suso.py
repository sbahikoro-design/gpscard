"""Faux serveur Survey Solutions pour l'essai automatique (aucune vraie donnée)."""
import base64, io, json, re, sys, zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

USER, PASS = "apiuser", "secret"
Q = []
def add(var, title, ver, gid):
    Q.append({"QuestionnaireIdentity": f"{gid}${ver}", "QuestionnaireId": f"{gid[:8]}-{gid[8:12]}-{gid[12:16]}-{gid[16:20]}-{gid[20:]}",
              "Version": ver, "Title": title, "Variable": var})
for n in range(1, 39):
    gid = f"{n:02d}".ljust(32, "a")
    add(f"F{n:02d}_fiche", f"F{n:02d} - Fiche {n}", 1, gid)
add("F01_fiche", "F01 - Fiche 1", 2, "01".ljust(32, "a"))
add("F05_fiche", "F05 - Fiche 5", 2, "05".ljust(32, "a"))
add("F10_fiche", "F10 - Fiche 10", 3, "10".ljust(32, "a"))
add("F39_fiche", "F39 - Fiche 39", 1, "39".ljust(32, "b"))
add("formation", "Questionnaire de formation", 1, "f".ljust(32, "c"))
add("F40_fiche", "F40 - Fiche 40", 1, "40".ljust(32, "d"))
JOBS = {}
NEXT = [100]
FAILED_ONCE = set()

def zipbytes(name):
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        z.writestr(f"{name}.sav", b"faux fichier SPSS " * 50)
    return b.getvalue()

class H(BaseHTTPRequestHandler):
    def log_message(self, fmt, *a):
        sys.stderr.write("MOCK " + (fmt % a) + " auth=" + str(bool(self.headers.get("Authorization"))) + "\n")

    def send(self, code, obj=None, headers=None, raw=None):
        body = raw if raw is not None else (json.dumps(obj).encode() if obj is not None else b"")
        self.send_response(code)
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        if raw is None:
            self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def authed(self):
        want = "Basic " + base64.b64encode(f"{USER}:{PASS}".encode()).decode()
        if self.headers.get("Authorization") != want:
            self.send(401, {"Message": "Unauthorized"}, {"WWW-Authenticate": 'Basic realm="WB"'})
            return False
        return True

    def do_GET(self):
        p = self.path
        m = re.match(r"^/storage/(\d+)\.zip$", p)
        if m:
            if self.headers.get("Authorization"):
                return self.send(400, {"Message": "credentials must not be sent to storage"})
            j = JOBS[int(m.group(1))]
            return self.send(200, raw=zipbytes(j["q"]["Variable"]), headers={"Content-Type": "application/zip"})
        if not self.authed():
            return
        m = re.match(r"^/2026/api/v1/questionnaires\?limit=(\d+)&offset=(\d+)$", p)
        if m:
            lim, page = int(m.group(1)), int(m.group(2))
            part = Q[(page - 1) * lim: page * lim]
            return self.send(200, {"Questionnaires": part, "Order": "", "Limit": lim, "TotalCount": len(Q), "Offset": page})
        m = re.match(r"^/2026/api/v2/export/(\d+)$", p)
        if m:
            j = JOBS.get(int(m.group(1)))
            if not j:
                return self.send(404, {"Message": "not found"})
            j["polls"] += 1
            st = "Created" if j["polls"] < 2 else ("Running" if j["polls"] < 3 else "Completed")
            if j["fail"] and j["polls"] >= 2:
                st = "Fail"
            return self.send(200, {"JobId": j["id"], "ExportStatus": st, "Progress": min(100, j["polls"] * 40), "HasExportFile": st == "Completed",
                                   "Error": {"Type": "Unexpected", "Message": "essai d'échec"} if st == "Fail" else None})
        m = re.match(r"^/2026/api/v2/export/(\d+)/file$", p)
        if m:
            return self.send(302, headers={"Location": f"/storage/{m.group(1)}.zip"})
        self.send(404, {"Message": "unknown " + p})

    def do_POST(self):
        if not self.authed():
            return
        if self.path != "/2026/api/v2/export":
            return self.send(404, {})
        d = json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0"))) or b"{}")
        assert d.get("ExportType") == "SPSS" and d.get("InterviewStatus") == "All" and d.get("IncludeMeta") is True, d
        q = next(x for x in Q if x["QuestionnaireIdentity"] == d["QuestionnaireId"])
        NEXT[0] += 1
        fail = q["Variable"] == "F03_fiche" and q["QuestionnaireIdentity"] not in FAILED_ONCE
        if fail:
            FAILED_ONCE.add(q["QuestionnaireIdentity"])
        JOBS[NEXT[0]] = {"id": NEXT[0], "q": q, "polls": 0, "fail": fail}
        self.send(201, {"JobId": NEXT[0], "ExportStatus": "Created"})

ThreadingHTTPServer(("0.0.0.0", 8000), H).serve_forever()
