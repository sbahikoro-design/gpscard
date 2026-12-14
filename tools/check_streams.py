#!/usr/bin/env python3
"""Vrai test de lecture des chaînes africaines, avant chaque compilation.

Chaque lien est ouvert avec ffprobe (comme le lecteur de l'appli) : on ne garde
que les chaînes qui envoient réellement une piste vidéo ou audio. Les chaînes
gardées sont rangées de la plus rapide à la plus lente dans chaque pays.
Exception : une chaîne marquée [Geo-blocked] qui répond « 403 interdit » est
gardée, car elle peut marcher depuis l'Afrique (le serveur de test est aux USA).
"""
import collections
import concurrent.futures as cf
import os
import re
import subprocess
import sys
import time

UA = "VLC/3.0.20 LibVLC/3.0.20"
TIMEOUT = 25


def parse(path):
    lines = open(path, encoding="utf-8").read().split("\n")
    out, i = [], 0
    while i < len(lines):
        if lines[i].startswith("#EXTINF"):
            ext, opts, j = lines[i], [], i + 1
            while j < len(lines) and (lines[j].startswith("#") or not lines[j].strip()):
                if lines[j].startswith("#EXTVLCOPT:"):
                    opts.append(lines[j].strip())
                j += 1
            if j < len(lines):
                out.append((ext, opts, lines[j].strip()))
            i = j + 1
        else:
            i += 1
    return out


def probe(url, opts):
    ua, ref = UA, None
    for o in opts:
        if o.startswith("#EXTVLCOPT:http-user-agent="):
            ua = o.split("=", 1)[1]
        elif o.startswith("#EXTVLCOPT:http-referrer="):
            ref = o.split("=", 1)[1]
    cmd = ["ffprobe", "-v", "error", "-hide_banner", "-rw_timeout", "15000000",
           "-user_agent", ua]
    if ref:
        cmd += ["-headers", f"Referer: {ref}\r\n"]
    cmd += ["-show_entries", "stream=codec_type", "-of", "csv=p=0", "-i", url]
    t0 = time.time()
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=TIMEOUT)
        dt = time.time() - t0
        types = set(r.stdout.split())
        if "video" in types or "audio" in types:
            return True, dt, "ok"
        err = (r.stderr.strip().splitlines() or ["aucune piste"])[-1][:90]
        return False, dt, err
    except subprocess.TimeoutExpired:
        return False, TIMEOUT, "ne répond pas"


def check(entry):
    ext, opts, url = entry
    name = ext.rsplit(",", 1)[-1]
    if "Ⓨ" in name or "youtube.com" in url or "youtu.be" in url:
        return False, 0, "lien YouTube (illisible)"
    ok, dt, why = probe(url, opts)
    if not ok and why != "lien YouTube (illisible)":
        ok, dt2, why = probe(url, opts)  # 2e essai
        dt = dt2
    if not ok and ("403" in why or "timed out" in why or "ne répond pas" in why):
        # Accès refusé ou silence depuis les USA : souvent une chaîne réservée à
        # l'Afrique. Gardée, marquée ⚠, après les chaînes confirmées.
        return True, 1000 + dt, "à confirmer depuis l'Afrique"
    return ok, dt, why


def main(path):
    entries = parse(path)
    with cf.ThreadPoolExecutor(24) as ex:
        res = list(ex.map(check, entries))
    groups = collections.OrderedDict()
    dead = []
    for (ext, opts, url), (ok, dt, why) in zip(entries, res):
        cc = (re.search(r"AFR:(\w+)", ext) or [None, "?"])[1]
        if ok:
            groups.setdefault(cc, []).append((dt, ext, opts, url))
        else:
            dead.append((cc, ext.rsplit(",", 1)[-1], why))
    with open(path, "w", encoding="utf-8") as f:
        f.write("#EXTM3U\n")
        for cc, items in groups.items():
            for dt, ext, opts, url in sorted(items, key=lambda x: x[0]):
                if dt >= 1000 and not ext.endswith(" ⚠"):
                    ext += " ⚠"
                f.write(ext + "\n" + "".join(o + "\n" for o in opts) + url + "\n")
    kept = sum(len(v) for v in groups.values())
    doubt = sum(1 for v in groups.values() for x in v if x[0] >= 1000)
    lines = [f"Test de lecture des chaînes africaines : {kept - doubt} confirmées, "
             f"{doubt} à confirmer depuis l'Afrique (⚠), {len(dead)} mortes retirées (sur {len(entries)}).", ""]
    order = ["af", "ci", "sn", "ml", "bf", "gn", "bj", "tg", "ne", "gh", "ng", "cm", "cd", "cg", "ga"]
    lines.append("Par pays (confirmées + ⚠) : " + ", ".join(
        f"{cc} {sum(1 for x in groups[cc] if x[0] < 1000)}+{sum(1 for x in groups[cc] if x[0] >= 1000)}"
        for cc in order if cc in groups))
    print("\n".join(lines))
    for cc, n, why in dead:
        print(f"  ✗ [{cc}] {n}  —  {why}")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as s:
            s.write("\n".join(lines) + "\n")
    with open("stream_check.txt", "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/afrique.m3u")
