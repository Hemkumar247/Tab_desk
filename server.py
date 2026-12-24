"""TabDesk: file viewer + Claude Code approval page for an old tablet on the home Wi-Fi."""
import asyncio, hashlib, hmac, html, io, json, mimetypes, re, secrets, socket, sys, threading, time, zipfile
from pathlib import Path
from urllib.parse import quote

import fitz
import psutil
import segno
import uvicorn
from PIL import Image, ImageDraw

import extras
import link
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, RedirectResponse, Response

BASE = Path(__file__).resolve().parent
FILES = BASE / "files"
FILES.mkdir(exist_ok=True)
CONFIG = BASE / "config.json"
NOTES = BASE / "notes.txt"
PORT = 8765
MAX_UPLOAD = 500 * 1024 * 1024
HOOK_WAIT = 300  # seconds to wait for a tap before Claude Code falls back to its own prompt

if CONFIG.exists():
    CFG = json.loads(CONFIG.read_text())
else:
    CFG = {"pin": f"{secrets.randbelow(10**6):06d}", "secret": secrets.token_hex(32), "hook_token": secrets.token_hex(24)}
    CONFIG.write_text(json.dumps(CFG, indent=1))
SESSION = hmac.new(CFG["secret"].encode(), CFG["pin"].encode(), hashlib.sha256).hexdigest()

DOCS = {".pdf", ".docx", ".xlsx", ".pptx", ".epub", ".xps", ".cbz"}
IMAGES = {".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp"}
AUDIO = {".mp3", ".m4a", ".ogg", ".wav"}
VIDEO = {".mp4", ".webm"}
TEXT = {".txt", ".md", ".csv", ".log", ".json", ".py", ".js", ".ts", ".yml", ".yaml", ".xml", ".html", ".css", ".sql"}

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
render_lock = threading.Lock()
pending = {}
fails = {"n": 0, "until": 0.0}
ALLOWED_HOSTS = {"127.0.0.1", "localhost"}


def save_config():
    tmp = CONFIG.with_suffix(".tmp")
    tmp.write_text(json.dumps(CFG, indent=1))
    tmp.replace(CONFIG)


def pin_ok(pin):
    if hmac.compare_digest(pin.encode(), CFG["pin"].encode()):
        fails["n"] = 0
        return True
    fails["n"] += 1
    if fails["n"] >= 5:
        fails.update(n=0, until=time.time() + 60)
    return False


FILES_ONLY = hmac.new(CFG["secret"].encode(), b"files" + CFG["pin"].encode(), hashlib.sha256).hexdigest()  # QR guests: files, nothing else
FILE_PATHS = ("/files", "/api/files", "/api/upload/", "/api/delete/", "/view/", "/page/", "/raw/", "/icon/", "/api/wake")
LOCAL = ("/pair", "/qr.svg", "/settings", "/api/join/", "/api/settings", "/api/show", "/api/unpair/")  # only in a browser on this computer


def here(req):
    return req.client.host == "127.0.0.1"


def file_guest(req):
    return here(req) or hmac.compare_digest(req.cookies.get("tf", ""), FILES_ONLY)


def logged_in(req):
    return hmac.compare_digest(req.cookies.get("td", ""), SESSION)


def refuse(req: Request):
    """The answer for a request that may not pass, or None."""
    if (req.headers.get("host") or "").rsplit(":", 1)[0] not in ALLOWED_HOSTS:
        return Response("Unknown host", 400)
    path = req.url.path
    if path.startswith("/hook/"):
        ok = req.client.host == "127.0.0.1" and hmac.compare_digest(req.headers.get("x-hook-token", ""), CFG["hook_token"])
        if not ok:
            return Response("Forbidden", 403)
    elif path != "/login" and not path.startswith(("/dev/", "/go/", "/get")) and not (path == "/qr.svg" and logged_in(req)):
        if path.startswith(LOCAL):
            if not here(req):
                return Response("Open this on the computer itself", 403)
            return Response("Forbidden", 403) if req.method != "GET" and req.headers.get("x-tabdesk") != "1" else None
        if not logged_in(req) and not (path.startswith(FILE_PATHS) and file_guest(req)):
            return RedirectResponse("/login?to=files" if path == "/files" else "/login", 303) if req.method == "GET" and not path.startswith("/api/") else Response("Login needed", 401)
        if req.method != "GET" and req.headers.get("x-tabdesk") != "1":
            return Response("Forbidden", 403)
    return None


class Guard:
    """Plain ASGI, so a hook can notice that Claude Code stopped waiting (the decorator form hides that)."""
    def __init__(self, inner):
        self.inner = inner

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.inner(scope, receive, send)

        async def out(msg):
            if msg["type"] == "http.response.start":
                msg["headers"] = [*msg.get("headers", []), (b"x-content-type-options", b"nosniff"), (b"x-frame-options", b"DENY"), (b"referrer-policy", b"no-referrer")]
            await send(msg)
        await (refuse(Request(scope)) or self.inner)(scope, receive, out)


