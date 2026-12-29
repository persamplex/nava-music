#!/usr/bin/env python3
"""Nava profile backend: no signup, device-hash + app secret identity.
SQLite storage. Sections: profile, taste, likes, settings.
Privacy: rejects/strips file paths and URIs; no raw device identifiers.
"""
import hashlib, hmac, json, os, re, secrets, sqlite3, threading, time
from datetime import datetime, timedelta
try:
    from zoneinfo import ZoneInfo
    TEHRAN = ZoneInfo("Asia/Tehran")
except Exception:
    TEHRAN = None
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DB = os.environ.get("NAVA_API_DB", "/data/nava-api.db")
MAX_BODY = 256 * 1024
TRANSFER_TTL = 2 * 60 * 60  # abandoned reservations become available again
SECTIONS = {"profile", "taste", "likes", "settings"}
lock = threading.Lock()
hits = {}

def db():
    os.makedirs(os.path.dirname(DB), exist_ok=True)
    c = sqlite3.connect(DB)
    c.execute("PRAGMA journal_mode=WAL")
    c.execute("CREATE TABLE IF NOT EXISTS devices(device_hash TEXT PRIMARY KEY, secret_hash TEXT NOT NULL, created_at INTEGER, last_seen INTEGER)")
    c.execute("CREATE TABLE IF NOT EXISTS sections(device_hash TEXT, section TEXT, data TEXT, updated_at INTEGER, PRIMARY KEY(device_hash, section))")
    c.execute("CREATE TABLE IF NOT EXISTS points(device_hash TEXT PRIMARY KEY, balance INTEGER NOT NULL, updated_at INTEGER)")
    c.execute("CREATE TABLE IF NOT EXISTS point_ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, device_hash TEXT, delta INTEGER, reason TEXT, ref TEXT, created_at INTEGER)")
    c.execute("CREATE TABLE IF NOT EXISTS wheel_spins(device_hash TEXT, spin_date TEXT, reward INTEGER, segment INTEGER, claim_id TEXT, created_at INTEGER, PRIMARY KEY(device_hash, spin_date), UNIQUE(device_hash, claim_id))")
    c.execute("""CREATE TABLE IF NOT EXISTS transfer_reservations(
        device_hash TEXT NOT NULL, transfer_id TEXT NOT NULL,
        status TEXT NOT NULL CHECK(status IN ('reserved','committed','released','expired')),
        created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
        PRIMARY KEY(device_hash, transfer_id))""")
    c.execute("CREATE INDEX IF NOT EXISTS transfer_reservations_active ON transfer_reservations(device_hash,status,expires_at)")
    return c

WHEEL_REWARDS = [1, 2, 3, 5, 2, 10, 3, 20]
WHEEL_WEIGHTS = [28, 24, 18, 10, 12, 4, 3, 1]
WELCOME_POINTS = 0

def tehran_now():
    return datetime.now(TEHRAN) if TEHRAN else datetime.utcnow() + timedelta(hours=3, minutes=30)

