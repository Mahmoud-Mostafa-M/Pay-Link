#!/usr/bin/env python3
import json
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer

payments = {}

class Handler(BaseHTTPRequestHandler):
    def send_json(self, status, body):
        data = json.dumps(body).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def read_json(self):
        length = int(self.headers.get("Content-Length", "0"))
        return json.loads(self.rfile.read(length)) if length else {}

    def do_GET(self):
        if self.path == "/health":
            self.send_json(200, {"status": "UP", "biller": "ELECTRO"})
        elif self.path.startswith("/electro/v1/payments/"):
            reference = self.path.rsplit("/", 1)[-1]
            self.send_json(200, payments.get(reference, {"status": "UNKNOWN", "reference": reference}))
        else:
            self.send_json(404, {"error": "Not found"})

    def do_POST(self):
        if self.path == "/electro/v1/inquiry":
            body = self.read_json()
            meter = str(body.get("meterNumber", ""))
            if meter.upper() == "NOTFOUND":
                self.send_json(404, {"found": False, "reason": "Meter number not found"})
            else:
                self.send_json(200, {"found": True, "billNumber": f"EL-{meter[-6:]}", "amount": "125.50"})
        elif self.path == "/electro/v1/pay":
            body = self.read_json()
            reference = str(body.get("reference", ""))
            meter = str(body.get("meterNumber", ""))
            failed = meter.upper().startswith("FAIL")
            if failed:
                result = {"status": "FAILED", "billerRef": f"ELF-{uuid.uuid4().hex[:8]}", "reason": "Mock biller refused payment for FAIL account", "reference": reference}
            else:
                result = {"status": "PAID", "billerRef": f"ELC-{uuid.uuid4().hex[:8]}", "reference": reference}
            payments[reference] = result
            self.send_json(200, result)
        else:
            self.send_json(404, {"error": "Not found"})

    def log_message(self, format, *args):
        print("ElectroCo:", format % args)

HTTPServer(("0.0.0.0", 8101), Handler).serve_forever()