app.add_middleware(Guard)


CSS = """*{box-sizing:border-box}body{margin:0;font:18px/1.4 Roboto,Arial,sans-serif;background:#10201d;color:#f1f5f2}
a{color:inherit;text-decoration:none}.top{display:flex;align-items:center;padding:12px 16px;background:#18302b}
.top b{flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.wrap{padding:16px;max-width:900px;margin:auto}
.btn,button{display:inline-block;border:0;border-radius:8px;padding:12px 18px;font-size:18px;background:#2c5248;color:#fff;margin:0 0 0 8px}
.go{background:#1f8a5b}.no{background:#b23b3b}.card{background:#18302b;border-radius:10px;padding:16px;margin:0 0 14px}
.row{display:flex;align-items:center}.row a{flex:1;min-width:0;overflow-wrap:break-word;word-wrap:break-word;padding:6px 0}
small{color:#a9beb7}pre{white-space:pre-wrap;word-wrap:break-word;background:#0b1715;padding:12px;border-radius:8px;font-size:16px;margin:10px 0}
input{font-size:20px;padding:12px;border-radius:8px;border:1px solid #47695f;background:#0b1715;color:#fff;max-width:100%}
.big{display:block;font-size:22px;padding:22px}.scroll{overflow:auto;-webkit-overflow-scrolling:touch;text-align:center;background:#333}
.g{display:flex;flex-wrap:wrap;margin:0 -7px}.g>.card{flex:1 1 220px;margin:0 7px 14px}.clk{font-size:60px;line-height:1.1}
.bar{height:8px;background:#0b1715;border-radius:4px;margin:4px 0 10px}.bar i{display:block;height:8px;border-radius:4px;background:#3fb27f}
textarea{width:100%;height:130px;font:18px/1.4 Roboto,Arial,sans-serif;padding:10px;border-radius:8px;border:1px solid #47695f;background:#0b1715;color:#fff}"""


def page(title, body, back=True, icon="desk"):
    nav = back if isinstance(back, str) else '<a class="btn" href="/">Home</a>' if back else ""
    return HTMLResponse(f'<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
                        f'<title>{html.escape(title)}</title><link rel="icon" type="image/png" sizes="192x192" href="/icon/{icon}.png"><style>{CSS}</style></head><body><div class="top"><b>{html.escape(title)}</b>{nav}</div>{body}</body></html>',
                        headers={"Cache-Control": "no-store"})


def find(name):
    p = FILES / name
    if p.parent != FILES or not p.is_file():
        raise HTTPException(404)
    return p


@app.get("/login")
def login_page(bad: int = 0, to: str = ""):
    msg = {1: "<p>Wrong PIN.</p>", 2: "<p>Too many tries. Wait a minute.</p>"}.get(bad, "")
    return page("TabDesk", f'<div class="wrap">{msg}<form method="post" action="/login{"?to=files" if to == "files" else ""}"><p><label for="pin">PIN</label></p>'
                '<input id="pin" name="pin" type="password" inputmode="numeric" autocomplete="off" autofocus> <button class="go">Open</button></form></div>', False)


@app.post("/login")
async def login(req: Request, to: str = ""):
    if time.time() < fails["until"]:
        return RedirectResponse("/login?bad=2", 303)
    form = await req.form()
    if not pin_ok(str(form.get("pin", ""))):
        return RedirectResponse("/login?bad=1", 303)
    res = RedirectResponse("/files" if to == "files" else "/", 303)
    res.set_cookie("td", SESSION, max_age=365 * 86400, httponly=True, samesite="lax")
    return res


