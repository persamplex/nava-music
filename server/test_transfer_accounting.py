#!/usr/bin/env python3
"""Isolated accounting tests: synthetic device IDs, no remote media requests."""
import concurrent.futures
import json
import os
import sqlite3
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request

import api_server as api

class TransferTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.old_db = api.DB
        api.DB = os.path.join(self.tmp.name, "nava.db")
        api.hits.clear()
        self.device = "a" * 64
        self.secret = "x" * 48
        self.start()
        self.assertEqual(self.request("/register", {"deviceId": self.device, "secret": self.secret})[0], 200)
        self.assertEqual(self.request("/points")[1]["balance"], 0)

    def start(self):
        env = os.environ.copy()
        env["NAVA_API_DB"] = api.DB
        self.process = subprocess.Popen([sys.executable, "-B", "-c",
            "import api_server as a; s=a.ThreadingHTTPServer(('127.0.0.1',0),a.H); print(s.server_port,flush=True); s.serve_forever()"],
            env=env, cwd=os.path.dirname(os.path.abspath(__file__)), stdout=subprocess.PIPE, text=True)
        port = self.process.stdout.readline().strip()
        self.url = "http://127.0.0.1:%s/v1" % port

    def stop(self):
        self.process.terminate()
        self.process.wait(timeout=5)
        self.process.stdout.close()

    def tearDown(self):
        self.stop()
        api.DB = self.old_db
        self.tmp.cleanup()

    def request(self, path, payload=None, device=None, secret=None):
        req = urllib.request.Request(self.url + path,
            data=json.dumps(payload).encode() if payload is not None else None,
            headers={"X-Device-Id": device or self.device,
                     "X-Nava-Secret": secret or self.secret,
                     "Content-Type": "application/json"})
        try:
            response = urllib.request.urlopen(req, timeout=5)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            return response.status, json.loads(response.read())

    def seed(self, coins):
        with api.db() as c:
            c.execute("UPDATE points SET balance=? WHERE device_hash=?", (coins, self.device))

    def op(self, action, ref="transfer-demo-01"):
        return self.request("/points/transfer/" + action, {"transferId": ref})

    def accounting(self):
        with api.db() as c:
            actual = c.execute("SELECT balance FROM points WHERE device_hash=?", (self.device,)).fetchone()[0]
            ledger = c.execute("SELECT delta,reason,ref FROM point_ledger WHERE device_hash=? AND reason='authorized_transfer'",
                               (self.device,)).fetchall()
        return actual, ledger

    def test_zero_balance_and_auth(self):
        code, data = self.op("reserve")
        self.assertEqual((code, data["error"]), (409, "insufficient_points"))
        self.assertEqual(self.accounting(), (0, []))
        self.assertEqual(self.request("/points/transfer/reserve", {"transferId": "bad"}, secret="wrong" * 8)[0], 400)
        self.assertEqual(self.request("/points/transfer/reserve", {"transferId": "valid-ref-01"}, secret="wrong" * 8)[0], 401)
        self.assertEqual(self.request("/points/transfer/reserve", [1,2])[0], 400)

    def test_success_retry_and_restart(self):
        self.seed(2)
        code, data = self.op("reserve")
        self.assertEqual((code, data["balance"], data["totalBalance"]), (200, 1, 2))
        self.assertEqual(self.accounting(), (2, []))
        code, data = self.op("reserve")
        self.assertTrue(data["idempotent"])
        self.stop()
        # Restart the actual serving process and reopen the same SQLite DB.
        self.start()
        self.assertEqual(self.request("/points")[1]["balance"], 1)
        code, data = self.op("commit")
        self.assertEqual((code, data["transferState"], data["balance"]), (200, "committed", 1))
        for _ in range(3):
            code, data = self.op("commit")
            self.assertEqual(code, 200)
            self.assertTrue(data["idempotent"])
        self.assertEqual(self.op("release")[0], 409)
        self.assertEqual(self.op("reserve")[0], 409)
        self.assertEqual(self.accounting(), (1, [(-1, "authorized_transfer", "transfer-demo-01")]))

    def test_cancel_and_delayed_reserve(self):
        self.seed(1)
        self.assertEqual(self.op("reserve")[0], 200)
        self.assertEqual(self.op("release")[1]["balance"], 1)
        self.assertTrue(self.op("release")[1]["idempotent"])
        self.assertEqual(self.op("commit")[0], 409)
        self.assertEqual(self.op("reserve")[0], 409)
        self.assertEqual(self.op("release", "transfer-late-02")[0], 200)
        self.assertEqual(self.op("reserve", "transfer-late-02")[0], 409)
        self.assertEqual(self.accounting(), (1, []))

    def test_concurrent_reservations_and_commit(self):
        self.seed(2)
        refs = ["transfer-concurrent-%02d" % i for i in range(8)]
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda ref: self.op("reserve", ref), refs))
        winners = [ref for ref, res in zip(refs, results) if res[0] == 200]
        self.assertEqual(len(winners), 2)
        self.assertEqual(self.request("/points")[1]["balance"], 0)
        self.assertEqual(self.accounting(), (2, []))
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda _: self.op("commit", winners[0]), range(6)))
        self.assertTrue(all(res[0] == 200 for res in results))
        self.assertEqual(self.accounting(), (1, [(-1, "authorized_transfer", winners[0])]))
        self.assertEqual(self.op("release", winners[1])[1]["balance"], 1)

    def test_expiry_is_not_debit(self):
        self.seed(1)
        self.assertEqual(self.op("reserve")[0], 200)
        with api.db() as c:
            c.execute("UPDATE transfer_reservations SET expires_at=? WHERE transfer_id=?", (int(time.time())-1, "transfer-demo-01"))
        self.assertEqual(self.request("/points")[1]["balance"], 1)
        code, data = self.op("commit")
        self.assertEqual((code, data["error"]), (409, "transfer_expired"))
        self.assertEqual(self.accounting(), (1, []))

    def test_additive_migration_preserves_existing_data(self):
        # Simulate a v3.18 database missing the newly introduced table.
        self.seed(5)
        spin = self.request("/wheel/spin", {"claimId": "spin-before-upgrade"})
        self.assertEqual(spin[0], 200)
        self.stop()
        with sqlite3.connect(api.DB) as c:
            c.execute("DROP TABLE transfer_reservations")
            old_spin = c.execute("SELECT * FROM wheel_spins").fetchall()
            old_ledger = c.execute("SELECT * FROM point_ledger").fetchall()
        self.start()
        code, result = self.request("/points")
        self.assertEqual((code, result["balance"], result["canSpin"]), (200, 5 + spin[1]["reward"], False))
        with sqlite3.connect(api.DB) as c:
            self.assertEqual(c.execute("SELECT * FROM wheel_spins").fetchall(), old_spin)
            self.assertEqual(c.execute("SELECT * FROM point_ledger").fetchall(), old_ledger)
            self.assertTrue(c.execute("SELECT name FROM sqlite_master WHERE name='transfer_reservations'").fetchone())

    def test_wheel_and_device_isolation(self):
        self.seed(1)
        self.assertEqual(self.op("reserve")[0], 200)
        spin = self.request("/wheel/spin", {"claimId": "spin-test-01"})
        self.assertEqual(spin[0], 200)
        self.assertEqual(spin[1]["balance"], spin[1]["reward"])
        self.assertFalse(self.request("/points")[1]["canSpin"])
        code, data = self.request("/wheel/spin", {"claimId": "spin-test-01"})
        self.assertTrue(data["idempotent"])
        self.assertEqual(data["balance"], spin[1]["reward"])
        self.assertEqual(self.request("/register", {"deviceId":"b"*64, "secret":"y"*48},device="b"*64,secret="y"*48)[0],200)
        code, data = self.request("/points/transfer/commit", {"transferId":"transfer-demo-01"},device="b"*64,secret="y"*48)
        self.assertEqual((code, data["error"]), (409, "transfer_not_reserved"))
        self.assertEqual(self.op("commit")[1]["balance"], spin[1]["reward"])

if __name__ == "__main__":
    unittest.main(verbosity=2)
