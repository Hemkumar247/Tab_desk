"""TabDesk link: tablet pairing, signed device API, network discovery and OpenCode permission requests.

The OpenCode calls follow what PhoneBox (MIT, github.com/ersinkoc/phonebox) documents in its source.
"""
import asyncio, base64, ctypes, hashlib, hmac, ipaddress, json, os, re, secrets, shutil, socket, subprocess, sys, threading, time
import urllib.error, urllib.parse, urllib.request, webbrowser
from pathlib import Path

import psutil
from fastapi import HTTPException, Request
from fastapi.responses import RedirectResponse, Response

import extras

PORT = 8765
APP = 11  # versionCode of TabDesk.apk in this folder
HOLD = 50  # seconds a tablet's request stays open while nothing changes
seen = {"dev": 0.0, "page": 0.0}
events, otps, nonces, clients = [], {}, {}, {"n": 0}
join, wake = {}, {"n": secrets.randbelow(10**6)}  # a tablet that asks to connect; a counter that turns screens on
PC = socket.gethostname()


def invite():
    """A QR code's code: opens the files page, and nothing else, for ten minutes."""
    for k in [k for k, v in otps.items() if v[1] < time.time()]:
        otps.pop(k, None)
    code = secrets.token_urlsafe(16)
    otps[code] = ("guest", time.time() + 600)
    return code


def listen_ip():
    """(address, netmask) of the Wi-Fi adapter; a computer without Wi-Fi uses its main network instead."""
    stats, has_wifi = psutil.net_if_stats(), False
    for name, addrs in psutil.net_if_addrs().items():
        if re.search(r"wi-?fi|wlan|wlp|wireless|airport", name, re.I):
            has_wifi = True
            for a in addrs:
                if a.family == socket.AF_INET and stats[name].isup and not a.address.startswith("169.254."):
                    return a.address, a.netmask or "255.255.255.0"
    if has_wifi and os.name == "nt":
        return None, None
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("192.0.2.1", 9))  # sends nothing; only asks which address would be used
        ip = s.getsockname()[0]
    except OSError:
        return None, None
    finally:
        s.close()
    for addrs in psutil.net_if_addrs().values():
        for a in addrs:
            if a.address == ip and ip != "127.0.0.1":
                return ip, a.netmask or "255.255.255.0"
    return None, None


def listening():
    return clients["n"] > 0 or time.time() - seen["dev"] < 15 or time.time() - seen["page"] < 10


def wake_up():
    wake["n"] += 1


def shown_events(items, on):
    """Agents card rows the tablet is allowed to see. Permission requests are separate."""
    out = []
    for e in items:
        grok = e.get("id") == "grok-live"
        if grok and not on.get("grok", True):
            continue
        if not grok and not on.get("finished", True):
            continue
        out.append(e)
    return out


def add_event(app_name, cwd, text):
    events.append({"id": secrets.token_hex(6), "app": app_name, "project": re.split(r"[\\/]", cwd.rstrip("\\/"))[-1] or cwd,
                   "text": " ".join(text.split())[:300], "at": int(time.time())})
    del events[:-20]


# ---------- OpenCode ----------
def oc_call(info, path, body=None):
    req = urllib.request.Request(info["url"] + path, method="POST" if body is not None else "GET",
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"Authorization": "Basic " + base64.b64encode(f"opencode:{info['password']}".encode()).decode(),
                                          "Content-Type": "application/json"})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with opener.open(req, timeout=4) as r:
        raw = r.read()
    return json.loads(raw) if raw else {}


def oc_info():
    base = os.environ.get("XDG_STATE_HOME") or str(Path.home() / ".local" / "state")
    try:
        d = json.loads((Path(base) / "opencode" / "service.json").read_text(encoding="utf-8"))
        url = d["url"].rstrip("/")
        u = urllib.parse.urlsplit(url)
        if u.scheme != "http" or u.hostname not in ("127.0.0.1", "localhost", "::1") or not d["password"]:
            return None  # the password only ever goes to OpenCode on this computer
        return {"url": url, "password": d["password"]}
    except (OSError, ValueError, KeyError, AttributeError):
        return None


