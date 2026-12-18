#!/usr/bin/env python3
import hashlib
import hmac
import json
import os
import time
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer

payments = {}
KEY_ID = os.getenv("ELECTRO_SIGNING_KEY_ID", "local-electro-key")
SIGNING_SECRET = os.getenv("ELECTRO_SIGNING_SECRET", "local-only-electro-secret").encode("utf-8")

class Handler(BaseHTTPRequestHandler):
    def send_json(self, status, body):
        data = json.dumps(body).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def read_body(self):
        length = int(self.headers.get("Content-Length", "0"))
        return self.rfile.read(length) if length else b""

    def valid_signature(self, method, path, body):
        key_id = self.headers.get("X-Electro-Key-Id", "")
        timestamp = self.headers.get("X-Electro-Timestamp", "")
        signature = self.headers.get("X-Electro-Signature", "")
        try:
            request_time = int(timestamp)
        except ValueError:
            return False
        if key_id != KEY_ID or abs(int(time.time()) - request_time) > 300:
            return False
        canonical = method.encode() + b"\n" + path.encode() + b"\n" + timestamp.encode() + b"\n" + body
        expected = hmac.new(SIGNING_SECRET, canonical, hashlib.sha256).hexdigest()
        return hmac.compare_digest(expected, signature)

    def require_signature(self, method, body):
        if not self.valid_signature(method, self.path, body):
            self.send_json(401, {"error": "Invalid or expired ElectroCo signature"})
            return False
        return True

    def do_GET(self):
        if self.path == "/health":
            self.send_json(200, {"status": "UP", "biller": "ELECTRO"})
        elif self.path.startswith("/electro/v2/payments/"):
            if not self.require_signature("GET", b""):
                return
            reference = self.path.rsplit("/", 1)[-1]
            self.send_json(200, payments.get(reference, {"paymentStatus": "UNKNOWN", "clientReference": reference}))
        else:
            self.send_json(404, {"error": "Not found"})

    def do_POST(self):
        raw_body = self.read_body()
        if self.path not in ("/electro/v2/inquiries", "/electro/v2/payments"):
            self.send_json(404, {"error": "Not found"})
            return
        if not self.require_signature("POST", raw_body):
            return
        body = json.loads(raw_body or b"{}")
        if self.path == "/electro/v2/inquiries":
            meter = str(body.get("customerAccount", ""))
            if meter.upper() == "NOTFOUND":
                self.send_json(200, {"accountFound": False, "rejectionReason": "Meter number not found"})
            else:
                self.send_json(200, {
                    "accountFound": True,
                    "invoiceId": f"EL-{meter[-6:]}",
                    "amountPiasters": 12550,
                })
        elif self.path == "/electro/v2/payments":
            reference = str(body.get("clientReference", ""))
            meter = str(body.get("customerAccount", ""))
            failed = meter.upper().startswith("FAIL")
            if failed:
                result = {
                    "paymentStatus": "FAILED",
                    "electroReference": f"ELF-{uuid.uuid4().hex[:8]}",
                    "rejectionReason": "Mock biller refused payment for FAIL account",
                    "clientReference": reference,
                }
            else:
                result = {
                    "paymentStatus": "PAID",
                    "electroReference": f"ELC-{uuid.uuid4().hex[:8]}",
                    "clientReference": reference,
                }
            payments[reference] = result
            self.send_json(200, result)

    def log_message(self, format, *args):
        print("ElectroCo:", format % args)

HTTPServer(("0.0.0.0", 8101), Handler).serve_forever()
