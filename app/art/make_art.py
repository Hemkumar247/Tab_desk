"""Draws TabDesk's wallpaper, glass panels and icons. Run: python art/make_art.py (needs Pillow and numpy)."""
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

RES = Path(__file__).resolve().parent.parent / "res"
S = 4  # drawn this much larger, then reduced


def out(folder, name):
    (RES / folder).mkdir(exist_ok=True)
    return RES / folder / name


def wallpaper():
    """Already soft, so a clear panel on it looks like frosted glass without any live blur."""
    w, h = 400, 640
    y, x = np.mgrid[0:h, 0:w].astype(float)
    x, y = x / w, y / h
    img = np.zeros((h, w, 3)) + np.array([12, 20, 44])
    for cx, cy, r, c, a in ((.05, .02, .55, (38, 104, 190), .85), (1.0, .18, .55, (106, 62, 178), .8), (.1, .52, .5, (14, 128, 132), .75),
                            (.95, .62, .5, (196, 74, 108), .6), (.35, 1.0, .55, (36, 72, 168), .85), (1.0, 1.02, .4, (224, 124, 66), .5)):
        k = (a * np.exp(-(((x - cx) ** 2 + ((y - cy) * 1.25) ** 2) / (r * r)) * 2.2))[..., None]
        img = img * (1 - k) + np.array(c) * k
    img = img * .74 + np.random.default_rng(1).normal(0, 1.2, img.shape)  # fine grain hides colour bands
    Image.fromarray(img.clip(0, 255).astype("uint8")).save(out("drawable-nodpi", "bg.jpg"), quality=92)


def rounded(n, r):
    m = Image.new("L", (n, n), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, n - 1, n - 1), r, fill=255)
    return m


def ramp(n, top, bottom):
    t = np.linspace(0, 1, n)[:, None, None]
    return Image.fromarray(np.broadcast_to(np.array(top) * (1 - t) + np.array(bottom) * t, (n, n, 4)).round().astype("uint8").copy(), "RGBA")


def glass(name, r, top, bottom, rim=(150, 26, 80), edge=1.4):
    """A stretchable panel: tinted fill, and a rim that is bright at the top, faint at the sides, softer below."""
    n = 2 * r + 6
    big = n * S
    outer = rounded(big, r * S)
    k = round(edge * S)
    inner = Image.new("L", (big, big), 0)
    inner.paste(rounded(big - 2 * k, r * S - k), (k, k))
    line = ImageChops.subtract(outer, inner)
    t = np.linspace(0, 1, big)
    a = np.interp(t, [0, .35, .7, 1], [rim[0], rim[1], rim[1], rim[2]])[:, None] * np.ones((1, big)) / 255
    light = Image.fromarray((np.asarray(line) * a).astype("uint8"))
    im = ramp(big, top, bottom)
    im.putalpha(ImageChops.multiply(im.getchannel("A"), outer))
    im = Image.alpha_composite(im, Image.merge("RGBA", [Image.new("L", (big, big), 255)] * 3 + [light])).resize((n, n), Image.LANCZOS)
    p = Image.new("RGBA", (n + 2, n + 2), (0, 0, 0, 0))
    p.paste(im, (1, 1))
    d = ImageDraw.Draw(p)
    black = (0, 0, 0, 255)
    d.line((1 + r, 0, n - r, 0), black)          # what stretches
    d.line((0, 1 + r, 0, n - r), black)
    d.line((1, n + 1, n, n + 1), black)          # the content area is everything, so views keep their own padding
    d.line((n + 1, 1, n + 1, n), black)
    p.save(out("drawable-tvdpi", name + ".9.png"))


def pressable(name, r, a, b, rim=(150, 26, 80)):
    """The panel and its pressed state, which lights up."""
    def lit(c):
        return tuple(min(255, v + 34) for v in c[:3]) + (min(255, c[3] + 60),)
    glass(name + "_up", r, a, b, rim)
    glass(name + "_down", r, lit(a), lit(b), (210, 70, 130))
    out("drawable", name + ".xml").write_text(f'<selector xmlns:android="http://schemas.android.com/apk/res/android"><item android:state_pressed="true" android:drawable="@drawable/{name}_down"/><item android:drawable="@drawable/{name}_up"/></selector>')


N = 512