def oc_loop(pending):
    dirs, next_dirs, done = [None], 0.0, {}

    def clear():
        for k in [k for k, q in pending.items() if q.get("oc")]:
            pending.pop(k, None)

    while True:
        time.sleep(1.5)
        try:
            info = oc_info() if listening() else None
            if not info:
                clear()
                continue
            if time.time() > next_dirs:
                next_dirs = time.time() + 30
                found = []
                for s in oc_call(info, "/api/session").get("data", []):
                    d = (s.get("location") or {}).get("directory")
                    if d and d not in found:
                        found.append(d)
                dirs = [None] + found[:12]
            live = {}
            for d in dirs:
                q = "?location%5Bdirectory%5D=" + urllib.parse.quote(d, safe="") if d else ""
                for r in oc_call(info, "/api/permission/request" + q).get("data", []):
                    live[r["id"]] = (r, d or "")
            for rid, (r, d) in live.items():
                if rid not in done and not any(q.get("oc") == rid for q in list(pending.values())):
                    qid = secrets.token_hex(8)
                    detail = "\n".join(filter(None, [r.get("message") or "", *map(str, r.get("resources") or [])]))
                    pending[qid] = {"id": qid, "app": "OpenCode", "tool": r.get("action") or "permission", "cwd": d,
                                    "detail": detail or "(no details given)", "answer": None, "oc": rid, "session": r["sessionID"]}
            for qid, q in list(pending.items()):
                if not q.get("oc"):
                    continue
                if q["oc"] not in live:
                    pending.pop(qid, None)
                elif q["answer"]:
                    try:
                        oc_call(info, f"/api/session/{urllib.parse.quote(q['session'], safe='')}/permission/{urllib.parse.quote(q['oc'], safe='')}/reply",
                                {"decision": "once" if q["answer"] == "allow" else "reject"})
                        done[q["oc"]] = 1
                        pending.pop(qid, None)
                    except urllib.error.HTTPError as e:
                        if e.code in (404, 409):  # answered on the computer first
                            pending.pop(qid, None)
                        else:
                            q["answer"] = None
        except (OSError, ValueError, KeyError, AttributeError, TypeError):
            clear()  # OpenCode is not running or restarting
            time.sleep(4)


def grok_loop():
    """The tablet's Agents card only lists permission requests and events. A live Grok
    session is published as one event so that card shows it."""
    home = Path.home() / ".grok" / "sessions"
    eid = "grok-live"
    while True:
        time.sleep(2)
        try:
            best = None
            if home.is_dir():
                for summary in home.glob("*/*/summary.json"):
                    try:
                        mtime = summary.stat().st_mtime
                    except OSError:
                        continue
                    if best is None or mtime > best[0]:
                        best = (mtime, summary)
            fresh = best is not None and time.time() - best[0] < 30 * 60
            if not fresh:
                if any(e.get("id") == eid for e in events):
                    events[:] = [e for e in events if e.get("id") != eid]
                continue
            d = json.loads(best[1].read_text(encoding="utf-8"))
            title = str(d.get("generated_title") or d.get("session_summary") or "Grok session")[:80]
            last = str(d.get("last_turn_summary") or "").strip()[:180]
            text = (title + (". " + last if last else ""))[:300]
            current = next((e for e in events if e.get("id") == eid), None)
            now = int(time.time())
            # Refresh the timestamp so this session stays one of the two rows the Agents card shows.
            if current and current.get("text") == text and current.get("project") == "Grok" and now - int(current.get("at") or 0) < 20:
                continue
            if current:
                events.remove(current)
            events.append({"id": eid, "app": "Alert", "project": "Grok", "text": text, "at": now})
            del events[:-20]
        except (OSError, ValueError, TypeError):
            time.sleep(4)


