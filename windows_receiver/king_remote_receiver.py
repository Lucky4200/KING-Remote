#!/usr/bin/env python3
"""KING Remote Windows ADB bridge. Python 3.10+, Android platform-tools required."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import argparse, json, os, subprocess, secrets, ipaddress, socket, io, shutil, concurrent.futures

KEYS = {"UP":19,"DOWN":20,"LEFT":21,"RIGHT":22,"OK":23,"BACK":4,"HOME":3,"MENU":82,
        "VOLUME_UP":24,"VOLUME_DOWN":25,"MUTE":164,"PLAY_PAUSE":85,"POWER":26,"ENTER":66}

def adb(*args, timeout=12, input_text=None):
    return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout, input=input_text)

class Handler(BaseHTTPRequestHandler):
    server_version = "KINGRemote/0.2"
    def _json(self, status, data):
        raw=json.dumps(data).encode()
        self.send_response(status); self.send_header("Content-Type","application/json")
        self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(raw)))
        self.end_headers(); self.wfile.write(raw)
    def _authorized(self):
        return secrets.compare_digest(self.headers.get("X-KING-Token",""),self.server.token)
    def _body(self):
        size=int(self.headers.get("Content-Length","0"))
        if size > 4096: raise ValueError("Request too large")
        return json.loads(self.rfile.read(size) or b"{}")
    def _devices(self):
        p=adb("devices","-l",timeout=6)
        if p.returncode: raise RuntimeError(p.stderr.strip() or "ADB failed")
        rows=[]
        for line in p.stdout.splitlines()[1:]:
            bits=line.split()
            if len(bits)>=2 and bits[1]=="device":
                rows.append({"serial":bits[0],"details":" ".join(bits[2:])})
        return rows
    def _connect_auto(self, host):
        # Accept either a plain IP or IP:port from the TV Wireless debugging screen.
        host = host.strip()
        explicit_endpoint = host if host.count(":") == 1 and host.rsplit(":", 1)[1].isdigit() else ""
        plain_host = host.rsplit(":", 1)[0] if explicit_endpoint else host
        endpoint = explicit_endpoint
        if not endpoint:
            services=adb("mdns","services",timeout=10)
            for line in services.stdout.splitlines():
                if "_adb-tls-connect._tcp" in line and line.split()[-1].startswith(plain_host+":"):
                    endpoint=line.split()[-1]; break
        # Legacy ADB TCP uses 5555. Modern Wireless debugging uses the
        # separate IP:port shown on the TV; users can enter that exact endpoint.
        if not endpoint:
            endpoint = plain_host + ":5555"
        result=adb("connect",endpoint,timeout=18)
        output=(result.stdout+result.stderr).strip()
        ok=result.returncode==0 and ("connected" in output.lower() or "already connected" in output.lower())
        if not ok and not output:
            output="ADB could not connect. Check TV Wireless debugging, same Wi-Fi, and the port shown on the TV."
        return self._json(200 if ok else 400,{"ok":ok,"endpoint":endpoint,"output":output,"devices":self._devices() if ok else []})


    def _scan_tv(self):
        found = {}
        services = adb("mdns", "services", timeout=12)
        for line in services.stdout.splitlines():
            bits = line.split()
            if len(bits) < 3 or "_adb-tls-" not in line: continue
            service = next((part for part in bits if "_adb-tls-" in part), "")
            if not service: continue
            endpoint = bits[-1]
            if ":" not in endpoint: continue
            host, port = endpoint.rsplit(":", 1)
            kind = "pair" if "_adb-tls-pairing._tcp" in service else "connect"
            key = (host, port, kind)
            found[key] = {"host":host, "port":int(port), "endpoint":endpoint,
                          "kind":kind, "service":service,
                          "label":("Pairing service" if kind=="pair" else "Wireless debugging")}
        # Legacy ADB-over-TCP devices (port 5555). This is a fallback only;
        # modern Android TV usually requires Wireless Debugging pairing first.
        try:
            probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            probe.connect(("192.0.2.1", 9))
            local_ip = probe.getsockname()[0]
            probe.close()
            network = ipaddress.ip_network(local_ip + "/24", strict=False)
            def check(ip):
                sock = socket.socket()
                sock.settimeout(0.22)
                try:
                    if sock.connect_ex((str(ip), 5555)) == 0:
                        return {"host":str(ip), "port":5555, "endpoint":str(ip)+":5555",
                                "kind":"legacy", "service":"ADB TCP 5555",
                                "label":"Legacy ADB device"}
                finally: sock.close()
                return None
            with concurrent.futures.ThreadPoolExecutor(max_workers=64) as pool:
                for item in pool.map(check, list(network.hosts())):
                    if item: found[(item["host"],"5555","legacy")] = item
        except Exception:
            pass
        return list(found.values()), services.stderr.strip() if services.returncode else ""

    def do_GET(self):
        if not self._authorized(): return self._json(401,{"ok":False,"error":"Unauthorized"})
        try:
            if self.path == "/health":
                adb_available = shutil.which("adb") is not None
                devices = self._devices() if adb_available else []
                return self._json(200,{"ok":True,"receiver":"KING Remote","adb_available":adb_available,"devices":devices})
            if self.path == "/devices":
                devices=self._devices()
                return self._json(200,{"ok":True,"adb_available":True,"devices":devices})
            if self.path == "/pc/screenshot":
                import pyautogui
                image = pyautogui.screenshot()
                buffer = io.BytesIO()
                image.save(buffer, format="PNG")
                raw = buffer.getvalue()
                self.send_response(200); self.send_header("Content-Type","image/png")
                self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(raw)))
                self.end_headers(); self.wfile.write(raw); return
            if self.path == "/scan":
                devices, error = self._scan_tv()
                return self._json(200,{"ok":True,"devices":devices,"message":error})
            if self.path == "/discover":
                p=adb("mdns","services",timeout=8)
                services=[]
                for line in p.stdout.splitlines():
                    if "_adb-tls-" in line:
                        bits=line.split()
                        service=next((part for part in bits if "_adb-tls-" in part), "")
                        services.append({"service":service,"instance":bits[0] if bits else "",
                                         "endpoint":bits[-1] if ":" in bits[-1] else ""})
                return self._json(200,{"ok":p.returncode==0,"services":services,"raw":p.stderr.strip() if p.returncode else ""})
            if self.path == "/screenshot":
                p=subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True,timeout=8)
                if p.returncode: return self._json(502,{"error":p.stderr.decode(errors="replace")})
                self.send_response(200); self.send_header("Content-Type","image/png")
                self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(p.stdout)))
                self.end_headers(); self.wfile.write(p.stdout); return
            return self._json(404,{"error":"Not found"})
        except Exception as e: return self._json(500,{"ok":False,"error":str(e)})
    def do_POST(self):
        if not self._authorized(): return self._json(401,{"ok":False,"error":"Unauthorized"})
        try:
            body=self._body()
            if self.path == "/pc/mouse":
                import pyautogui
                dx=max(-500,min(500,int(body.get("dx",0))))
                dy=max(-500,min(500,int(body.get("dy",0))))
                pyautogui.moveRel(dx,dy,duration=0)
                return self._json(200,{"ok":True})
            if self.path == "/pc/click":
                import pyautogui
                button=str(body.get("button","left")).lower()
                if button not in ("left","right","middle"): return self._json(400,{"ok":False,"error":"Invalid mouse button"})
                pyautogui.click(button=button)
                return self._json(200,{"ok":True})
            if self.path == "/pc/scroll":
                import pyautogui
                amount=max(-10,min(10,int(body.get("amount",0))))
                pyautogui.scroll(amount)
                return self._json(200,{"ok":True})
            if self.path == "/pc/type":
                import pyautogui
                value=str(body.get("text",""))
                if len(value)>500: return self._json(400,{"ok":False,"error":"Text limited to 500 characters"})
                pyautogui.write(value, interval=0.01)
                return self._json(200,{"ok":True})
            if self.path == "/pc/hotkey":
                import pyautogui
                keys=body.get("keys",[])
                allowed={"ctrl","alt","shift","win","enter","esc","tab","backspace","delete","space","up","down","left","right","home","end","pageup","pagedown","f1","f2","f3","f4","f5","f6","f7","f8","f9","f10","f11","f12"}
                if not isinstance(keys,list) or not 1<=len(keys)<=4 or any(str(k).lower() not in allowed for k in keys):
                    return self._json(400,{"ok":False,"error":"Unsupported shortcut"})
                pyautogui.hotkey(*[str(k).lower() for k in keys])
                return self._json(200,{"ok":True})
            if self.path == "/pc/action":
                import pyautogui
                action=str(body.get("action","")).lower()
                if action=="volume_up": pyautogui.press("volumeup")
                elif action=="volume_down": pyautogui.press("volumedown")
                elif action=="mute": pyautogui.press("volumemute")
                elif action=="play_pause": pyautogui.press("playpause")
                elif action=="lock": subprocess.run(["rundll32.exe","user32.dll,LockWorkStation"],timeout=5)
                elif action=="sleep": subprocess.run(["rundll32.exe","powrprof.dll,SetSuspendState","0,1,0"],timeout=5)
                elif action=="shutdown": subprocess.run(["shutdown","/s","/t","0"],timeout=5)
                elif action=="restart": subprocess.run(["shutdown","/r","/t","0"],timeout=5)
                else: return self._json(400,{"ok":False,"error":"Unsupported PC action"})
                return self._json(200,{"ok":True,"action":action})
            if self.path == "/connect_service":
                host=str(body.get("host","")).strip()
                port=int(body.get("port",0))
                if not host or not (1<=port<=65535): return self._json(400,{"ok":False,"error":"Invalid discovered TV endpoint."})
                p=adb("connect",f"{host}:{port}",timeout=15)
                output=(p.stdout+p.stderr).strip()
                ok=p.returncode==0 and ("connected" in output.lower() or "already connected" in output.lower())
                return self._json(200 if ok else 400,{"ok":ok,"output":output,"devices":self._devices() if ok else []})
            if self.path == "/pair_service":
                host=str(body.get("host","")).strip()
                port=int(body.get("port",0))
                code=str(body.get("code","")).strip()
                if not host or not (1<=port<=65535) or not code.isdigit():
                    return self._json(400,{"ok":False,"error":"Select a pairing service and enter the code shown on the TV."})
                paired=adb("pair",f"{host}:{port}",code,timeout=35)
                output=(paired.stdout+paired.stderr).strip()
                if paired.returncode!=0 or "successfully paired" not in output.lower():
                    return self._json(400,{"ok":False,"error":output or "Pairing failed"})
                devices, _ = self._scan_tv()
                connect_services=[d for d in devices if d["kind"]=="connect" and d["host"]==host]
                if not connect_services:
                    return self._json(200,{"ok":True,"paired":True,"message":"Paired. Scan again and tap the TV connect service."})
                endpoint=connect_services[0]
                p=adb("connect",endpoint["endpoint"],timeout=15)
                result=(p.stdout+p.stderr).strip()
                ok=p.returncode==0 and ("connected" in result.lower() or "already connected" in result.lower())
                return self._json(200 if ok else 400,{"ok":ok,"paired":True,"output":result,"devices":self._devices() if ok else []})
            if self.path == "/pair_auto":
                host=str(body.get("host","")).strip()
                code=str(body.get("code","")).strip()
                if not host or not code.isdigit() or len(code)>12:
                    return self._json(400,{"ok":False,"error":"TV IP aur TV par dikhaya gaya numeric pairing code enter karein."})
                services=adb("mdns","services",timeout=10)
                pairing_endpoint=""
                for line in services.stdout.splitlines():
                    if "_adb-tls-pairing._tcp" in line:
                        endpoint=line.split()[-1]
                        if endpoint.startswith(host+":"):
                            pairing_endpoint=endpoint; break
                if not pairing_endpoint:
                    return self._json(400,{"ok":False,"error":"TV ka pairing service nahi mila. TV par Wireless debugging ON karein aur same Wi-Fi use karein."})
                paired=adb("pair",pairing_endpoint,code,timeout=35)
                if paired.returncode!=0 or "successfully paired" not in (paired.stdout+paired.stderr).lower():
                    return self._json(400,{"ok":False,"error":(paired.stdout+paired.stderr).strip() or "Pairing failed"})
                return self._connect_auto(host)
            if self.path == "/connect_auto":
                host=str(body.get("host","")).strip()
                if not host: return self._json(400,{"ok":False,"error":"TV IP address required."})
                return self._connect_auto(host)
            if self.path == "/connect":
                host=str(body.get("host","")).strip(); port=int(body.get("port",5555))
                if not host or not (1<=port<=65535): return self._json(400,{"ok":False,"error":"Invalid TV IP or port."})
                p=adb("connect",f"{host}:{port}",timeout=15)
                ok=p.returncode==0 and "connected" in (p.stdout+p.stderr).lower()
                return self._json(200 if ok else 400,{"ok":ok,"output":(p.stdout+p.stderr).strip(),"devices":self._devices()})
            if self.path == "/key":
                key=str(body.get("key","")).upper()
                if key not in KEYS: return self._json(400,{"ok":False,"error":"Unsupported key"})
                p=adb("shell","input","keyevent",str(KEYS[key]),timeout=6)
                return self._json(200 if p.returncode==0 else 502,{"ok":p.returncode==0,"error":p.stderr.strip()})
            if self.path == "/text":
                value=str(body.get("text",""))
                if len(value)>300: return self._json(400,{"ok":False,"error":"Text limited to 300 characters."})
                escaped=value.replace("%","%25").replace(" ","%s").replace("&","%26").replace("<","%s")
                p=adb("shell","input","text",escaped,timeout=8)
                return self._json(200 if p.returncode==0 else 502,{"ok":p.returncode==0,"error":p.stderr.strip()})
            return self._json(404,{"error":"Not found"})
        except Exception as e: return self._json(400,{"ok":False,"error":str(e)})
    def log_message(self,fmt,*args): print("[%s] %s"%(self.log_date_time_string(),fmt%args))

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--host",default="0.0.0.0"); ap.add_argument("--port",type=int,default=8765)
    ap.add_argument("--token",default=os.environ.get("KING_REMOTE_TOKEN")); a=ap.parse_args()
    token=a.token or secrets.token_urlsafe(24)
    if shutil.which("adb"):
        try:
            start = subprocess.run(["adb", "start-server"], capture_output=True, text=True, timeout=20)
            if start.returncode:
                print("WARNING: ADB server could not start: " + (start.stderr.strip() or start.stdout.strip()))
        except Exception as exc:
            print("WARNING: ADB unavailable: " + str(exc))
    else:
        print("WARNING: ADB not found. PC remote works; Android TV scan/connect needs ADB.")
    server=ThreadingHTTPServer((a.host,a.port),Handler); server.token=token
    print("\nKING Remote ADB bridge ready. Phone URL: http://<PC-LAN-IP>:%d"%a.port)
    print("Access token: "+token)
    print("On Android TV: enable Developer options > Wireless debugging.")
    print("Use /discover to list ADB mDNS pairing/connect services; pair using the TV's displayed code.")
    print("Keep the PC and TV on the same private LAN. Never expose port 8765 to the internet.\n")
    try: server.serve_forever()
    except KeyboardInterrupt: print("\nStopping receiver.")
    finally: server.server_close()

if __name__=="__main__": main()
