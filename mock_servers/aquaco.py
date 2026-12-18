#!/usr/bin/env python3
import re
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer

payments = {}

def tag(xml, name):
    match = re.search(r"<" + re.escape(name) + r">(.*?)</" + re.escape(name) + r">", xml, re.DOTALL)
    return match.group(1).strip() if match else ""

class Handler(BaseHTTPRequestHandler):
    def read_text(self):
        length = int(self.headers.get("Content-Length", "0"))
        return self.rfile.read(length).decode("utf-8")

    def send_xml(self, body):
        data = body.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/xml")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/health":
            data = b'{"status":"UP","biller":"AQUACO"}'
            self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data)
        else:
            self.send_xml('<soap:Envelope><soap:Body><Error><Status>UNKNOWN</Status><ErrorMessage>Not found</ErrorMessage></Error></soap:Body></soap:Envelope>')

    def do_POST(self):
        if self.path != "/aquaco/soap":
            self.send_xml('<soap:Envelope><soap:Body><Error><Status>ERROR</Status><ErrorMessage>Not found</ErrorMessage></Error></soap:Body></soap:Envelope>')
            return
        xml = self.read_text()
        if "<InquiryRequest>" in xml:
            account = tag(xml, "AccountNumber")
            if account.upper() == "NOTFOUND":
                self.send_xml('<soap:Envelope><soap:Body><InquiryResponse><Status>ERROR</Status><ErrorMessage>Account not found</ErrorMessage></InquiryResponse></soap:Body></soap:Envelope>')
            else:
                self.send_xml(f'<soap:Envelope><soap:Body><InquiryResponse><Status>OK</Status><BillNumber>W-{account[-6:]}</BillNumber><Amount>89.75</Amount></InquiryResponse></soap:Body></soap:Envelope>')
        elif "<PaymentRequest>" in xml:
            reference = tag(xml, "Reference")
            account = tag(xml, "AccountNumber")
            if account.upper().startswith("FAIL"):
                response = f'<soap:Envelope><soap:Body><PaymentResponse><Status>FAILED</Status><BillerRef>WAF-{uuid.uuid4().hex[:8]}</BillerRef><ErrorMessage>Mock AquaCo refusal for FAIL account</ErrorMessage></PaymentResponse></soap:Body></soap:Envelope>'
            else:
                response = f'<soap:Envelope><soap:Body><PaymentResponse><Status>PAID</Status><BillerRef>WAC-{uuid.uuid4().hex[:8]}</BillerRef></PaymentResponse></soap:Body></soap:Envelope>'
            payments[reference] = response
            self.send_xml(response)
        elif "<StatusQueryRequest>" in xml:
            reference = tag(xml, "Reference")
            self.send_xml(payments.get(reference, '<soap:Envelope><soap:Body><StatusResponse><Status>UNKNOWN</Status></StatusResponse></soap:Body></soap:Envelope>'))
        else:
            self.send_xml('<soap:Envelope><soap:Body><Error><Status>ERROR</Status><ErrorMessage>Unknown SOAP request</ErrorMessage></Error></soap:Body></soap:Envelope>')

    def log_message(self, format, *args):
        print("AquaCo:", format % args)

HTTPServer(("0.0.0.0", 8102), Handler).serve_forever()