HOME = """<div class="wrap"><div id="ask"></div>
<div class="g hm"><div class="card"><div class="clk" id="ck"></div><small id="dt"></small></div><div class="card" id="lap"><small>Laptop</small></div></div>
<div class="card"><b>Send files here</b><p><input type="file" id="f" multiple></p><div id="st"><small>Works from the laptop, phone or tablet.</small></div></div>
<div id="files"></div>
<div class="card hm"><label for="n"><b>Notes</b></label> <small id="ns"></small><textarea id="n"></textarea></div>
<a class="card big hm" href="https://music.youtube.com" target="_blank" rel="noopener">YouTube Music</a></div>
<script>
function call(m,u,cb,body){var x=new XMLHttpRequest();x.open(m,u);x.setRequestHeader('X-TabDesk','1');x.onload=function(){if(x.status==401){location='/login';return}cb&&cb(x)};x.onerror=function(){cb&&cb(x)};x.send(body||null);return x}
function el(t,c,s){var e=document.createElement(t);if(c)e.className=c;if(s!=null)e.textContent=s;return e}
var T=document.title,lastF='',lastA='';
function files(){call('GET','/api/files',function(x){if(x.status!=200||x.responseText==lastF)return;lastF=x.responseText;var b=document.getElementById('files');b.innerHTML='';
JSON.parse(lastF).forEach(function(f){var r=el('div','card row'),a=el('a','',f.name);a.href='/view/'+encodeURIComponent(f.name);a.appendChild(el('br'));a.appendChild(el('small','',f.size));
var d=el('button','','Done');d.onclick=function(){if(d.textContent=='Done'){d.textContent='Remove?';d.className='no';return}call('POST','/api/delete/'+encodeURIComponent(f.name),files)};r.appendChild(a);r.appendChild(d);b.appendChild(r)})})}
function quiz(c,q){var picks=q.ask.map(function(){return []}),one=q.ask.length==1&&!q.ask[0].many;function send(v){call('POST','/api/answer/'+q.id+'/'+v,asks)}
q.ask.forEach(function(a,i){c.appendChild(el('p','',a.q));var bs=[];a.options.forEach(function(o,n){var b=el('button','',o[0]);b.style.margin='0 8px 8px 0';b.title=o[1];bs.push(b);b.onclick=function(){if(one){send(n);return}var at=picks[i].indexOf(n);if(a.many){if(at<0)picks[i].push(n);else picks[i].splice(at,1)}else picks[i]=[n];bs.forEach(function(x,k){x.className=picks[i].indexOf(k)<0?'':'go'})};c.appendChild(b)})});
var r=el('p');if(!one){var s=el('button','go','Send');s.onclick=function(){if(picks.every(function(p){return p.length}))send(picks.map(function(p){return p.join('.')}).join('-'))};r.appendChild(s)}var k=el('button','','Answer on the computer');k.onclick=function(){send('skip')};r.appendChild(k);c.appendChild(r)}
function asks(){call('GET','/api/pending',function(x){if(x.status!=200||x.responseText==lastA)return;lastA=x.responseText;var b=document.getElementById('ask');b.innerHTML='';var l=JSON.parse(lastA);
document.title=(l.length?'('+l.length+') ':'')+T;l.forEach(function(q){var c=el('div','card');c.appendChild(el('b','',q.app+' asks: '+q.tool));c.appendChild(el('br'));c.appendChild(el('small','',q.cwd));if(q.ask){quiz(c,q);b.appendChild(c);return}c.appendChild(el('pre','',q.detail));
[['Deny','no','deny'],['Allow','go','allow']].forEach(function(k){var n=el('button',k[1],k[0]);n.onclick=function(){call('POST','/api/decide/'+q.id+'/'+k[2],asks)};c.appendChild(n)});b.appendChild(c)})})}
document.getElementById('f').onchange=function(){var q=[].slice.call(this.files),s=document.getElementById('st'),i=this,bad=[];(function next(){var f=q.shift();if(!f){s.textContent=bad.length?'Failed: '+bad.join(', '):'Sent.';i.value='';files();return}
s.textContent='Sending '+f.name;var x=call('POST','/api/upload/'+encodeURIComponent(f.name),function(r){if(r.status!=200)bad.push(f.name);next()},f);x.upload.onprogress=function(e){if(e.total)s.textContent='Sending '+f.name+' '+Math.round(e.loaded*100/e.total)+'%'}})()};
function clock(){var d=new Date(),h=d.getHours(),m=d.getMinutes();document.getElementById('ck').textContent=(h%12||12)+':'+(m<10?'0':'')+m;
document.getElementById('dt').textContent=['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'][d.getDay()]+', '+d.getDate()+' '+['January','February','March','April','May','June','July','August','September','October','November','December'][d.getMonth()]}
function lap(){call('GET','/api/status',function(x){var b=document.getElementById('lap');b.innerHTML='';b.appendChild(el('b','','Laptop'));if(x.status!=200){b.appendChild(el('br'));b.appendChild(el('small','','Not reachable'));return}
JSON.parse(x.responseText).forEach(function(r){b.appendChild(el('div','',r[0]+' '+r[1]+'%'+r[2]));var o=el('div','bar'),i=el('i');i.style.width=r[1]+'%';o.appendChild(i);b.appendChild(o)})})}
var nt=document.getElementById('n'),ns=document.getElementById('ns'),tm;function notes(){if(document.activeElement==nt||tm)return;call('GET','/api/notes',function(x){if(x.status==200&&document.activeElement!=nt&&!tm)nt.value=x.responseText})}
nt.oninput=function(){ns.textContent='...';clearTimeout(tm);tm=setTimeout(function(){call('POST','/api/notes',function(x){tm=0;ns.textContent=x.status==200?'Saved':'Not saved'},nt.value)},800)};
clock();lap();notes();setInterval(clock,5000);setInterval(lap,15000);setInterval(notes,15000);files();asks();setInterval(asks,2000);setInterval(files,5000);
</script>"""


@app.get("/")
def home():
    return page("TabDesk", HOME, False)


