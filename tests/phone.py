"""Pairs the real app on a connected phone or emulator with TabDesk on this computer. Run: python tests/phone.py SHOTS_FOLDER"""
import re, subprocess, sys, time, urllib.request
from pathlib import Path

out = Path(sys.argv[1])
out.mkdir(exist_ok=True)


def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True, timeout=90).stdout


def shot(name):
    (out / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def screen():
    adb("shell", "uiautomator dump /sdcard/ui.xml")
    return adb("shell", "cat /sdcard/ui.xml").decode("utf-8", "replace")


def tap(text, tries=12):
    for _ in range(tries):
        m = re.search(r'text="' + text + r'"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen(), re.I)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            adb("shell", f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
            time.sleep(2)
            return
        for old in ("Continue", "OK"):  # Android's own notice about apps made for older versions
            n = re.search(r'text="' + old + r'"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen(), re.I)
            if n and old.lower() != text.lower():
                x1, y1, x2, y2 = map(int, n.groups())
                adb("shell", f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
        time.sleep(2)
    shot("stuck")
    sys.exit(f"FAIL: '{text}' is not on the screen")


adb("reverse", "tcp:8765", "tcp:8765")
adb("logcat", "-c")
adb("shell", "am start -n com.tabdesk/.MainActivity")
time.sleep(6)
shot("1-first-start")
tap("Add computer")
time.sleep(3)
tap("Type an address")
adb("shell", "input text 127.0.0.1")
tap("OK")
time.sleep(4)
shot("2-number")
number = re.search(r"this number:\D*(\d\d)", screen())
page = urllib.request.urlopen("http://127.0.0.1:8765/pair").read().decode()
assert number and f'<div class="clk">{number[1]}</div>' in page, "FAIL: the numbers differ"
urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8765/api/join/yes", data=b"", headers={"X-TabDesk": "1"}))
time.sleep(12)
shot("3-paired")
assert "Connected" in screen(), "FAIL: not connected after Allow"
adb("shell", "am start -n com.tabdesk/.HomeActivity")
time.sleep(6)
shot("4-home")
crash = adb("logcat", "-d", "-s", "AndroidRuntime:E").decode("utf-8", "replace")
assert "com.tabdesk" not in crash, "FAIL: crashed\n" + crash
print("all good on Android", adb("shell", "getprop ro.build.version.release").decode().strip())
