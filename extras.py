"""TabDesk extras: now playing, shortcut buttons, Claude usage, weather and calendar. All optional and set on /settings."""
import asyncio, datetime, json, os, re, secrets, subprocess, sys, threading, time, urllib.parse, urllib.request
from pathlib import Path

NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)
live = {"now": None, "usage": None, "weather": None, "agenda": []}
running = set()
poke = threading.Event()  # settings changed: fetch again now
SKY = {0: "Clear", 1: "Mostly clear", 2: "Partly cloudy", 3: "Cloudy", 45: "Fog", 48: "Fog", 95: "Thunderstorm", 96: "Thunderstorm", 99: "Thunderstorm"}


def sky(code):
    return SKY.get(code) or ("Drizzle" if code < 60 else "Rain" if code < 70 else "Snow" if code < 80 else "Showers" if code < 85 else "Snow")


def fetch(url, limit=5_000_000):
    if not url.startswith("https://"):
        raise ValueError("Only https links are allowed")
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "TabDesk"}), timeout=15) as r:
        raw = r.read(limit + 1)
    if len(raw) > limit:
        raise ValueError("Too large")
    return raw


def find_city(name):
    """[label, latitude, longitude] from Open-Meteo, or None."""
    d = json.loads(fetch("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + urllib.parse.quote(name))).get("results")
    return [d[0]["name"], round(d[0]["latitude"], 2), round(d[0]["longitude"], 2)] if d else None


def get_weather(place):
    d = json.loads(fetch(f"https://api.open-meteo.com/v1/forecast?latitude={place[1]}&longitude={place[2]}&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto"))
    return f"{d['current']['temperature_2m']:.0f}\u00b0 {sky(d['current']['weather_code'])}, {d['daily']['temperature_2m_min'][0]:.0f} to {d['daily']['temperature_2m_max'][0]:.0f}\u00b0"


def get_agenda(url):
    """The next events of the coming two days as [epoch seconds, all day, title]."""
    import icalendar, recurring_ical_events
    cal = icalendar.Calendar.from_ical(fetch(re.sub(r"^webcal://", "https://", url)))
    now = datetime.datetime.now().astimezone()
    out = []
    for e in recurring_ical_events.of(cal).between(now, now + datetime.timedelta(days=2)):
        s = e["DTSTART"].dt
        whole = not isinstance(s, datetime.datetime)
        if whole:
            s = datetime.datetime.combine(s, datetime.time())
        out.append([int((s if s.tzinfo else s.astimezone()).timestamp()), whole, str(e.get("SUMMARY", "Busy"))[:80]])
    return sorted(out)[:4]


async def now_playing():
    from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager as Manager
    s = (await Manager.request_async()).get_current_session()
    if not s:
        return None
    p = await s.try_get_media_properties_async()
    return {"title": p.title[:120], "artist": p.artist[:120], "playing": int(s.get_playback_info().playback_status) == 4} if p.title else None


def now_loop(active):
    while True:
        time.sleep(3)
        if not active():
            continue
        try:
            if os.name == "nt":
                live["now"] = asyncio.run(now_playing())
            elif sys.platform != "darwin":
                r = subprocess.run(["playerctl", "metadata", "--format", "{{status}}\t{{title}}\t{{artist}}"], capture_output=True, text=True, timeout=3)
                v = r.stdout.strip().split("\t")
                live["now"] = {"title": v[1][:120], "artist": v[2][:120], "playing": v[0] == "Playing"} if len(v) == 3 and v[1] else None
        except (OSError, ImportError, subprocess.TimeoutExpired):
            live["now"] = None
            time.sleep(30)


def slow_loop(cfg):
    while True:
        poke.clear()
        x, ok = cfg["extras"], True
        for key, src, get, none in (("weather", x.get("place"), get_weather, None), ("agenda", x.get("ics"), get_agenda, [])):
            try:
                live[key] = get(src) if src else none
            except Exception:  # a bad link or no internet must never stop the site
                ok = False
        poke.wait(900 if ok else 120)


def usage_from(d):
    """Only the percentages and reset times; nothing else from the session is kept."""
    out = {}
    for k in ("five_hour", "seven_day"):
        w = (d.get("rate_limits") or {}).get(k)
        if isinstance(w, dict) and isinstance(w.get("used_percentage"), (int, float)):
            out[k] = [round(w["used_percentage"]), int(w.get("resets_at") or 0)]
    if out:
        live["usage"] = out


def usage_line():
    u = {k: v for k, v in (live["usage"] or {}).items() if not v[1] or v[1] > time.time()}
    parts = []
    if "five_hour" in u:
        p, at = u["five_hour"]
        parts.append(f"5 h: {p}% used" + (time.strftime(", resets %H:%M", time.localtime(at)) if at else ""))
    if "seven_day" in u:
        parts.append(f"week: {u['seven_day'][0]}%")
    return "Claude " + ", ".join(parts) if parts else ""


# Pieces the installed tablet already hides when the server sends them empty.
SHOW = ("weather", "calendar", "now", "shortcuts", "grok", "files", "finished")


def shown(cfg):
    raw = (cfg.get("extras") or {}).get("show")
    raw = raw if isinstance(raw, dict) else {}
    return {k: raw[k] if isinstance(raw.get(k), bool) else True for k in SHOW}


def apply_show(cfg, incoming):
    if not isinstance(incoming, dict):
        raise ValueError("Expected the switches")
    cur = shown(cfg)
    for k in SHOW:
        if k not in incoming:
            continue
        if not isinstance(incoming[k], bool):
            raise ValueError("A switch must be on or off")
        cur[k] = incoming[k]
    cfg.setdefault("extras", {})["show"] = cur
    return cur


def shortcuts(cfg):
    return [{"id": s["id"], "name": s["name"]} for s in cfg["extras"].get("shortcuts", [])]


def run_shortcut(cfg, sid, tell):
    """Runs a command that was typed on this computer. A device only ever sends its id."""
    s = next((s for s in cfg["extras"].get("shortcuts", []) if s["id"] == sid), None)
    if not s or sid in running:
        return False

    def work():
        t0 = time.time()
        try:
            p = subprocess.run(s["cmd"], shell=True, cwd=s.get("dir") or str(Path.home()), stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=3600, creationflags=NO_WINDOW)
            tail = " ".join(p.stdout.decode("utf-8", "replace").split())[-160:]
            tell(s["name"], ("Done" if p.returncode == 0 else f"Failed (code {p.returncode})") + (f" in {time.time() - t0:.0f} s" if time.time() - t0 > 2 else "") + (": " + tail if tail else ""))
        except subprocess.TimeoutExpired:
            tell(s["name"], "Stopped after an hour")
        except OSError as e:
            tell(s["name"], "Could not start: " + str(e)[:120])
        finally:
            running.discard(sid)
    running.add(sid)
    threading.Thread(target=work, daemon=True).start()
    return True


def clean(d, old):
    """Checks what the settings page sent."""
    folder = lambda v: str(v).strip().strip('"')
    out = {"shortcuts": [], "place": old.get("place"), "ics": str(d.get("ics", "")).strip()[:2000]}
    for s in list(d.get("shortcuts", []))[:12]:
        name, cmd, at = str(s.get("name", "")).strip()[:24], str(s.get("cmd", "")).strip()[:1000], folder(s.get("dir", ""))
        if name and cmd:
            if at and not Path(at).is_dir():
                raise ValueError(f"The folder for {name} was not found")
            out["shortcuts"].append({"id": str(s.get("id") or "") or secrets.token_hex(4), "name": name, "cmd": cmd, "dir": at})
    city = str(d.get("city", "")).strip()[:80]
    if not city:
        out["place"] = None
    elif not out["place"] or out["place"][0].lower() != city.lower():
        out["place"] = find_city(city)
        if not out["place"]:
            raise ValueError("That city was not found")
    if out["ics"]:
        try:
            get_agenda(out["ics"])
        except Exception:
            raise ValueError("The calendar link could not be read. It must be an https link that ends in .ics")
    raw = old.get("show")
    if isinstance(raw, dict):
        out["show"] = {k: raw[k] if isinstance(raw.get(k), bool) else True for k in SHOW}
    return out


def start(cfg, active):
    threading.Thread(target=now_loop, args=(active,), daemon=True).start()
    threading.Thread(target=slow_loop, args=(cfg,), daemon=True).start()
