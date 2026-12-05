#!/usr/bin/env python3
"""KING Remote Windows ADB receiver. Python 3.10+, Android platform-tools required."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import argparse, json, os, subprocess, secrets

KEYS = {"UP":19,"DOWN":20,"LEFT":21,"RIGHT":22,"OK":23,"BACK":4,"HOME":3,"MENU":82,"VOLUME_UP":24,"VOLUME_DOWN":25,"MUTE":164,"PLAY_PAUSE":85,"POWER":26,"ENTER":66}

class Handler(BaseHTTPRequestHandler):
    server_version = "KINGRemote/0.1"
    def _json(self, status, data):
        raw=json.dumps(data).encode(); self.send_response(status); self.send_header("Content-Type","application/json"); self.send_header("Content-Length",str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def _authorized(self): return secrets.compare_digest(self.headers.get("X-KING-Token",""),self.server.token)
    def do_GET(self):
        if not self._authorized(): return self._json(401,{"ok":False,"error":"Unauthorized"})
        if self.path == "/health":
            try:
                p=subprocess.run(["adb","devices"],capture_output=True,text=True,timeout=5)
                devices=[line.split()[0] for line in p.stdout.splitlines()[1:] if line.strip().endswith("device")]
                return self._json(200,{"ok":p.returncode==0,"devices":devices,"adb_available":p.returncode==0})
            except Exception as e: return self._json(500,{"ok":False,"error":str(e)})
        if self.path == "/screenshot":
            try:
                p=subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True,timeout=8)
                if p.returncode: return self._json(502,{"error":p.stderr.decode(errors="replace")})
                self.send_response(200); self.send_header("Content-Type","image/png"); self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(p.stdout))); self.end_headers(); self.wfile.write(p.stdout)
            except Exception as e: self._json(500,{"error":str(e)})
            return
        self._json(404,{"error":"Not found"})
    def do_POST(self):
        if not self._authorized(): return self._json(401,{"ok":False,"error":"Unauthorized"})
        if self.path != "/key": return self._json(404,{"error":"Not found"})
        try:
            body=json.loads(self.rfile.read(int(self.headers.get("Content-Length","0"))))
            key=str(body.get("key","")).upper()
            if key not in KEYS: return self._json(400,{"ok":False,"error":"Unsupported key"})
            p=subprocess.run(["adb","shell","input","keyevent",str(KEYS[key])],capture_output=True,text=True,timeout=5)
            return self._json(200 if p.returncode==0 else 502,{"ok":p.returncode==0,"error":p.stderr})
        except Exception as e: return self._json(400,{"ok":False,"error":str(e)})
    def log_message(self,fmt,*args): print("[%s] %s"%(self.log_date_time_string(),fmt%args))

def main():
    ap=argparse.ArgumentParser(); ap.add_argument("--host",default="0.0.0.0"); ap.add_argument("--port",type=int,default=8765); ap.add_argument("--token",default=os.environ.get("KING_REMOTE_TOKEN")); a=ap.parse_args()
    token=a.token or secrets.token_urlsafe(24); server=ThreadingHTTPServer((a.host,a.port),Handler); server.token=token
    print("\nKING Remote receiver running. Phone URL: http://<PC-LAN-IP>:%d"%a.port); print("Access token: "+token); print("Keep token private. Allow Python through Windows Firewall on Private networks only."); print("TV must be authorized: run adb devices and accept the TV prompt.\n")
    try: server.serve_forever()
    except KeyboardInterrupt: print("\nStopping receiver.")
    finally: server.server_close()

if __name__=="__main__": main()
