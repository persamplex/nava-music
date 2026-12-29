#!/usr/bin/env python3
"""Tiny Nava diagnostics receiver. POST /logs -> JSONL, GET /healthz.
Guards: 64KB body, 30 req/min/IP, schema validation, field whitelisting/caps.
No file paths/URIs are stored even if a client sends them."""
import json, os, re, time
from collections import defaultdict, deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

LOG_DIR = Path(os.environ.get("NAVA_LOG_DIR", "/logs"))
MAX_BODY = 64 * 1024
hits = defaultdict(deque)
DROP_KEYS = {"uri", "path", "file", "url", "artworkUrl", "previewUrl"}

def clean(value, depth=0):
    if depth > 4:
        return None
    if isinstance(value, dict):
        return {str(k)[:40]: clean(v, depth + 1) for k, v in list(value.items())[:30]
                if k not in DROP_KEYS}
    if isinstance(value, list):
        return [clean(v, depth + 1) for v in value[:30]]
    if isinstance(value, str):
        return value[:200]
    if isinstance(value, (int, float, bool)) or value is None:
        return value
    return str(value)[:200]

def rate_ok(ip):
    now = time.time()
    q = hits[ip]
    while q and q[0] < now - 60:
        q.popleft()
    if len(q) >= 30:
        return False
    q.append(now)
    return True

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, code, obj):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.rstrip("/") in ("/healthz", "/logs/healthz"):
            self.reply(200, {"status": "ok"})
        else:
            self.reply(404, {"error": "not found"})

    def do_POST(self):
        if self.path.rstrip("/") not in ("/logs", ""):
            return self.reply(404, {"error": "not found"})
        ip = self.headers.get("X-Real-IP", self.client_address[0])
        if not rate_ok(ip):
            return self.reply(429, {"error": "rate limited"})
        if self.headers.get("X-Nava-Log") != "1":
            return self.reply(403, {"error": "bad client"})
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > MAX_BODY:
            return self.reply(413, {"error": "body size"})
        try:
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
        except Exception:
            return self.reply(400, {"error": "bad json"})
        install = str(payload.get("installId", ""))
        events = payload.get("events")
        if not re.fullmatch(r"[A-Za-z0-9-]{8,64}", install) or not isinstance(events, list) \
                or not (1 <= len(events) <= 50):
            return self.reply(400, {"error": "bad schema"})
        LOG_DIR.mkdir(parents=True, exist_ok=True)
        day = time.strftime("%Y%m%d", time.gmtime())
        path = LOG_DIR / f"events-{day}.jsonl"
        stored = 0
        with path.open("a", encoding="utf-8") as fh:
            for event in events:
                if not isinstance(event, dict):
                    continue
                kind = str(event.get("type", ""))
                if not re.fullmatch(r"[a-z_]{1,40}", kind):
                    continue
                record = {"receivedAt": int(time.time() * 1000), "installId": install,
                          "appVersion": str(payload.get("appVersion", ""))[:20],
                          "event": clean(event)}
                fh.write(json.dumps(record, ensure_ascii=False) + "\n")
                stored += 1
        # retention: drop files older than 14 days
        cutoff = time.time() - 14 * 86400
        for old in LOG_DIR.glob("events-*.jsonl"):
            try:
                if old.stat().st_mtime < cutoff:
                    old.unlink()
            except OSError:
                pass
        self.reply(200, {"stored": stored})

if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