def wheel_state(c, device):
    now = tehran_now(); today = now.date().isoformat()
    nxt = datetime.combine(now.date() + timedelta(days=1), datetime.min.time(), tzinfo=TEHRAN) if TEHRAN else now.replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(days=1)
    row = c.execute("SELECT balance FROM points WHERE device_hash=?", (device,)).fetchone()
    if row is None:
        c.execute("INSERT INTO points VALUES(?,?,?)", (device, 0, int(time.time())))
        balance = 0
    else:
        balance = int(row[0])
        gift = c.execute("SELECT COALESCE(SUM(delta),0) FROM point_ledger WHERE device_hash=? AND reason='welcome' AND delta>0", (device,)).fetchone()[0]
        reversed_gift = c.execute("SELECT COALESCE(SUM(-delta),0) FROM point_ledger WHERE device_hash=? AND reason='welcome_reversal'", (device,)).fetchone()[0]
        remaining_gift = max(0, int(gift) - int(reversed_gift))
        if remaining_gift:
            reversal = min(balance, remaining_gift)
            balance -= reversal
            c.execute("UPDATE points SET balance=?, updated_at=? WHERE device_hash=?",
                      (balance, int(time.time()), device))
            c.execute("INSERT INTO point_ledger(device_hash,delta,reason,ref,created_at) VALUES(?,?,?,?,?)",
                      (device, -reversal, "welcome_reversal", today, int(time.time())))
    spin = c.execute("SELECT reward,segment,claim_id,created_at FROM wheel_spins WHERE device_hash=? AND spin_date=?",
                     (device, today)).fetchone()
    # Reservations affect spendable balance, not the durable point ledger.
    reserved = c.execute("SELECT COUNT(*) FROM transfer_reservations WHERE device_hash=? AND status='reserved' AND expires_at>?",
                         (device, int(time.time()))).fetchone()[0]
    return {
        "balance": max(0, balance - reserved), "totalBalance": balance, "reservedBalance": reserved,
        "canSpin": spin is None, "spinDate": today,
        "nextSpinAt": int(nxt.timestamp() * 1000), "serverTime": int(time.time() * 1000),
        "timezone": "Asia/Tehran", "rewards": WHEEL_REWARDS,
        "lastReward": int(spin[0]) if spin else None,
        "lastSegment": int(spin[1]) if spin else None,
    }

def transfer_action(c, device, transfer_id, action):
    """An idempotent accounting operation for a verified, authorized transfer.
    Caller must run this inside a committed BEGIN IMMEDIATE transaction.
    No audio, metadata, URLs or file paths enter this ledger. The authorized
    transfer component, not this ledger, is responsible for verifying success.
    """
    now = int(time.time())
    c.execute("UPDATE transfer_reservations SET status='expired',updated_at=? WHERE device_hash=? AND status='reserved' AND expires_at<=?",
              (now, device, now))
    before = wheel_state(c, device)
    row = c.execute("SELECT status,expires_at FROM transfer_reservations WHERE device_hash=? AND transfer_id=?",
                    (device, transfer_id)).fetchone()
    status, expires = row if row else (None, 0)
    code, error, duplicate = 200, None, False
    if action == "reserve":
        if status == "reserved":
            duplicate = True
        elif status is not None:
            code, error = 409, "transfer_" + status
        elif before["balance"] < 1:
            code, error = 409, "insufficient_points"
        else:
            status, expires = "reserved", now + TRANSFER_TTL
            c.execute("INSERT INTO transfer_reservations VALUES(?,?,?,?,?,?)",
                      (device, transfer_id, status, now, expires, now))
    elif action == "commit":
        if status == "committed":
            duplicate = True
        elif status != "reserved":
            code, error = 409, "transfer_" + (status or "not_reserved")
        else:
            # Only a live reservation can be consumed, exactly once.
            changed = c.execute("UPDATE points SET balance=balance-1,updated_at=? WHERE device_hash=? AND balance>=1",
                                (now, device)).rowcount
            if changed != 1:
                code, error = 409, "insufficient_points"
            else:
                status = "committed"
                c.execute("UPDATE transfer_reservations SET status=?,updated_at=? WHERE device_hash=? AND transfer_id=?",
                          (status, now, device, transfer_id))
                c.execute("INSERT INTO point_ledger(device_hash,delta,reason,ref,created_at) VALUES(?,?,?,?,?)",
                          (device, -1, "authorized_transfer", transfer_id, now))
    elif action == "release":
        if status is None:
            # A release may race an earlier request whose response timed out.
            # Record a tombstone so a delayed reservation cannot strand a coin.
            status, expires = "released", 0
            c.execute("INSERT INTO transfer_reservations VALUES(?,?,?,?,?,?)",
                      (device, transfer_id, status, now, expires, now))
        elif status == "reserved":
            status = "released"
            c.execute("UPDATE transfer_reservations SET status=?,updated_at=? WHERE device_hash=? AND transfer_id=?",
                      (status, now, device, transfer_id))
        elif status in ("released", "expired"):
            duplicate = True
        else:
            code, error = 409, "transfer_committed"
    else:
        raise ValueError("unknown transfer action")
    result = wheel_state(c, device)
    result.update({"ok": code == 200, "transferId": transfer_id,
                   "transferState": status or "not_reserved", "idempotent": duplicate,
                   "reservationExpiresAt": expires * 1000})
    if error:
        result["error"] = error
    return code, result