SEND = """<style>.drop{display:block;border:2px dashed #3fb27f;border-radius:16px;padding:34px 16px;text-align:center;font-size:24px;margin:0 0 14px;cursor:pointer}.drop.on{background:#1f8a5b}
.drop small{display:block;font-size:16px;margin-top:6px}.drop input{position:absolute;left:-9999px}.qr{display:flex;align-items:center}.qr img{width:170px;height:170px;border-radius:10px;margin-right:18px;background:#fff}</style>
<div class="wrap"><label class="drop" id="dz">Tap to choose files<small id="st">or drop them here</small><input type="file" id="f" multiple></label>
<div id="files"></div><!--QR--><div class="card row"><span style="flex:1">Tablet screen off?</span><button class="go" id="wk">Wake it</button></div></div>
<script>
function call(m,u,cb,body){var x=new XMLHttpRequest();x.open(m,u);x.setRequestHeader('X-TabDesk','1');x.onload=function(){if(x.status==401){location='/login';return}cb&&cb(x)};x.onerror=function(){cb&&cb(x)};x.send(body||null);return x}
function el(t,c,s){var e=document.createElement(t);if(c)e.className=c;if(s!=null)e.textContent=s;return e}
var last='',dz=document.getElementById('dz'),st=document.getElementById('st'),inp=document.getElementById('f'),busy=0;
function files(){call('GET','/api/files',function(x){if(x.status!=200||x.responseText==last)return;last=x.responseText;var b=document.getElementById('files');b.innerHTML='';
JSON.parse(last).forEach(function(f){var u=encodeURIComponent(f.name),r=el('div','card row'),a=el('a','',f.name);a.href='/view/'+u;a.appendChild(el('br'));a.appendChild(el('small','',f.size));
var s=el('a','btn','Save');s.style.flex='none';s.style.padding='12px 18px';s.href='/raw/'+u+'?dl=1';
var d=el('button','','Delete');d.onclick=function(){if(d.textContent=='Delete'){d.textContent='Sure?';d.className='no';return}call('POST','/api/delete/'+u,files)};r.appendChild(a);r.appendChild(s);r.appendChild(d);b.appendChild(r)})})}
function send(list){if(busy)return;var q=[].slice.call(list),n=q.length,bad=[];if(!n)return;busy=1;(function next(){var f=q.shift();if(!f){busy=0;st.textContent=bad.length?'Not sent: '+bad.join(', '):(n==1?'Sent. It is on the tablet now.':n+' files sent. They are on the tablet now.');inp.value='';files();return}
st.textContent='Sending '+f.name;var x=call('POST','/api/upload/'+encodeURIComponent(f.name),function(r){if(r.status!=200)bad.push(f.name);next()},f);x.upload.onprogress=function(e){if(e.total)st.textContent='Sending '+f.name+' '+Math.round(e.loaded*100/e.total)+'%'}})()}
inp.onchange=function(){send(inp.files)};document.getElementById('wk').onclick=function(){var b=this;call('POST','/api/wake',function(x){b.textContent=x.status==200?'Sent':'Try again';setTimeout(function(){b.textContent='Wake it'},3000)})};
document.ondragover=function(e){e.preventDefault();dz.className='drop on'};document.ondragleave=function(){dz.className='drop'};document.ondrop=function(e){e.preventDefault();dz.className='drop';send(e.dataTransfer.files)};
files();setInterval(files,4000);var qr=document.getElementById('qr');if(qr)setInterval(function(){qr.src='/qr.svg?'+Date.now()},240000);
</script>"""


def lan_url():
    ip = link.listen_ip()[0]
    return f"http://{ip}:{PORT}" if ip else None


@app.get("/files")
def files_page(req: Request):
    full, url = logged_in(req), lan_url()
    qr = f"""<div class="card qr"><img id="qr" src="/qr.svg" alt="QR code"><div><b>Send from a phone</b><p>Scan this with its camera. No PIN needed.</p><small>From a computer, open<br>{url}/files</small></div></div>""" if url and (full or here(req)) else ""
    return page("Files", SEND.replace("<!--QR-->", qr), full, "files")


@app.get("/qr.svg")
def qr_code():
    url = lan_url()
    if not url:
        raise HTTPException(404)
    out = io.BytesIO()
    segno.make(url + "/go/" + link.invite(), error="m").save(out, kind="svg", scale=6, border=3, light="#fff")
    return Response(out.getvalue(), media_type="image/svg+xml", headers={"Cache-Control": "no-store"})


@app.get("/icon/{name}.png")
def icon(name: str):
    im = Image.new("RGB", (192, 192), "#1f8a5b" if name == "files" else "#2c5248")
    d = ImageDraw.Draw(im)
    if name == "files":
        d.polygon([(36, 52), (84, 52), (98, 70), (156, 70), (156, 142), (36, 142)], fill="white")
    else:
        for x, y in ((40, 40), (104, 40), (40, 104), (104, 104)):
            d.rectangle((x, y, x + 48, y + 48), fill="white")
    out = io.BytesIO()
    im.save(out, "PNG")
    return Response(out.getvalue(), media_type="image/png", headers={"Cache-Control": "private, max-age=86400"})


