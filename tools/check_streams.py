#!/usr/bin/env python3
"""Retire de la liste africaine les liens vraiment morts, avant la compilation.

Prudent : on ne retire que les échecs certains (nom de domaine inexistant,
connexion refusée, 404 / 410). Les refus 401 / 403 / 451, les lenteurs et les
erreurs serveur passagères sont gardés : beaucoup de chaînes africaines ne
s'ouvrent que depuis l'Afrique (blocage géographique) et marcheront sur le
téléphone même si le serveur de compilation (aux États-Unis) est refusé.
"""
import concurrent.futures as cf
import os
import socket
import sys
import urllib.error
import urllib.request

UA = "VLC/3.0.20 LibVLC/3.0.20"
DEAD_HTTP = {400, 404, 410}


def check(url, tries=2):
    last = "?"
    for _ in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=15) as r:
                r.read(2048)
                return True, str(r.status)
        except urllib.error.HTTPError as e:
            if e.code in DEAD_HTTP:
                return False, f"HTTP {e.code}"
            return True, f"HTTP {e.code} (gardé)"
        except urllib.error.URLError as e:
            reason = e.reason
            if isinstance(reason, socket.gaierror):
                return False, "domaine inexistant"
            if isinstance(reason, ConnectionRefusedError):
                last = "connexion refusée"
                continue
            last = f"{type(reason).__name__} (gardé)"
        except Exception as e:  # lenteur, coupure, certificat… : on garde
            last = f"{type(e).__name__} (gardé)"
    return last != "connexion refusée", last


def main(path):
    lines = open(path, encoding="utf-8").read().split("\n")
    entries, i = [], 0
    while i < len(lines):
        if lines[i].startswith("#EXTINF") and i + 1 < len(lines):
            entries.append((lines[i], lines[i + 1].strip()))
            i += 2
        else:
            i += 1
    with cf.ThreadPoolExecutor(48) as ex:
        results = list(ex.map(lambda e: check(e[1]), entries))
    kept = [e for e, (ok, _) in zip(entries, results) if ok]
    dead = [(e, why) for e, (ok, why) in zip(entries, results) if not ok]
    with open(path, "w", encoding="utf-8") as f:
        f.write("#EXTM3U\n" + "\n".join(a + "\n" + u for a, u in kept) + "\n")
    msg = f"Chaînes africaines : {len(kept)} gardées, {len(dead)} liens morts retirés (sur {len(entries)})."
    print(msg)
    for (a, u), why in dead:
        print(f"  ✗ {a.rsplit(',', 1)[-1]}  —  {why}")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as s:
            s.write(msg + "\n")
    with open("stream_check.txt", "w", encoding="utf-8") as f:
        f.write(msg + "\n")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/afrique.m3u")