def clean(v):
    if isinstance(v, dict):
        return {k: clean(x) for k, x in v.items()
                if k.lower() not in ("uri", "path", "filepath", "file_path", "url", "photo", "imei", "androidid", "android_id")}
    if isinstance(v, list):
        return [clean(x) for x in v[:500]]
    if isinstance(v, str):
        if v.startswith(("file://", "content://", "/storage/", "/sdcard/")):
            return ""
        return v[:500]
    return v

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send_json(self, code, obj):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers(); self.wfile.write(body)
    def rate_ok(self):
        ip = self.headers.get("X-Real-IP", self.client_address[0])
        now = time.time(); q = [t for t in hits.get(ip, []) if now - t < 60]
        q.append(now); hits[ip] = q
        return len(q) <= 120
    def body(self):
        n = int(self.headers.get("Content-Length", 0))
        if n <= 0 or n > MAX_BODY: return None
        try: return json.loads(self.rfile.read(n).decode("utf-8"))
        except Exception: return None
    def auth(self, register=False, payload=None):
        device = (self.headers.get("X-Device-Id") or (payload or {}).get("deviceId", "")).strip().lower()
        secret = (self.headers.get("X-Nava-Secret") or (payload or {}).get("secret", "")).strip()
        if not re.fullmatch(r"[a-f0-9]{64}", device) or len(secret) < 32:
            return None
        sh = hashlib.sha256(secret.encode()).hexdigest()
        with lock, db() as c:
            row = c.execute("SELECT secret_hash FROM devices WHERE device_hash=?", (device,)).fetchone()
            if row is None:
                if not register: return None
                c.execute("INSERT INTO devices VALUES(?,?,?,?)", (device, sh, int(time.time()), int(time.time())))
            elif not hmac.compare_digest(row[0], sh):
                return None
            else:
                c.execute("UPDATE devices SET last_seen=? WHERE device_hash=?", (int(time.time()), device))
        return device
    def do_GET(self):
        if self.path.rstrip("/") in ("/healthz", "/v1/healthz", ""):
            return self.send_json(200, {"ok": True, "service": "nava-api"})
        if not self.rate_ok(): return self.send_json(429, {"error": "rate_limited"})
        if self.path.rstrip("/") == "/v1/points":
            device = self.auth(register=True)
            if not device: return self.send_json(401, {"error": "unauthorized"})
            with lock, db() as c:
                return self.send_json(200, wheel_state(c, device))
        m = re.fullmatch(r"/v1/(sync|profile|taste|likes|settings)", self.path.rstrip("/"))
        if not m: return self.send_json(404, {"error": "not_found"})
        device = self.auth()
        if not device: return self.send_json(401, {"error": "unauthorized"})
        with lock, db() as c:
            if m.group(1) == "sync":
                rows = c.execute("SELECT section,data,updated_at FROM sections WHERE device_hash=?", (device,)).fetchall()
                return self.send_json(200, {"sections": {s: {"data": json.loads(d), "updatedAt": u} for s, d, u in rows}})
            row = c.execute("SELECT data,updated_at FROM sections WHERE device_hash=? AND section=?",
                            (device, m.group(1))).fetchone()
            return self.send_json(200, {"data": json.loads(row[0]) if row else {}, "updatedAt": row[1] if row else 0})
    def do_PUT(self): self.write()
    def do_POST(self):
        transfer = re.fullmatch(r"/v1/points/transfer/(reserve|commit|release)", self.path.rstrip("/"))
        if transfer:
            if not self.rate_ok(): return self.send_json(429, {"error": "rate_limited"})
            payload = self.body()
            if not isinstance(payload, dict):
                return self.send_json(400, {"error": "bad_json"})
            transfer_id = str(payload.get("transferId") or "")
            if not re.fullmatch(r"[A-Za-z0-9._-]{8,80}", transfer_id):
                return self.send_json(400, {"error": "bad_transfer_id"})
            device = self.auth()
            if not device: return self.send_json(401, {"error": "unauthorized"})
            with lock, db() as c:
                c.execute("BEGIN IMMEDIATE")
                code, result = transfer_action(c, device, transfer_id, transfer.group(1))
            # Commit the transaction before returning success to the client.
            return self.send_json(code, result)
        if self.path.rstrip("/") == "/v1/register":
            payload = self.body()
            if payload is None: return self.send_json(400, {"error": "bad_json"})
            if not self.rate_ok(): return self.send_json(429, {"error": "rate_limited"})
            device = self.auth(register=True, payload=payload)
            if not device: return self.send_json(401, {"error": "unauthorized"})
            return self.send_json(200, {"ok": True})
        if self.path.rstrip("/") == "/v1/wheel/spin":
            payload = self.body() or {}
            if not self.rate_ok(): return self.send_json(429, {"error": "rate_limited"})
            claim = str(payload.get("claimId") or "").strip()
            if not re.fullmatch(r"[A-Za-z0-9._-]{8,80}", claim):
                return self.send_json(400, {"error": "bad_claim_id"})
            device = self.auth(register=True, payload=payload)
            if not device: return self.send_json(401, {"error": "unauthorized"})
            with lock, db() as c:
                c.execute("BEGIN IMMEDIATE")
                state = wheel_state(c, device); today = state["spinDate"]
                old = c.execute("SELECT reward,segment,spin_date FROM wheel_spins WHERE device_hash=? AND claim_id=?",
                                (device, claim)).fetchone()
                if old:
                    out = wheel_state(c, device)
                    out.update({"ok": True, "reward": int(old[0]), "segment": int(old[1]),
                                "idempotent": True, "alreadyClaimed": True})
                    return self.send_json(200, out)
                if not state["canSpin"]:
                    state.update({"ok": False, "error": "already_spun", "alreadyClaimed": True})
                    return self.send_json(409, state)
                segment = secrets.choice([i for i, w in enumerate(WHEEL_WEIGHTS) for _ in range(w)])
                reward = WHEEL_REWARDS[segment]; now = int(time.time())
                c.execute("INSERT INTO wheel_spins VALUES(?,?,?,?,?,?)",
                          (device, today, reward, segment, claim, now))
                c.execute("UPDATE points SET balance=balance+?, updated_at=? WHERE device_hash=?",
                          (reward, now, device))
                c.execute("INSERT INTO point_ledger(device_hash,delta,reason,ref,created_at) VALUES(?,?,?,?,?)",
                          (device, reward, "daily_wheel", claim, now))
                out = wheel_state(c, device)
                out.update({"ok": True, "reward": reward, "segment": segment, "idempotent": False})
                return self.send_json(200, out)
        self.write()
    def write(self):
        if not self.rate_ok(): return self.send_json(429, {"error": "rate_limited"})
        m = re.fullmatch(r"/v1/(sync|profile|taste|likes|settings)", self.path.rstrip("/"))
        if not m: return self.send_json(404, {"error": "not_found"})
        payload = self.body()
        if payload is None: return self.send_json(400, {"error": "bad_json"})
        device = self.auth()
        if not device: return self.send_json(401, {"error": "unauthorized"})
        incoming = {}
        if m.group(1) == "sync":
            for name, sec in (payload.get("sections") or {}).items():
                if name in SECTIONS and isinstance(sec, dict):
                    incoming[name] = (clean(sec.get("data") or {}), int(sec.get("updatedAt") or 0))
        else:
            incoming[m.group(1)] = (clean(payload.get("data") or {}), int(payload.get("updatedAt") or time.time() * 1000))
        saved = []
        with lock, db() as c:
            for name, (data, updated) in incoming.items():
                row = c.execute("SELECT updated_at FROM sections WHERE device_hash=? AND section=?",
                                (device, name)).fetchone()
                if row is None or updated >= row[0]:
                    c.execute("INSERT OR REPLACE INTO sections VALUES(?,?,?,?)",
                              (device, name, json.dumps(data, ensure_ascii=False), updated))
                    saved.append(name)
        return self.send_json(200, {"ok": True, "saved": saved})

if __name__ == "__main__":
    with db(): pass
    ThreadingHTTPServer(("0.0.0.0", 8080), H).serve_forever()