# ---------- this computer: load and remote buttons ----------
_net, _slow, _sys_lock = {"at": 0.0, "rx": 0, "tx": 0}, {"at": 0.0, "top": [], "gpu": None}, threading.Lock()
NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def sysinfo():
    with _sys_lock:
        now, io = time.time(), psutil.net_io_counters()
        dt = max(now - _net["at"], 0.5)
        fresh = _net["at"] == 0 or dt > 120
        down, up = (0, 0) if fresh else ((io.bytes_recv - _net["rx"]) / dt, (io.bytes_sent - _net["tx"]) / dt)
        _net.update(at=now, rx=io.bytes_recv, tx=io.bytes_sent)
        if now - _slow["at"] > 10:
            use = {}
            for p in psutil.process_iter(["name", "memory_info"]):
                if p.info["memory_info"] and p.info["name"]:
                    n = re.sub(r"\\.exe$", "", p.info["name"], flags=re.I)
                    use[n] = use.get(n, 0) + p.info["memory_info"].rss
            top = sorted(((v, k) for k, v in use.items() if k not in ("System Idle Process", "MemCompression", "Memory Compression")), reverse=True)[:3]
            _slow.update(at=now, top=[f"{k} {v / 2**30:.1f} GB" for v, k in top], gpu=None)
            if shutil.which("nvidia-smi"):
                try:
                    out = subprocess.run(["nvidia-smi", "--query-gpu=utilization.gpu", "--format=csv,noheader,nounits"], capture_output=True, text=True, timeout=3, creationflags=NO_WINDOW).stdout
                    _slow["gpu"] = int(out.split()[0])
                except (OSError, ValueError, IndexError, subprocess.TimeoutExpired):
                    pass
        bat = psutil.sensors_battery() if hasattr(psutil, "sensors_battery") else None
        bars = [["CPU", round(psutil.cpu_percent(0.2))], ["Memory", round(psutil.virtual_memory().percent)], ["Disk", round(psutil.disk_usage(str(Path.home())).percent)]]
        if _slow["gpu"] is not None:
            bars.append(["Graphics", _slow["gpu"]])
        if bat:
            bars.append(["Battery", round(bat.percent)])
        return {"bars": bars, "net": f"Down {down / 1024:.0f} KB/s, up {up / 1024:.0f} KB/s", "top": ", ".join(_slow["top"])}


KEYS = {"play": (0xB3, "play-pause", "playpause"), "next": (0xB0, "next", "next track"), "prev": (0xB1, "previous", "previous track"),
        "up": (0xAF, "5%+", None), "down": (0xAE, "5%-", None), "lock": (0, "", None)}


def press(name):
    """Runs one of a fixed list of buttons; nothing from the tablet reaches a command line."""
    vk, linux, mac = KEYS[name]
    try:
        if os.name == "nt":
            if name == "lock":
                return bool(ctypes.windll.user32.LockWorkStation())
            for flags in (1, 3):
                ctypes.windll.user32.keybd_event(vk, 0, flags, 0)
            return True
        if sys.platform == "darwin":
            step = {"up": "+ 6", "down": "- 6"}.get(name)
            cmd = ["pmset", "displaysleepnow"] if name == "lock" else ["osascript", "-e", f"set volume output volume ((output volume of (get volume settings)) {step})" if step else f'tell application "Music" to {mac}']
        else:
            cmd = ["loginctl", "lock-session"] if name == "lock" else ["wpctl", "set-volume", "@DEFAULT_AUDIO_SINK@", linux] if name in ("up", "down") else ["playerctl", linux]
        return subprocess.run(cmd, capture_output=True, timeout=5).returncode == 0
    except (OSError, subprocess.TimeoutExpired):
        return False


# ---------- discovery ----------
def discovery_loop(cfg):
    while True:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.bind(("", PORT))
            while True:
                try:
                    data, who = s.recvfrom(64)
                except ConnectionResetError:
                    continue
                ip, mask = listen_ip()
                if data == b"TABDESK?" and ip and ipaddress.ip_address(who[0]) in ipaddress.ip_network(f"{ip}/{mask}", strict=False):
                    s.sendto(json.dumps({"tabdesk": 1, "pc": PC, "uid": cfg["uid"], "port": PORT}).encode(), who)
        except OSError:
            time.sleep(10)
        finally:
            s.close()