@app.get("/api/status")
def status():
    rows = [["CPU", round(psutil.cpu_percent(0.3)), ""], ["Memory", round(psutil.virtual_memory().percent), ""]]
    bat = psutil.sensors_battery()
    if bat:
        rows.append(["Battery", round(bat.percent), " charging" if bat.power_plugged else ""])
    return JSONResponse(rows, headers={"Cache-Control": "no-store"})


@app.get("/api/notes")
def get_notes():
    return Response(NOTES.read_bytes() if NOTES.exists() else b"", media_type="text/plain; charset=utf-8", headers={"Cache-Control": "no-store"})


@app.post("/api/notes")
async def save_notes(req: Request):
    data = await req.body()
    if len(data) > 200_000:
        raise HTTPException(413)
    NOTES.write_bytes(data)
    return {}


@app.get("/api/files")
def list_files():
    items = sorted((p for p in FILES.iterdir() if p.is_file() and p.suffix != ".part"), key=lambda p: -p.stat().st_mtime)
    return [{"name": p.name, "size": f"{p.stat().st_size / 1048576:.1f} MB"} for p in items]


@app.post("/api/upload/{name}")
async def upload(name: str, req: Request):
    name = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", name).strip(" .")[-150:] or "file"
    if re.match(r"(?i)^(con|prn|aux|nul|com\d|lpt\d)(\.|$)", name):
        name = "_" + name
    part = FILES / (secrets.token_hex(8) + ".part")
    size = 0
    try:
        with part.open("wb") as f:
            async for chunk in req.stream():
                size += len(chunk)
                if size > MAX_UPLOAD:
                    raise HTTPException(413)
                f.write(chunk)
        dest, n = FILES / name, 1
        while dest.exists():
            n += 1
            dest = FILES / f"{Path(name).stem} ({n}){Path(name).suffix}"
        part.rename(dest)
    finally:
        part.unlink(missing_ok=True)
    link.wake_up()
    return {"name": dest.name}


@app.post("/api/delete/{name}")
def delete(name: str):
    find(name).unlink()
    return {}


def show_file(name, body):
    return page(name, body, f'<a class="btn" href="/raw/{quote(name, safe="")}?dl=1">Save</a><a class="btn go" href="/files">Files</a>')


@app.get("/view/{name}")
def view(name: str):
    p, ext, u = find(name), Path(name).suffix.lower(), quote(name, safe="")
    if ext in DOCS:
        try:
            with render_lock, fitz.open(p) as d:
                if d.needs_pass:
                    return show_file(name, '<div class="wrap">This file is password protected.</div>')
                n = d.page_count
        except Exception:
            return show_file(name, '<div class="wrap">This file could not be opened.</div>')
        return show_file(name, f"""<div class="scroll" id="s"><img id="i" alt="page" style="width:100%"></div>
<div class="top" style="position:fixed;bottom:0;left:0;right:0"><b id="t"></b><button onclick="z(-1)">&minus;</button><button onclick="z(1)">+</button><button onclick="g(-1)">Prev</button><button onclick="g(1)">Next</button></div><div style="height:80px"></div>
<script>var n={n},k='p:{u}',c=Math.min(+(sessionStorage.getItem(k)||0),n-1),w=100,i=document.getElementById('i'),pre=new Image();
function src(x){{return '/page/{u}/'+x+'?w='+(w>100?1600:1100)}}
function show(){{i.src=src(c);i.style.width=w+'%';document.getElementById('t').textContent=(c+1)+' / '+n;sessionStorage.setItem(k,c);if(c+1<n)i.onload=function(){{pre.src=src(c+1)}}}}
function g(d){{var x=c+d;if(x<0||x>=n)return;c=x;show();window.scrollTo(0,0)}}function z(d){{w=Math.max(50,Math.min(300,w+d*50));show()}}show();</script>""")
    if ext in IMAGES:
        return show_file(name, f'<div class="scroll"><img src="/raw/{u}" alt="" style="max-width:100%"></div>')
    if ext in AUDIO:
        return show_file(name, f'<div class="wrap"><audio controls autoplay src="/raw/{u}" style="width:100%"></audio></div>')
    if ext in VIDEO:
        return show_file(name, f'<video controls src="/raw/{u}" style="width:100%"></video>')
    if ext in TEXT:
        with p.open("rb") as f:
            return show_file(name, f'<div class="wrap"><pre>{html.escape(f.read(2_000_000).decode("utf-8", "replace"))}</pre></div>')
    return show_file(name, f'<div class="wrap"><p>No preview for this file type.</p><a class="btn" href="/raw/{u}">Download</a></div>')


@app.get("/page/{name}/{num}")
def render(name: str, num: int, w: int = 1100):
    p = find(name)
    if p.suffix.lower() not in DOCS:
        raise HTTPException(404)
    with render_lock, fitz.open(p) as d:
        if not 0 <= num < d.page_count:
            raise HTTPException(404)
        pg = d[num]
        zoom = min(max(w, 300), 1600) / max(pg.rect.width, 1)
        zoom = min(zoom, 6000 / max(pg.rect.height, 1))
        data = pg.get_pixmap(matrix=fitz.Matrix(zoom, zoom), alpha=False).tobytes("jpeg", jpg_quality=82)
    return Response(data, media_type="image/jpeg", headers={"Cache-Control": "private, max-age=600"})


