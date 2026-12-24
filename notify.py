"""Shows a message on the paired tablets.
  python notify.py "Backup finished"        shows this text
  python notify.py --run npm test           runs the command, then tells how it ended
  python notify.py --statusline             used by Claude Code to share its usage limits
"""
import json, os, subprocess, sys, time, urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent


def post(path, data):
    try:
        key = json.loads((HERE / "config.json").read_text())["hook_token"]
        req = urllib.request.Request("http://127.0.0.1:8765/hook/" + path, json.dumps(data).encode(), {"X-Hook-Token": key, "Content-Type": "application/json"})
        with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(req, timeout=2) as r:
            return json.loads(r.read() or b"{}")
    except (OSError, ValueError, KeyError):
        return None


def main():
    a = sys.argv[1:]
    if a[:1] == ["--statusline"]:
        limits = json.loads(sys.stdin.buffer.read() or b"{}").get("rate_limits")
        print(((post("usage", {"rate_limits": limits}) if limits else None) or {}).get("line", ""))
    elif a[:1] == ["--run"] and len(a) > 1:
        t0 = time.time()
        code = subprocess.run(subprocess.list2cmdline(a[1:]) if os.name == "nt" else a[1:], shell=os.name == "nt").returncode
        post("notify", {"title": Path.cwd().name, "text": f"{' '.join(a[1:])[:120]}: {'done' if code == 0 else f'failed (code {code})'} in {time.time() - t0:.0f} s"})
        sys.exit(code)
    elif a:
        if post("notify", {"title": Path.cwd().name, "text": " ".join(a)}) is None:
            sys.exit("TabDesk is not running on this computer.")
    else:
        print(__doc__)


main()
