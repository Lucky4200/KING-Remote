#!/usr/bin/env python3
"""KING Remote Windows ADB bridge. Python 3.10+, Android platform-tools required."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import argparse, json, os, subprocess, secrets, ipaddress, socket, io, shutil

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
        # Pairing can cause the connect service to appear a moment later.
        endpoint=""
        last_error=""
        for attempt in range(8):
            services=adb("mdns","services",timeout=10)
            last_error=(services.stderr or "").strip()
            for line in services.stdout.splitlines():
                bits=line.split()
                if len(bits)>=2 and "_adb-tls-connect._tcp" in bits[0]:
                    candidate=bits[-1]
                    if candidate.startswith(host+":"):
                        endpoint=candidate
                        break
            if endpoint:
                break
            if attempt < 7:
                import time
                time.sleep(1)
        # Older Android TV network debugging / scrcpy setups expose ADB on TCP 5555,
        # not the newer Wireless Debugging mDNS TLS service.
        if not endpoint:
            direct=adb("connect",host+":5555",timeout=12)
            direct_output=(direct.stdout+direct.stderr).strip()
            devices=self._devices() if direct.returncode==0 else []
            direct_ok=any(d["serial"].startswith(host+":5555") for d in devices)
            if direct_ok:
                return self._json(200,{"ok":True,"output":direct_output,"devices":devices,"mode":"legacy-tcpip"})
            return self._json(400,{"ok":False,"error":"TV ka Wireless Debugging service nahi mila aur legacy ADB port 5555 bhi connect nahi hua. TV par Network/Wireless debugging ON karein. "+direct_output+" "+last_error})
        result=adb("connect",endpoint,timeout=15)
        output=(result.stdout+result.stderr).strip()
        ok=result.returncode==0 and ("connected" in output.lower() or "already connected" in output.lower())
        devices=self._devices() if ok else []
        ok=ok and any(d["serial"].startswith(host+":") for d in devices)
        return self._json(200 if ok else 400,{"ok":ok,"output":output,"devices":devices})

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
                image.save(buffer, format="JPEG", quality=68, optimize=True)
                raw = buffer.getvalue()
                self.send_response(200); self.send_header("Content-Type","image/jpeg")
                self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(raw)))
                self.end_headers(); self.wfile.write(raw); return
            if self.path == "/discover":
                p=adb("mdns","services",timeout=8)
                services=[]
                for line in p.stdout.splitlines():
                    if "_adb-tls-" in line:
                        bits=line.split()
                        services.append({"service":bits[0],"instance":bits[1] if len(bits)>1 else "",
                                         "endpoint":bits[-1] if ":" in bits[-1] else ""})
                # Also find older Android TV ADB-over-Wi-Fi devices used by classic
                # scrcpy workflows (host:5555). Scan the PC's local /24 in parallel.
                local_ip=""
                probe=socket.socket(socket.AF_INET,socket.SOCK_DGRAM)
                try:
                    probe.connect(("192.0.2.1",80))
                    local_ip=probe.getsockname()[0]
                except OSError:
                    pass
                finally:
                    probe.close()
                if local_ip and not local_ip.startswith("127."):
                    network=ipaddress.ip_network(local_ip+"/24",strict=False)
                    from concurrent.futures import ThreadPoolExecutor
                    def check_adb_port(addr):
                        host=str(addr)
                        try:
                            with socket.create_connection((host,5555),timeout=0.35):
                                return host
                        except OSError:
                            return None
                    with ThreadPoolExecutor(max_workers=96) as pool:
                        for host in pool.map(check_adb_port,network.hosts()):
                            if host:
                                services.append({"service":"ADB TCP/IP :5555","instance":"Android TV / network ADB",
                                                 "endpoint":host+":5555"})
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
            if self.path == "/pc/mouse_abs":
                import pyautogui
                width, height = pyautogui.size()
                x = max(0, min(width - 1, int(float(body.get("x", 0)) * width)))
                y = max(0, min(height - 1, int(float(body.get("y", 0)) * height)))
                pyautogui.moveTo(x, y, duration=0)
                return self._json(200, {"ok": True, "x": x, "y": y})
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
            if self.path == "/pair_auto":
                host=str(body.get("host","")).strip()
                code=str(body.get("code","")).strip()
                try: ipaddress.ip_address(host)
                except ValueError: return self._json(400,{"ok":False,"error":"Valid TV IP address required."})
                if not code.isdigit() or len(code)>12:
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
                try: ipaddress.ip_address(host)
                except ValueError: return self._json(400,{"ok":False,"error":"Valid TV IP address required."})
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
    token=a.token or f"{secrets.randbelow(1000000):06d}"
    server=ThreadingHTTPServer((a.host,a.port),Handler); server.token=token
    local_ip="unknown"
    probe=socket.socket(socket.AF_INET,socket.SOCK_DGRAM)
    try:
        probe.connect(("192.0.2.1",80)); local_ip=probe.getsockname()[0]
    except OSError:
        pass
    finally:
        probe.close()
    print("\nKING Remote receiver ready. PC address: http://%s:%d"%(local_ip,a.port))
    print("6-digit connection PIN: "+token)
    print("On Android TV: enable Developer options > Wireless debugging.")
    print("Use /discover to list ADB mDNS pairing/connect services; pair using the TV's displayed code.")
    print("Keep the PC and TV on the same private LAN. Never expose port 8765 to the internet.\n")
    try: server.serve_forever()
    except KeyboardInterrupt: print("\nStopping receiver.")
    finally: server.server_close()

if __name__=="__main__": main()