@app.get("/raw/{name}")
def raw(name: str, dl: int = 0):
    p = find(name)
    if dl:
        return FileResponse(p, media_type="application/octet-stream", filename=p.name)
    if p.suffix.lower() in IMAGES | AUDIO | VIDEO:
        return FileResponse(p, media_type=mimetypes.guess_type(p.name)[0])
    return FileResponse(p, media_type="application/octet-stream", filename=p.name)


def questions(data):
    """Claude's questions as [{q, many, options: [[label, description]]}], or None if a tap cannot answer them."""
    try:
        out = [{"q": str(q["question"]), "many": bool(q.get("multiSelect")), "options": [[str(o["label"]), str(o.get("description") or "")] for o in q["options"]]} for q in data["questions"]]
    except (KeyError, TypeError):
        return None
    return out if out and all(q["options"] for q in out) and len({q["q"] for q in out}) == len(out) else None


def pick(qid, picks):
    """picks: the chosen option numbers, questions split by '-', several choices by '.', such as 0-1.2; or 'skip'."""
    q = pending.get(qid)
    if not q or q["answer"] or "ask" not in q:
        return False
    if picks == "skip":
        q["answer"] = "skip"
        return True
    try:
        groups = [[int(n) for n in g.split(".")] for g in picks.split("-")]
        if len(groups) != len(q["ask"]) or any(len(set(g)) != len(g) or min(g) < 0 or (len(g) > 1 and not a["many"]) for g, a in zip(groups, q["ask"])):
            return False
        q["picked"] = {a["q"]: ", ".join(a["options"][n][0] for n in g) for g, a in zip(groups, q["ask"])}
    except (ValueError, IndexError):
        return False
    q["answer"] = "allow"
    return True


@app.post("/hook/permission")
async def permission(req: Request):
    ev = await req.json()
    tool = ev.get("tool_name", "?")
    asked = questions(ev.get("tool_input")) if tool == "AskUserQuestion" else None
    if tool == "ExitPlanMode" or tool == "AskUserQuestion" and not asked:  # these need a real answer in the terminal
        return {}
    if not link.listening():  # no tablet or page is watching: Claude Code just asks here
        return {}
    data = ev.get("tool_input") or {}
    detail = data["command"] if set(data) <= {"command", "description", "timeout"} and "command" in data else json.dumps(data, indent=1, ensure_ascii=False)
    qid = secrets.token_hex(8)
    pending[qid] = {"id": qid, "app": "Claude Code", "session": ev.get("session_id"), "tool": tool, "cwd": ev.get("cwd", ""), "detail": detail, "answer": None}
    if asked:
        pending[qid].update(tool="a question", detail="", ask=asked)
    try:
        end = time.time() + HOOK_WAIT
        while time.time() < end and not await req.is_disconnected():
            if qid not in pending:
                return {}
            ans = pending[qid]["answer"]
            if ans == "skip":
                return {}
            if ans:
                decision = {"behavior": ans}
                if asked:
                    decision["updatedInput"] = {**data, "answers": pending[qid]["picked"]}
                if ans == "deny":
                    decision["message"] = "Denied by the user from the tablet."
                return {"hookSpecificOutput": {"hookEventName": "PermissionRequest", "decision": decision}}
            await asyncio.sleep(0.3)
        return {}
    finally:
        pending.pop(qid, None)


@app.get("/api/pending")
async def list_pending():
    link.seen["page"] = time.time()
    return JSONResponse([{k: q[k] for k in ("id", "app", "tool", "cwd", "detail", "ask") if k in q} for q in list(pending.values()) if not q["answer"]], headers={"Cache-Control": "no-store"})


@app.post("/api/decide/{qid}/{answer}")
async def decide(qid: str, answer: str):
    if answer not in ("allow", "deny") or qid not in pending or pending[qid]["answer"] or "ask" in pending[qid]:
        raise HTTPException(404)
    pending[qid]["answer"] = answer
    return {}


@app.post("/api/answer/{qid}/{picks}")
async def api_answer(qid: str, picks: str):
    if not pick(qid, picks):
        raise HTTPException(404)
    return {}


@app.post("/api/wake")
async def api_wake():
    link.wake_up()
    return {}


KIT = ("server.py", "link.py", "extras.py", "notify.py", "setup.py", "Setup.cmd", "setup.sh", "start.sh", "Start TabDesk.cmd", "README.md", "NOTICE.txt", "TabDesk.apk")


