#!/usr/bin/env python3
"""
Relais de telechargement de DJParties.

Le serveur Minecraft heberge est souvent refuse par YouTube (IP de centre de donnees, HTTP 403). Ce relais tourne chez
vous : le mod lui demande les infos et l'audio d'une adresse, il lance yt-dlp avec VOTRE adresse IP et rend le fichier.
Ce n'est pas un proxy : il n'accepte que des adresses https de sites de la liste, et un jeton secret (en-tete Bearer).

  GET /api/sante                  -> "ok" (sans jeton)
  GET /api/info?url=...           -> {"title": ..., "duration": secondes, "live": bool}
  GET /api/audio?url=...          -> le fichier audio tel que telecharge (en-tete X-Ext : son extension)

Variables : DJ_RELAY_TOKEN (obligatoire), DJ_RELAY_PORT (8099), DJ_RELAY_HOST (0.0.0.0), YT_DLP (chemin d'un yt-dlp ; sinon le module Python yt_dlp),
DJ_RELAY_MAX_MB (100), DJ_RELAY_PARALLEL (2).
"""
import hmac
import json
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

ALLOWED = ("youtube.com", "youtu.be", "soundcloud.com", "bandcamp.com", "vimeo.com",
           "dailymotion.com", "dai.ly", "twitch.tv", "mixcloud.com", "archive.org")  # = UrlPolicy.ALLOWED_DOMAINS du mod
TOKEN = os.environ.get("DJ_RELAY_TOKEN", "")
YT_DLP = [os.environ["YT_DLP"]] if os.environ.get("YT_DLP") else [sys.executable, "-m", "yt_dlp"]
MAX_MB = int(os.environ.get("DJ_RELAY_MAX_MB", "100"))
SLOTS = threading.BoundedSemaphore(int(os.environ.get("DJ_RELAY_PARALLEL", "2")))
INFO_TIMEOUT, DOWNLOAD_TIMEOUT = 60, 240
_last_update = 0.0
_update_lock = threading.Lock()


def log(msg):
    print(time.strftime("%H:%M:%S"), msg, flush=True)


def check_url(raw):
    """Meme regle que UrlPolicy du mod : https, pas d'identifiants, hote de la liste."""
    if not raw or len(raw) > 400 or any(ord(c) <= 32 or ord(c) == 127 for c in raw):
        return None
    u = urlparse(raw)
    if u.scheme.lower() != "https" or u.username or u.password or not u.hostname:
        return None
    host = u.hostname.lower()
    if any(host == d or host.endswith("." + d) for d in ALLOWED):
        return raw
    return None


def base_cmd():
    return YT_DLP + ["--ignore-config", "--no-playlist", "--playlist-items", "1", "--no-warnings"]


def maybe_update():
    """yt-dlp casse quand un site change : une mise a jour apres un echec, au plus une par heure."""
    global _last_update
    with _update_lock:
        if time.time() - _last_update < 3600:
            return False
        _last_update = time.time()
    log("echec de yt-dlp : tentative de mise a jour")
    r = subprocess.run([sys.executable, "-m", "pip", "install", "-U", "--quiet", "--user", "yt-dlp"],
                       capture_output=True, text=True, timeout=180)
    log("mise a jour : code %d" % r.returncode)
    return r.returncode == 0


def run(cmd, timeout):
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)


def tail(text):
    lines = [l for l in (text or "").strip().splitlines() if l.strip()]
    return " | ".join(lines[-2:])[:500]


class Handler(BaseHTTPRequestHandler):
    server_version = "djparties-relais"

    def log_message(self, fmt, *args):  # pas d'adresses de clients ni d'URL complete dans les journaux
        pass

    def send_json(self, code, obj):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def authorized(self):
        got = self.headers.get("Authorization", "")
        return TOKEN and hmac.compare_digest(got.encode(), ("Bearer " + TOKEN).encode())

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/api/sante":
            return self.send_json(200, {"ok": True})
        if u.path not in ("/api/info", "/api/audio"):
            return self.send_json(404, {"error": "inconnu"})
        if not self.authorized():
            log("refus : jeton absent ou faux")
            return self.send_json(401, {"error": "jeton"})
        url = check_url((parse_qs(u.query).get("url") or [""])[0])
        if url is None:
            return self.send_json(400, {"error": "adresse refusee"})
        if not SLOTS.acquire(timeout=5):
            return self.send_json(429, {"error": "occupe"})
        try:
            (self.info if u.path == "/api/info" else self.audio)(url)
        except subprocess.TimeoutExpired:
            self.send_json(504, {"error": "delai depasse"})
        except Exception as e:  # noqa: BLE001 - jamais de trace vers le client
            log("erreur : %r" % e)
            self.send_json(500, {"error": "erreur interne"})
        finally:
            SLOTS.release()

    def info(self, url):
        cmd = base_cmd() + ["--skip-download", "--print", "%(duration)s\t%(title)s\t%(is_live)s", "--", url]
        r = run(cmd, INFO_TIMEOUT)
        if r.returncode != 0 and maybe_update():
            r = run(cmd, INFO_TIMEOUT)
        if r.returncode != 0:
            log("info refusee : " + tail(r.stderr))
            return self.send_json(502, {"error": tail(r.stderr)})
        line = next((l for l in r.stdout.splitlines() if l.strip()), "")
        parts = line.split("\t", 2)
        live = len(parts) < 3 or parts[2].strip().lower() == "true"
        try:
            duration = float(parts[0])
        except (ValueError, IndexError):
            duration = 0.0
        self.send_json(200, {"title": parts[1] if len(parts) > 1 else "", "duration": duration, "live": live})

    def audio(self, url):
        tmp = tempfile.mkdtemp(prefix="dl-")
        try:
            cmd = base_cmd() + ["-f", "bestaudio/best", "--max-filesize", "%dM" % MAX_MB, "--no-mtime",
                                "-o", os.path.join(tmp, "source.%(ext)s"), "--", url]
            r = run(cmd, DOWNLOAD_TIMEOUT)
            files = [f for f in os.listdir(tmp) if f.startswith("source.") and not f.endswith((".part", ".ytdl"))]
            if r.returncode != 0 or not files:
                log("audio refuse : " + tail(r.stderr))
                return self.send_json(502, {"error": tail(r.stderr) or "aucun fichier"})
            path = os.path.join(tmp, max(files, key=lambda f: os.path.getsize(os.path.join(tmp, f))))
            size = os.path.getsize(path)
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(size))
            self.send_header("X-Ext", os.path.splitext(path)[1].lstrip(".")[:8] or "bin")
            self.end_headers()
            with open(path, "rb") as f:
                shutil.copyfileobj(f, self.wfile, 1 << 16)
            log("audio envoye : %.1f Mo" % (size / 1e6))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)


def main():
    if len(TOKEN) < 24:
        sys.exit("DJ_RELAY_TOKEN absent ou trop court (24 caracteres au moins)")
    host, port = os.environ.get("DJ_RELAY_HOST", "0.0.0.0"), int(os.environ.get("DJ_RELAY_PORT", "8099"))
    log("relais DJParties sur %s:%d" % (host, port))
    ThreadingHTTPServer((host, port), Handler).serve_forever()


if __name__ == "__main__":
    main()