def tile(top, bottom):
    """An app icon's rounded tile with a light rim."""
    m = Image.new("L", (N, N), 0)
    t = np.linspace(0, 2 * math.pi, 720)
    e = 2 / 5  # a superellipse: softer corners than a plain rounded square
    pts = [(N / 2 + (N / 2 - 4) * math.copysign(abs(math.cos(a)) ** e, math.cos(a)), N / 2 + (N / 2 - 4) * math.copysign(abs(math.sin(a)) ** e, math.sin(a))) for a in t]
    ImageDraw.Draw(m).polygon(pts, fill=255)
    im = ramp(N, (*top, 255), (*bottom, 255))
    im.putalpha(m)
    line = ImageChops.subtract(m, m.filter(ImageFilter.MinFilter(9)))
    fade = np.interp(np.linspace(0, 1, N), [0, .3, .75, 1], [.75, .12, .1, .35])[:, None]
    return Image.alpha_composite(im, Image.merge("RGBA", [Image.new("L", (N, N), 255)] * 3 + [Image.fromarray((np.asarray(line) * fade).astype("uint8"))]))


def save(im, name, size=128):
    im.resize((size, size), Image.LANCZOS).save(out("drawable-xhdpi", name + ".png"))


def icons():
    W = (255, 255, 255, 255)

    def draw(name, a, b, f):
        im = tile(a, b)
        layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        f(ImageDraw.Draw(layer), layer)
        shade = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        shade.putalpha(layer.getchannel("A").filter(ImageFilter.GaussianBlur(9)).point(lambda v: v * 45 // 255))
        im = Image.alpha_composite(im, ImageChops.offset(shade, 0, 7))
        save(Image.alpha_composite(im, layer), name)

    def agents(d, _):
        d.line((138, 172, 226, 256, 138, 340), fill=W, width=40, joint="curve")
        for p in ((138, 172), (138, 340)):
            d.ellipse((p[0] - 20, p[1] - 20, p[0] + 20, p[1] + 20), fill=W)
        d.rounded_rectangle((258, 322, 384, 360), 19, fill=W)

    def files(d, _):
        d.rounded_rectangle((104, 138, 268, 260), 30, fill=(255, 255, 255, 190))
        d.rounded_rectangle((104, 176, 408, 376), 34, fill=W)

    def music(d, _):
        d.ellipse((128, 128, 384, 384), outline=W, width=26)
        d.polygon([(222, 192), (222, 320), (330, 256)], fill=W)

    def apps(d, _):
        for x in (134, 274):
            for y in (134, 274):
                d.rounded_rectangle((x, y, x + 104, y + 104), 30, fill=W)

    def web(d, _):
        d.ellipse((108, 108, 404, 404), outline=W, width=24)
        d.ellipse((190, 108, 322, 404), outline=W, width=20)
        d.line((112, 256, 400, 256), fill=W, width=20)

    def photos(d, _):
        d.rounded_rectangle((92, 124, 420, 388), 44, fill=W)
        d.ellipse((296, 164, 356, 224), fill=(255, 186, 60, 255))
        d.polygon([(124, 356), (212, 222), (300, 356)], fill=(38, 166, 154, 255))
        d.polygon([(236, 356), (310, 262), (388, 356)], fill=(20, 124, 128, 255))

    def system(d, _):
        for k, (c, a) in enumerate((((255, 138, 117, 255), 280), ((255, 197, 107, 255), 220), ((127, 216, 176, 255), 160))):
            m = 104 + k * 50
            d.arc((m, m, N - m, N - m), 0, 360, fill=(255, 255, 255, 46), width=32)
            d.arc((m, m, N - m, N - m), -90, -90 + a, fill=c, width=32)

    def camera(d, _):
        d.rounded_rectangle((192, 130, 320, 220), 28, fill=W)
        d.rounded_rectangle((94, 168, 418, 382), 46, fill=W)
        d.ellipse((186, 204, 326, 344), fill=(70, 78, 92, 255))
        d.ellipse((214, 232, 298, 316), fill=(150, 170, 200, 255))

    def clock(d, _):
        d.ellipse((92, 92, 420, 420), fill=W)
        for i in range(12):
            a = math.radians(i * 30)
            d.line([(256 + r * math.sin(a), 256 - r * math.cos(a)) for r in (126, 146)], fill=(90, 90, 96, 255), width=10)
        d.line((256, 256, 256, 156), fill=(20, 20, 24, 255), width=18)
        d.line((256, 256, 326, 296), fill=(20, 20, 24, 255), width=18)
        d.line((256, 284, 256, 134), fill=(255, 149, 0, 255), width=8)
        d.ellipse((242, 242, 270, 270), fill=(255, 149, 0, 255))

    def settings(d, layer):
        for i in range(10):
            p = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            ImageDraw.Draw(p).rounded_rectangle((230, 92, 282, 190), 16, fill=W)
            layer.alpha_composite(p.rotate(36 * i, center=(256, 256), resample=Image.BICUBIC))
        d.ellipse((138, 138, 374, 374), fill=W)
        d.ellipse((200, 200, 312, 312), fill=(112, 118, 130, 255))

    def calculator(d, _):
        d.rounded_rectangle((144, 100, 368, 412), 40, fill=W)
        d.rounded_rectangle((176, 134, 336, 194), 14, fill=(255, 149, 0, 255))
        for x in (176, 234, 292):
            for y in (222, 280, 338):
                d.rounded_rectangle((x, y, x + 44, y + 42), 12, fill=(96, 102, 114, 255))

    def contacts(d, _):
        d.ellipse((190, 114, 322, 246), fill=W)
        d.pieslice((126, 268, 386, 528), 180, 360, fill=W)

    def notes(d, _):
        d.rounded_rectangle((132, 100, 380, 412), 34, fill=W)
        for y, x in ((178, 336), (244, 336), (310, 270)):
            d.line((176, y, x, y), fill=(232, 150, 20, 255), width=20)

    def messages(d, _):
        d.rounded_rectangle((96, 126, 416, 344), 84, fill=W)
        d.polygon([(158, 318), (150, 408), (250, 336)], fill=W)

    def phone(d, _):
        d.line((178, 168, 196, 250, 262, 316, 344, 334), fill=W, width=56, joint="curve")
        d.line((166, 146, 190, 208), fill=W, width=84)
        d.line((304, 322, 366, 346), fill=W, width=84)

    draw("ic_calculator", (120, 126, 138), (62, 66, 78), calculator)
    draw("ic_contacts", (255, 170, 90), (240, 118, 40), contacts)
    draw("ic_notes", (255, 214, 90), (246, 168, 24), notes)
    draw("ic_messages", (110, 226, 130), (34, 178, 74), messages)
    draw("ic_phone", (90, 214, 120), (24, 158, 70), phone)
    draw("ic_agents", (70, 200, 150), (16, 122, 96), agents)
    draw("ic_files", (92, 180, 255), (18, 104, 232), files)
    draw("ic_music", (255, 98, 120), (228, 28, 62), music)
    draw("ic_app", (118, 130, 236), (72, 62, 190), apps)
    draw("ic_web", (90, 200, 250), (10, 110, 230), web)
    draw("ic_photos", (255, 176, 92), (240, 106, 92), photos)
    draw("ic_system", (52, 58, 78), (24, 28, 42), system)
    draw("ic_camera", (142, 148, 160), (74, 80, 92), camera)
    draw("ic_clock", (52, 54, 62), (18, 18, 22), clock)
    draw("ic_settings", (164, 170, 182), (98, 104, 116), settings)

    def glyph(name, f, size=96):
        im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        f(ImageDraw.Draw(im))
        save(im, name, size)

    def disc(d):  # a clear glass circle
        d.ellipse((6, 6, 506, 506), fill=(255, 255, 255, 46), outline=(255, 255, 255, 120), width=8)

    def lock(d):
        disc(d)
        d.arc((190, 128, 322, 268), 180, 360, fill=W, width=30)
        d.line((205, 196, 205, 260), fill=W, width=30)
        d.line((307, 196, 307, 260), fill=W, width=30)
        d.rounded_rectangle((160, 236, 352, 380), 34, fill=W)

    def dot(d):
        d.ellipse((6, 6, 506, 506), fill=(20, 24, 40, 170), outline=(255, 255, 255, 130), width=10)
        d.ellipse((116, 116, 396, 396), fill=(255, 255, 255, 110))
        d.ellipse((166, 166, 346, 346), fill=(255, 255, 255, 235))

    glyph("ic_lock", lock, 144)
    glyph("ic_dot", dot, 128)
    glyph("ic_play", lambda d: d.polygon([(150, 96), (150, 416), (412, 256)], fill=W))
    glyph("ic_pause", lambda d: [d.rounded_rectangle((x, 108, x + 80, 404), 24, fill=W) for x in (146, 286)])
    glyph("ic_next", lambda d: [d.polygon([(x, 136), (x, 376), (x + 170, 256)], fill=W) for x in (86, 250)])
    glyph("ic_prev", lambda d: [d.polygon([(x, 136), (x, 376), (x - 170, 256)], fill=W) for x in (426, 262)])


wallpaper()
pressable("card", 40, (255, 255, 255, 44), (255, 255, 255, 22))
pressable("card_hot", 40, (255, 96, 90, 205), (190, 40, 58, 205))
pressable("btn", 22, (255, 255, 255, 52), (255, 255, 255, 30))
pressable("go", 22, (52, 199, 120, 235), (30, 158, 92, 235))
pressable("no", 22, (255, 92, 88, 235), (214, 52, 56, 235))
glass("sheet", 40, (46, 52, 80, 247), (24, 28, 48, 247))  # nearly solid: for panels over other apps and other home screens
glass("dock", 52, (255, 255, 255, 50), (255, 255, 255, 28))
glass("row", 22, (0, 0, 0, 44), (0, 0, 0, 30), (26, 10, 34))
glass("chip", 19, (255, 255, 255, 58), (255, 255, 255, 40))
icons()