@app.get("/get")
def get_page(req: Request):
    u = "http://" + req.headers["host"]
    if here(req):
        u = lan_url() or u
    win = f'powershell -c "irm {u}/get/win | iex"'
    nix = f"curl -s {u}/get/sh | sh"
    row = lambda i, t: f"""<div class="row" style="margin:8px 0"><input id="{i}" readonly value="{html.escape(t)}" style="flex:1;min-width:0;font:16px Consolas,monospace"><button class="go" onclick="var x=document.getElementById('{i}');x.select();document.execCommand('copy');this.textContent='Copied'">Copy</button></div>"""
    return page("Add a device", f"""<div class="wrap"><div class="card"><b>Add this computer</b><p>1. Copy the line for this computer.</p><small>Windows: press Win + R, paste, Enter</small>{row("w", win)}<small>Mac or Linux: paste into Terminal</small>{row("m", nix)}
<p>2. On the tablet tap <b>Agents</b>, <b>Add computer</b>, then this computer's name.</p><p>3. Click <b>Allow</b> here. That is all.</p></div>
<div class="card"><b>Add an old phone or tablet</b><p>Android 4.4 or newer: <a class="btn go" href="/get/TabDesk.apk">Download the app</a></p><p><small>Android asks you to allow installs from this source.</small></p></div>
<div class="card"><small>Prefer files? <a href="/get/TabDesk.zip"><u>TabDesk.zip</u></a>, then open Setup.cmd or run sh setup.sh.</small></div></div>""", False)


@app.get("/get/win")
def get_win(req: Request):
    return Response(f"""$ErrorActionPreference='Stop'
$h=Join-Path $env:USERPROFILE 'TabDesk'; $z=Join-Path $env:TEMP 'TabDesk.zip'
Write-Host 'Getting TabDesk...'
Invoke-WebRequest 'http://{req.headers["host"]}/get/TabDesk.zip' -OutFile $z -UseBasicParsing
Expand-Archive $z $env:USERPROFILE -Force; Remove-Item $z
Start-Process (Join-Path $h 'Setup.cmd') -WorkingDirectory $h
""", media_type="text/plain")


@app.get("/get/sh")
def get_sh(req: Request):
    return Response(f"""set -e
cd "$HOME"; curl -s -o /tmp/TabDesk.zip "http://{req.headers["host"]}/get/TabDesk.zip"
python3 -m zipfile -e /tmp/TabDesk.zip "$HOME"; rm /tmp/TabDesk.zip
sh "$HOME/TabDesk/setup.sh"
""", media_type="text/plain")


@app.get("/get/TabDesk.zip")
def get_kit():  # program files only: never config.json, notes or your files
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for n in KIT:
            if (BASE / n).is_file():
                z.write(BASE / n, "TabDesk/" + n)
    return Response(out.getvalue(), media_type="application/zip", headers={"Content-Disposition": 'attachment; filename="TabDesk.zip"'})


@app.get("/get/TabDesk.apk")
def get_app():
    if not (BASE / "TabDesk.apk").is_file():
        raise HTTPException(404)
    return FileResponse(BASE / "TabDesk.apk", media_type="application/vnd.android.package-archive", filename="TabDesk.apk")


@app.get("/pair")
def pair_page():
    names = "".join(f"""<div class="row"><span style="flex:1">{html.escape(d['name'])} <small>since {html.escape(d['paired'])}</small></span><button onclick="go('/api/unpair/{k}')">Remove</button></div>""" for k, d in CFG["devices"].items()) or "None yet"
    where = lan_url() or "No Wi-Fi connection found"
    j = link.join
    asks = f"""<div class="card" style="background:#1f5c46"><b>{html.escape(j['name'])} wants to connect</b><p>Click Allow only if it shows this number:</p><div class="clk">{j['code']}</div>
<p><button class="no" style="margin:0" onclick="go('/api/join/no')">Refuse</button><button class="go" onclick="go('/api/join/yes')">Allow</button></p></div>""" if j and j["until"] > time.time() and j["ok"] is None else ""
    return page("TabDesk on " + link.PC, f"""<div class="wrap">{asks}<div class="card"><b>Connect a phone or tablet</b><p>1. App not installed yet? Open <b>{where}/get</b> in its browser and install TabDesk.</p><p>2. Open <b>TabDesk</b> on it, tap <b>Add computer</b>, then <b>{html.escape(link.PC)}</b>.</p><p>3. This page then shows a number. Click <b>Allow</b> if both numbers match.</p>
<p><small>PIN, only if asked: {CFG['pin']}. Address: {where}</small></p></div><div class="card"><b>Paired devices</b>{names}</div>
<div class="card"><b>Another computer</b><p>Open <b>{where}/get</b> on it.</p></div><a class="card big" href="/files">Send files to the tablet</a><a class="card big" href="/settings">Shortcut buttons, weather, calendar</a></div>
<script>function go(u){{var x=new XMLHttpRequest();x.open('POST',u);x.setRequestHeader('X-TabDesk','1');x.onload=function(){{location.reload()}};x.send()}}
var had={'true' if asks else 'false'};setInterval(function(){{var x=new XMLHttpRequest();x.open('GET','/api/join/');x.onload=function(){{if(x.status==200&&(x.responseText=='1')!=had)location.reload()}};x.send()}},1500)</script>""", False)


