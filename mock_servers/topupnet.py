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
        self.end_headers(); self.wfile.write(data)

    def read_json(self):
        length = int(self.headers.get("Content-Length", "0"))
        return json.loads(self.rfile.read(length)) if length else {}

    def do_GET(self):
        if self.path == "/health":
            self.send_json(200, {"status": "UP", "biller": "TOPUPNET"})
        elif self.path.startswith("/topupnet/v1/topups/"):
            reference = self.path.rsplit("/", 1)[-1]
            self.send_json(200, payments.get(reference, {"status": "PENDING", "reference": reference}))
        else:
            self.send_json(404, {"error": "Not found"})

    def do_POST(self):
        if self.path != "/topupnet/v1/topups":
            self.send_json(404, {"error": "Not found"})
            return
        body = self.read_json()
        reference = str(body.get("reference", ""))
        phone = str(body.get("phoneNumber", ""))
        status = "failed" if phone.upper().startswith("FAIL") else "pending"
        result = {"status": status, "billerRef": f"TUN-{uuid.uuid4().hex[:8]}", "reference": reference}
        payments[reference] = result
        self.send_json(202, result)

    def log_message(self, format, *args):
        print("TopUpNet:", format % args)

HTTPServer(("0.0.0.0", 8103), Handler).serve_forever()