# ---------- device API ----------
def attach(app, srv):
    cfg, pending = srv.CFG, srv.pending
    changed = False
    for k, v in (("uid", secrets.token_hex(8)), ("devices", {})):
        if k not in cfg:
            cfg[k], changed = v, True
    if changed:
        srv.save_config()
    cfg.setdefault("extras", {})
    extras.start(cfg, listening)

    def tell(title, text):
        add_event("Alert", title, text)
        wake_up()

    def new_device(name):
        did, key = secrets.token_hex(8), secrets.token_hex(32)
        cfg["devices"][did] = {"key": key, "name": name, "paired": time.strftime("%Y-%m-%d %H:%M")}
        srv.save_config()
        return {"dev": did, "key": key, "pc": PC, "uid": cfg["uid"], "time": int(time.time() * 1000)}

    def sign(key, *parts):
        return hmac.new(bytes.fromhex(key), "\n".join(parts).encode(), hashlib.sha256).hexdigest()

    async def check(req: Request):
        dev = cfg["devices"].get(req.headers.get("x-dev", ""))
        body = await req.body()
        if not dev or len(body) > 10_000:
            raise HTTPException(401)
        t, n = req.headers.get("x-time", ""), req.headers.get("x-nonce", "")
        path = req.url.path + ("?" + req.url.query if req.url.query else "")
        good = sign(dev["key"], req.method, path, t, n, hashlib.sha256(body).hexdigest())
        if not hmac.compare_digest(good.encode(), req.headers.get("x-sign", "").encode()) or not t.isdigit() or len(n) < 16:
            raise HTTPException(401)
        now = time.time()
        for k in [k for k, at in nonces.items() if now - at > 300]:
            nonces.pop(k, None)
        if abs(now * 1000 - int(t)) > 120_000 or n in nonces:
            raise HTTPException(409, str(int(now * 1000)))
        nonces[n] = now
        seen["dev"] = now
        return dev, n, body

    def answer(dev, nonce, obj):
        raw = json.dumps(obj, ensure_ascii=False).encode()
        return Response(raw, media_type="application/json",
                        headers={"X-Sign": sign(dev["key"], "res", nonce, hashlib.sha256(raw).hexdigest()), "Cache-Control": "no-store"})

    @app.post("/dev/pair")
    async def pair(req: Request):
        if time.time() < srv.fails["until"]:
            raise HTTPException(429)
        try:
            d = json.loads((await req.body())[:2000])
            pin, name = str(d["pin"]), str(d.get("name", "Tablet"))[:40]
        except (ValueError, KeyError, TypeError):
            raise HTTPException(400)
        if not srv.pin_ok(pin):
            raise HTTPException(403)
        return new_device(name)

    @app.post("/dev/ask")
    async def ask(req: Request):
        """Pairing without a PIN: this computer shows the device's name and a number, and its user clicks Allow."""
        try:
            d = json.loads((await req.body())[:2000])
            mine, name = str(d["secret"]), re.sub(r"[^\w .()-]", "", str(d.get("name", "Tablet")))[:40] or "Tablet"
        except (ValueError, KeyError, TypeError):
            raise HTTPException(400)
        if len(mine) < 32:
            raise HTTPException(400)
        now = time.time()
        if join and join["until"] > now and join["secret"] != mine:
            raise HTTPException(429)  # one at a time
        if not join or join["until"] < now:
            opened = join.get("opened", 0)
            join.clear()
            join.update(secret=mine, name=name, code=f"{secrets.randbelow(90) + 10}", until=now + 120, ok=None, opened=opened)
            if now - opened > 20:
                join["opened"] = now
                threading.Thread(target=webbrowser.open, args=(f"http://127.0.0.1:{PORT}/pair",), daemon=True).start()
        if join["ok"] is None:
            return {"wait": 1, "code": join["code"], "pc": PC}
        ok = join["ok"]
        join.update(until=0)
        if not ok:
            raise HTTPException(403)
        return new_device(name)

    def state():
        cards = []
        for q in list(pending.values()):
            if not q["answer"]:
                cards.append({k: q[k] for k in ("id", "app", "tool", "cwd", "detail", "ask") if k in q})
        on = extras.shown(cfg)
        return {"app": APP, "wake": wake["n"], "now": extras.live["now"] if on["now"] else None, "usage": extras.usage_line(), "weather": extras.live["weather"] if on["weather"] else None,
                "agenda": [e for e in extras.live["agenda"] if e[1] or e[0] > time.time() - 900] if on["calendar"] else [], "shortcuts": extras.shortcuts(cfg) if on["shortcuts"] else [], "running": sorted(extras.running), "pc": PC, "files": [f["name"] for f in srv.list_files()][:6] if on["files"] else [], "events": shown_events(events[-8:], on),
                "pending": cards}

    @app.get("/dev/state")
    async def dev_state(req: Request, since: str = ""):
        dev, nonce, _ = await check(req)
        clients["n"] += 1
        try:
            end = time.time() + HOLD
            while True:
                st = state()
                tag = hashlib.sha256(json.dumps(st).encode()).hexdigest()[:16]
                if tag != since or time.time() > end:
                    return answer(dev, nonce, {**st, "tag": tag})
                if await req.is_disconnected():
                    return Response(status_code=204)
                await asyncio.sleep(0.5)
        finally:
            clients["n"] -= 1
            seen["dev"] = time.time()

    @app.post("/dev/decide/{qid}/{ans}")
    async def dev_decide(req: Request, qid: str, ans: str):
        dev, nonce, _ = await check(req)
        ok = ans in ("allow", "deny") and qid in pending and not pending[qid]["answer"]
        if ok:
            pending[qid]["answer"] = ans
        return answer(dev, nonce, {"ok": ok})

    @app.post("/dev/answer/{qid}/{picks}")
    async def dev_answer(req: Request, qid: str, picks: str):
        dev, nonce, _ = await check(req)
        return answer(dev, nonce, {"ok": srv.pick(qid, picks)})

    @app.post("/dev/run/{sid}")
    async def dev_run(req: Request, sid: str):
        dev, nonce, _ = await check(req)
        return answer(dev, nonce, {"ok": extras.run_shortcut(cfg, sid, tell)})

    @app.get("/dev/app")
    async def dev_app(req: Request):
        """The app file's fingerprint, signed, so a tablet only installs what its paired computer really holds."""
        dev, nonce, _ = await check(req)
        f = srv.BASE / "TabDesk.apk"
        return answer(dev, nonce, {"version": APP, "sha": hashlib.sha256(f.read_bytes()).hexdigest() if f.is_file() else ""})

    @app.get("/dev/sys")
    async def dev_sys(req: Request):
        dev, nonce, _ = await check(req)
        return answer(dev, nonce, await asyncio.to_thread(sysinfo))

    @app.post("/dev/key/{name}")
    async def dev_key(req: Request, name: str):
        dev, nonce, _ = await check(req)
        return answer(dev, nonce, {"ok": name in KEYS and await asyncio.to_thread(press, name)})

    @app.get("/dev/open")
    async def dev_open(req: Request, to: str = "/files"):
        dev, nonce, _ = await check(req)
        for k in [k for k, v in otps.items() if v[1] < time.time()]:
            otps.pop(k, None)
        code = secrets.token_urlsafe(24)
        otps[code] = (to if to in ("/", "/files") else "/files", time.time() + 60)
        return answer(dev, nonce, {"path": "/go/" + code})

    @app.get("/go/{code}")
    async def go(code: str):
        to, until = otps.get(code, ("/", 0))
        if to != "guest":
            otps.pop(code, None)  # tablet links work once; a QR code may be read twice by a phone's preview
        if until < time.time():
            return RedirectResponse("/login", 303)
        if to == "guest":
            res = RedirectResponse("/files", 303)
            res.set_cookie("tf", srv.FILES_ONLY, max_age=365 * 86400, httponly=True, samesite="lax")
            return res
        res = RedirectResponse(to, 303)
        res.set_cookie("td", srv.SESSION, max_age=365 * 86400, httponly=True, samesite="lax")
        return res

    @app.post("/hook/event")
    async def hook_event(req: Request):
        ev = await req.json()
        if ev.get("hook_event_name") == "Stop":
            for k in [k for k, q in pending.items() if q.get("session") == ev.get("session_id") and not q.get("oc")]:
                pending.pop(k, None)
            add_event("Claude Code", ev.get("cwd") or "", ev.get("last_assistant_message") or "Finished")
        return {}

    @app.post("/hook/usage")
    async def hook_usage(req: Request):
        extras.usage_from(await req.json())
        return {"line": extras.usage_line()}

    @app.post("/hook/notify")
    async def hook_notify(req: Request):
        d = await req.json()
        tell(str(d.get("title") or PC)[:60], str(d.get("text", ""))[:300])
        return {}

    threading.Thread(target=oc_loop, args=(pending,), daemon=True).start()
    threading.Thread(target=grok_loop, daemon=True).start()
    threading.Thread(target=discovery_loop, args=(cfg,), daemon=True).start()
