"""Makes the download for the Releases page. Run: python app/pack.py OUT.zip [TabDesk.apk]"""
import ast, sys, zipfile
from pathlib import Path

base = Path(__file__).resolve().parent.parent
kit = next(ast.literal_eval(n.value) for n in ast.parse((base / "server.py").read_text(encoding="utf-8")).body
           if isinstance(n, ast.Assign) and n.targets[0].id == "KIT")
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_DEFLATED) as z:
    for n in kit:
        if n != "TabDesk.apk":  # the one in this folder may hold your own icons, so the app is always named
            data = (base / n).read_bytes().replace(b"\r\n", b"\n")
            z.writestr("TabDesk/" + n, data.replace(b"\n", b"\r\n") if n.endswith(".cmd") else data)
    if len(sys.argv) > 2:
        z.write(sys.argv[2], "TabDesk/TabDesk.apk")
print(sys.argv[1], len(z.namelist()), "files")
