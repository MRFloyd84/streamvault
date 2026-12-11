#!/usr/bin/env python3
"""Single-user snapshot sync. Bind loopback; require a trusted HTTPS reverse proxy."""
import os, json, hmac, hashlib, threading, tempfile
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = os.environ.get("STREAMVAULT_SYNC_TOKEN", "")
if len(TOKEN) < 32 or not TOKEN.isascii():
    raise SystemExit("Set STREAMVAULT_SYNC_TOKEN to a random token (>=32 ASCII characters).")
DIR = Path(os.environ.get("STREAMVAULT_SYNC_DIR", "./sync-data")).resolve()
DIR.mkdir(parents=True, exist_ok=True, mode=0o700)
FILE = DIR / "snapshot.json"
MAX = 4 * 1024 * 1024
LOCK = threading.Lock()
EMPTY = b'{"format":1,"library":{},"progress":{}}'

def current():
    return FILE.read_bytes() if FILE.exists() else EMPTY

def etag(data):
    return '"' + hashlib.sha256(data).hexdigest() + '"'

class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass
    def allowed(self):
        if self.path != "/snapshot":
            self.send_error(404); return False
        header = self.headers.get("Authorization", "")
        if not hmac.compare_digest(header.encode("utf-8"), ("Bearer " + TOKEN).encode("utf-8")):
            self.send_error(401); return False
        return True
    def reply(self, status, data=b"", revision=None, empty=False):
        self.send_response(status)
        self.send_header("Content-Type","application/json")
        self.send_header("Cache-Control","no-store")
        self.send_header("Content-Length", str(len(data)))
        if revision is not None: self.send_header("ETag", revision)
        if empty: self.send_header("X-StreamVault-Empty","1")
        self.end_headers()
        if data: self.wfile.write(data)
    def do_GET(self):
        if not self.allowed(): return
        with LOCK:
            data = current()
            self.reply(200, data, etag(data), not FILE.exists())
    def do_PUT(self):
        if not self.allowed(): return
        try:
            n = int(self.headers.get("Content-Length","0"))
            if not 0 < n <= MAX: raise ValueError()
            raw = self.rfile.read(n)
            if len(raw) != n: raise ValueError()
            item = json.loads(raw)
            if not isinstance(item,dict) or item.get("format") != 1: raise ValueError()
            if not all(isinstance(item.get(k),dict) for k in ("library","progress")): raise ValueError()
            for k,v in item["library"].items():
                entry=json.loads(v)
                if not isinstance(entry,dict) or entry.get("id") != k or not isinstance(entry.get("title"),str) or not isinstance(entry.get("playlist"),str): raise ValueError()
                if not entry["playlist"].startswith("https://"): raise ValueError()
            if any(type(v) is not int or v<0 for v in item["progress"].values()): raise ValueError()
        except (ValueError,TypeError,KeyError):
            self.send_error(400); return
        with LOCK:
            if self.headers.get("If-Match") != etag(current()):
                self.reply(412); return
            fd,tmp=tempfile.mkstemp(dir=DIR)
            try:
                with os.fdopen(fd,"wb") as out:
                    out.write(raw); out.flush(); os.fsync(out.fileno())
                os.replace(tmp,FILE)
            finally:
                if os.path.exists(tmp): os.unlink(tmp)
            self.reply(204, revision=etag(raw))

if __name__ == "__main__":
    server=ThreadingHTTPServer(("127.0.0.1",int(os.environ.get("STREAMVAULT_SYNC_PORT","8765"))),Handler)
    print("StreamVault sync on loopback; use trusted HTTPS reverse proxy.",flush=True)
    server.serve_forever()
