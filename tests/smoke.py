"""Checks a running TabDesk the way a phone and Claude Code use it. Run: python tests/smoke.py FOLDER"""
import hashlib, hmac, json, secrets, socket, sys, threading, time, urllib.error, urllib.request
from pathlib import Path

HOME = Path(sys.argv[1]).resolve()
CFG = json.loads((HOME / "config.json").read_text())
B, bad = "http://127.0.0.1:8765", []
web = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def ok(name, good, note=""):
    print("PASS" if good else "FAIL", name, note, flush=True)
    if not good:
        bad.append(name)


def call(method, path, body=b"", head={}, base=B):
    try:
        with web.open(urllib.request.Request(base + path, data=body if method == "POST" else None, method=method, headers=head), timeout=60) as r:
            return r.status, r.read(), r.headers
    except urllib.error.HTTPError as e:
        return e.code, e.read(), e.headers


def sign(key, *parts):
    return hmac.new(bytes.fromhex(key), "\n".join(parts).encode(), hashlib.sha256).hexdigest()


OURS = {"X-TabDesk": "1"}
me = json.dumps({"secret": secrets.token_hex(24), "name": "Test phone"}).encode()
number = json.loads(call("POST", "/dev/ask", me)[1])["code"]
ok("the computer shows the phone's number", number in call("GET", "/pair")[1].decode())
call("POST", "/api/join/yes", head=OURS)
dev = json.loads(call("POST", "/dev/ask", me)[1])
ok("paired after Allow", len(dev.get("key", "")) == 64)


def phone(method, path):
    t, n = str(int(time.time() * 1000)), secrets.token_hex(12)
    s, raw, h = call(method, path, head={"X-Dev": dev["dev"], "X-Time": t, "X-Nonce": n, "X-Sign": sign(dev["key"], method, path, t, n, hashlib.sha256(b"").hexdigest())})
    assert s == 200 and h["X-Sign"] == sign(dev["key"], "res", n, hashlib.sha256(raw).hexdigest()), (path, s)
    return json.loads(raw)


ok("signed answers", phone("GET", "/dev/state?since=")["pc"] == socket.gethostname())
bars = [b[0] for b in phone("GET", "/dev/sys")["bars"]]
ok("system load", {"CPU", "Memory", "Disk"} <= set(bars), str(bars))
got = {}
ask = json.dumps({"tool_name": "Bash", "session_id": "t", "cwd": "/work/demo", "tool_input": {"command": "echo hi"}}).encode()
wait = threading.Thread(target=lambda: got.update(r=call("POST", "/hook/permission", ask, {"X-Hook-Token": CFG["hook_token"], "Content-Type": "application/json"})))
wait.start()
time.sleep(1.5)
card = phone("GET", "/dev/state?since=")["pending"]
ok("a Claude Code request reaches the phone", len(card) == 1 and "echo hi" in str(card))
phone("POST", f"/dev/decide/{card[0]['id']}/allow")
wait.join(10)
ok("Allow reaches Claude Code", json.loads(got["r"][1])["hookSpecificOutput"]["decision"]["behavior"] == "allow")
call("POST", "/api/upload/hello.txt", b"hello phone", OURS)
ok("send a file", call("GET", "/raw/hello.txt")[1] == b"hello phone" and b"hello phone" in call("GET", "/view/hello.txt")[1])
call("POST", "/api/delete/hello.txt", head=OURS)
sys.path.insert(0, str(HOME))
import link
ip, mask = link.listen_ip()
if ip:
    ok("opens on the network", call("GET", "/get", base=f"http://{ip}:8765")[0] == 200)
    ok("files are closed to strangers", b"hello" not in call("GET", "/files", base=f"http://{ip}:8765")[1] and call("GET", "/api/files", base=f"http://{ip}:8765")[0] == 401)
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.settimeout(3)
    s.bind((ip, 0))
    s.sendto(b"TABDESK?", (ip, 8765))
    try:
        ok("the phone can find this computer", json.loads(s.recv(500))["pc"] == socket.gethostname())
    except OSError as e:
        ok("the phone can find this computer", False, str(e))
else:
    print("SKIP network checks: no network address found")
call("POST", "/api/unpair/" + dev["dev"], head=OURS)
print("failed:" if bad else "all good", *bad)
sys.exit(bool(bad))
