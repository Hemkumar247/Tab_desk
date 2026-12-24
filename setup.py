"""Sets TabDesk up on this computer. Safe to run again. Options: --no-pip, --autostart, --no-autostart, --remove"""
import json, os, plistlib, secrets, shutil, socket, subprocess, sys, time, webbrowser
from pathlib import Path

BASE = Path(__file__).resolve().parent
CONFIG = BASE / "config.json"
SETTINGS = Path(os.environ.get("CLAUDE_CONFIG_DIR") or Path.home() / ".claude") / "settings.json"
URL = "http://127.0.0.1:8765/hook/"


def config():
    cfg = json.loads(CONFIG.read_text()) if CONFIG.exists() else {}
    cfg.setdefault("pin", f"{secrets.randbelow(10**6):06d}")
    cfg.setdefault("secret", secrets.token_hex(32))
    cfg.setdefault("hook_token", secrets.token_hex(24))
    CONFIG.write_text(json.dumps(cfg, indent=1))
    return cfg


def claude_hooks(cfg, install=True):
    if not SETTINGS.parent.exists():
        return "Claude Code was not found on this computer, so its hook was skipped."
    data = json.loads(SETTINGS.read_text(encoding="utf-8-sig")) if SETTINGS.exists() else {}
    if SETTINGS.exists():
        shutil.copy2(SETTINGS, SETTINGS.with_name(f"settings.before-tabdesk-{time.strftime('%Y%m%d-%H%M%S')}.json"))
    hooks = data.setdefault("hooks", {})
    for name in ("PermissionRequest", "Stop"):  # drop our own old entries, keep everyone else's
        groups = []
        for g in hooks.get(name, []):
            rest = [h for h in g.get("hooks", []) if not str(h.get("url", "")).startswith(URL)]
            if rest:
                groups.append({**g, "hooks": rest})
        if install:
            path, wait = ("permission", 310) if name == "PermissionRequest" else ("event", 5)
            groups.append({"hooks": [{"type": "http", "url": URL + path, "timeout": wait, "headers": {"X-Hook-Token": cfg["hook_token"]}}]})
        if groups:
            hooks[name] = groups
        else:
            hooks.pop(name, None)
    ours = "notify.py --statusline"  # shares only the usage percentages; an existing status line is left alone
    if install and "statusLine" not in data:
        data["statusLine"] = {"type": "command", "command": f'"{Path(sys.executable).as_posix()}" "{(BASE / "notify.py").as_posix()}" --statusline'}
    elif not install and ours in str((data.get("statusLine") or {}).get("command", "")).replace('"', ""):
        data.pop("statusLine")
    SETTINGS.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return "Claude Code is connected." if install else "Claude Code's hook was removed."


def autostart(on):
    me, script = sys.executable, str(BASE / "server.py")
    if os.name == "nt":
        f = Path(os.environ["APPDATA"]) / "Microsoft/Windows/Start Menu/Programs/Startup/TabDesk.vbs"
        text = f'CreateObject("WScript.Shell").Run """{quiet_python()}"" ""{script}""", 0\r\n'
    elif sys.platform == "darwin":
        f = Path.home() / "Library/LaunchAgents/com.tabdesk.plist"
        text = plistlib.dumps({"Label": "com.tabdesk", "ProgramArguments": [me, script], "RunAtLoad": True}).decode()
    else:
        f = Path.home() / ".config/autostart/tabdesk.desktop"
        text = f'[Desktop Entry]\nType=Application\nName=TabDesk\nExec="{me}" "{script}"\n'
    if not on:
        f.unlink(missing_ok=True)
        return "TabDesk will not start by itself."
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(text, encoding="utf-8")
    return "TabDesk will start when you sign in."


def quiet_python():
    """The Python that opens no window, where there is one."""
    p = Path(sys.executable).with_name("pythonw.exe")
    return p if os.name == "nt" and p.exists() else Path(sys.executable)


def running():
    with socket.socket() as s:
        return s.connect_ex(("127.0.0.1", 8765)) == 0


def main():
    args = sys.argv[1:]
    if "--remove" in args:
        print(claude_hooks({}, False))
        print(autostart(False))
        return
    if "--no-pip" not in args:
        subprocess.run([sys.executable, "-m", "pip", "install", "-q", "fastapi", "uvicorn", "pymupdf", "psutil", "pillow", "segno", "recurring-ical-events"] + (["winrt-runtime", "winrt-Windows.Media.Control", "winrt-Windows.Foundation", "winrt-Windows.Foundation.Collections"] if os.name == "nt" else []), check=True)
    cfg = config()
    print(claude_hooks(cfg))
    if "--autostart" in args or "--no-autostart" in args:
        print(autostart("--autostart" in args))
    elif sys.stdin.isatty():
        try:
            yes = input("Start TabDesk when you sign in? (y/n) ").strip().lower().startswith("y")
        except EOFError:  # nobody there to answer
            yes = False
        print(autostart(yes))
    print("OpenCode needs no setup: its requests are picked up while its background service runs.")
    if "--start" in args:
        if not running():
            subprocess.Popen([str(quiet_python()), str(BASE / "server.py")], cwd=BASE, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
            for _ in range(40):
                if running():
                    break
                time.sleep(.5)
            else:
                sys.exit("TabDesk did not start. Run server.py by hand to see why.")
        webbrowser.open("http://127.0.0.1:8765/pair")
    print("\nReady. The next steps are on the page that opened: http://127.0.0.1:8765/pair")


if __name__ == "__main__":
    main()
