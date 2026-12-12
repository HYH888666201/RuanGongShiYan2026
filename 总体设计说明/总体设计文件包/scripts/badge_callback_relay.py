"""Temporary callback-only relay. Signature verification remains in the backend."""
import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PATH = '/api/v1/internal/jobs/badge-check'
HEADERS = ('X-Cloud-Service', 'X-Cloud-Timestamp', 'X-Cloud-Nonce', 'X-Cloud-Signature')

class Relay(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(30)

    def log_message(self, *_):
        pass

    def reply(self, status, body):
        self.send_response(status)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Connection', 'close')
        self.end_headers()
        self.close_connection = True
        self.wfile.write(body)

    def do_GET(self):
        self.reply(404, b'{"error":"not found"}')

    def do_POST(self):
        if self.path != PATH:
            return self.do_GET()
        if self.headers.get('Transfer-Encoding') or len(self.headers.get_all('Content-Length', [])) != 1:
            return self.reply(400, b'{"error":"invalid framing"}')
        length = self.headers.get('Content-Length', '')
        if not length.isascii() or not length.isdecimal() or not 0 < int(length) <= 16384:
            return self.reply(400, b'{"error":"invalid length"}')
        if any(len(self.headers.get_all(h, [])) != 1 or not self.headers.get(h) for h in HEADERS):
            return self.reply(401, b'{"error":"signature required"}')
        body = self.rfile.read(int(length))
        if len(body) != int(length):
            return self.reply(400, b'{"error":"incomplete body"}')
        headers = {h: self.headers[h] for h in HEADERS}
        headers['Content-Type'] = 'application/json; charset=utf-8'
        conn = http.client.HTTPConnection('127.0.0.1', 8080, timeout=30)
        try:
            conn.request('POST', PATH, body=body, headers=headers)
            response = conn.getresponse()
            data = response.read(1048577)
            if len(data) > 1048576:
                return self.reply(502, b'{"error":"response too large"}')
            self.reply(response.status, data)
            print('Badge callback HTTP', response.status, flush=True)
        except (OSError, http.client.HTTPException):
            self.reply(502, b'{"error":"backend unavailable"}')
        finally:
            conn.close()

if __name__ == '__main__':
    server = ThreadingHTTPServer(('127.0.0.1', 18081), Relay)
    print('Badge relay ready: 127.0.0.1:18081 -> 127.0.0.1:8080 (callback path only)', flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