@app.get("/api/join/")
def join_waiting():
    return Response("1" if link.join and link.join["until"] > time.time() and link.join["ok"] is None else "0", headers={"Cache-Control": "no-store"})


@app.post("/api/join/{answer}")
def join_answer(answer: str):
    if link.join and link.join["ok"] is None:
        link.join["ok"] = answer == "yes"
    return {}


@app.post("/api/unpair/{dev}")
def unpair(dev: str):
    CFG["devices"].pop(dev, None)
    save_config()
    return {}


@app.get("/settings")
def settings_page():
    x = CFG["extras"]
    data = json.dumps({"shortcuts": x.get("shortcuts", []), "city": (x.get("place") or [""])[0], "ics": x.get("ics", "")}).replace("<", "\\u003c")
    return page("TabDesk settings", """<style>.s input{width:100%;margin:0 0 6px;font-size:16px}</style><div class="wrap">
<div class="card"><b>Shortcut buttons</b><p><small>Each one becomes a button on the tablet that runs this command on this computer. The tablet can only press them, never change them.</small></p><div id="l"></div><button style="margin:0" onclick="add({})">Add a button</button></div>
<div class="card s"><b>Weather</b><p><small>A city name. It is sent to open-meteo.com. Leave empty to turn it off.</small></p><input id="city" placeholder="City"></div>
<div class="card s"><b>Calendar</b><p><small>The private https link of your calendar in iCal format (.ics). Google Calendar: Settings, your calendar, Secret address in iCal format. It stays on this computer.</small></p><input id="ics" type="password" autocomplete="off" placeholder="https://...ics"></div>
<p><button class="go" style="margin:0" id="save">Save</button> <span id="m"></span></p></div>
<script>var D=/*DATA*/;var l=document.getElementById('l');function add(s){var d=document.createElement('div');d.className='s';d.style.margin='0 0 16px';d.id2=s.id||'';[['name','Name, such as Run tests'],['cmd','Command, such as npm test'],['dir','Folder (optional), such as C:\\\\work\\\\app']].forEach(function(k){var i=document.createElement('input');i.placeholder=k[1];i.value=s[k[0]]||'';i.k=k[0];d.appendChild(i)});var b=document.createElement('button');b.textContent='Remove';b.style.margin=0;b.onclick=function(){l.removeChild(d)};d.appendChild(b);l.appendChild(d)}
D.shortcuts.forEach(add);if(!D.shortcuts.length)add({});city.value=D.city;ics.value=D.ics;
save.onclick=function(){m.textContent='Checking...';var o={city:city.value,ics:ics.value,shortcuts:[].map.call(l.children,function(d){var s={id:d.id2};[].forEach.call(d.querySelectorAll('input'),function(i){s[i.k]=i.value});return s})};var x=new XMLHttpRequest();x.open('POST','/api/settings');x.setRequestHeader('X-TabDesk','1');x.onload=function(){m.textContent=x.status==200?'Saved. The tablet shows it now.':JSON.parse(x.responseText).detail||'Not saved'};x.send(JSON.stringify(o))}
</script>""".replace("/*DATA*/", data), '<a class="btn" href="/pair">Back</a>')


@app.post("/api/settings")
async def save_settings(req: Request):
    try:
        new = await asyncio.to_thread(extras.clean, json.loads((await req.body())[:50_000]), CFG["extras"])
    except (ValueError, OSError, AttributeError, TypeError) as e:
        raise HTTPException(400, str(e)[:200])
    CFG["extras"] = new
    save_config()
    extras.poke.set()
    return {}


@app.get("/api/show")
async def get_show():
    return extras.shown(CFG)


@app.post("/api/show")
async def save_show(req: Request):
    try:
        flags = extras.apply_show(CFG, json.loads((await req.body())[:2000]))
    except (ValueError, TypeError) as e:
        raise HTTPException(400, str(e)[:200])
    save_config()
    return flags


link.attach(app, sys.modules[__name__])


def main():
    while True:  # starts again on the new address when the computer changes network
        ip, _ = link.listen_ip()
        ALLOWED_HOSTS.clear()
        ALLOWED_HOSTS.update({"127.0.0.1", "localhost"})
        socks = []
        for a in filter(None, ["127.0.0.1", ip]):  # never the office Ethernet
            s = socket.socket()
            if sys.platform != "win32":
                s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            s.bind((a, PORT))
            socks.append(s)
            ALLOWED_HOSTS.add(a)
            if sys.stdout:
                print(f"TabDesk on http://{a}:{PORT}", flush=True)
        server = uvicorn.Server(uvicorn.Config(app, log_config=None, proxy_headers=False, timeout_graceful_shutdown=2))
        t = threading.Thread(target=server.run, kwargs={"sockets": socks}, daemon=True)
        t.start()
        while t.is_alive() and link.listen_ip()[0] == ip:
            time.sleep(5)
        server.should_exit = True
        t.join(10)
        for s in socks:
            s.close()
        time.sleep(1)


if __name__ == "__main__":
    main()
