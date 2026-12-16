from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from ipaddress import ip_address, ip_network
from pathlib import Path
import hashlib

ROOT = Path(__file__).resolve().parent
APK = ROOT / "app-v3.apk"
ROUTE = (ROOT / "transfer-route.txt").read_text(encoding="utf-8").strip()
EXPECTED_SHA256 = "REVIEW_PLACEHOLDER"
HOST, PORT = "192.0.2.210", 8766
LAN = ip_network("192.0.2.0/24")

if hashlib.sha256(APK.read_bytes()).hexdigest() != EXPECTED_SHA256:
    raise SystemExit("Release APK checksum mismatch")


class Handler(BaseHTTPRequestHandler):
    def respond(self, body):
        if self.path != ROUTE or ip_address(self.client_address[0]) not in LAN:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Disposition", 'attachment; filename="LivingSchoolOS-v3.apk"')
        self.send_header("Content-Length", str(APK.stat().st_size))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        if body:
            with APK.open("rb") as stream:
                while chunk := stream.read(65536):
                    self.wfile.write(chunk)

    def do_GET(self):
        self.respond(True)

    def do_HEAD(self):
        self.respond(False)

    def log_message(self, format, *args):
        pass


ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
