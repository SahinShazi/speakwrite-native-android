#!/usr/bin/env python3
"""Generate welcome/intro illustrations (flat scenes composited with the app's own logo)."""
import math, random
from PIL import Image, ImageDraw, ImageFilter

OUT = "/data/user/0/ai.antigem/files/home/projects/speakwrite-native-java/res/drawable-nodpi"
LOGO = "/sdcard/Venter/HopWeb/Projects/Voice Writer/logo.png"
random.seed(7)

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

def vgrad(w, h, top, bottom):
    small = Image.new("RGB", (1, 48))
    px = small.load()
    for y in range(48): px[0, y] = lerp(top, bottom, y / 47)
    return small.resize((w, h), Image.BILINEAR).convert("RGBA")

def glow(base, cx, cy, r, color, alpha=60):
    ov = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color + (alpha,))
    ov = ov.filter(ImageFilter.GaussianBlur(r * 0.45))
    base.alpha_composite(ov)

def sparkle(draw, cx, cy, r, color):
    pts = []
    for i in range(8):
        ang = math.pi / 4 * i - math.pi / 2
        rr = r if i % 2 == 0 else r * 0.22
        pts.append((cx + rr * math.cos(ang), cy + rr * math.sin(ang)))
    draw.polygon(pts, fill=color)

def bubble(base, x, y, w, h, tail_x, alpha=225):
    ov = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    d.rounded_rectangle([x, y, x + w, y + h], radius=h * 0.32, fill=(255, 255, 255, alpha))
    d.polygon([(tail_x, y + h - 4), (tail_x + 36, y + h - 4), (tail_x + 6, y + h + 34)], fill=(255, 255, 255, alpha))
    for r_i, (lx, lw) in enumerate([(0.14, 0.72), (0.14, 0.5), (0.14, 0.62)]):
        ly = y + h * (0.30 + r_i * 0.22)
        d.rounded_rectangle([x + w * lx, ly, x + w * (lx + lw) * (1 if r_i < 2 else 0.8), ly + h * 0.10],
                            radius=6, fill=(99, 102, 241, 190))
    base.alpha_composite(ov)

def deco_circles(base, seed=3):
    rnd = random.Random(seed)
    ov = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    for _ in range(14):
        cx, cy = rnd.randrange(base.width), rnd.randrange(base.height)
        r = rnd.randrange(10, 42)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255, rnd.randrange(18, 54)))
    for _ in range(10):
        cx, cy = rnd.randrange(base.width), rnd.randrange(base.height)
        sparkle(d, cx, cy, rnd.randrange(14, 30), (255, 255, 255, rnd.randrange(120, 200)))
    base.alpha_composite(ov)

def paste_logo(base, cx, cy, height):
    im = Image.open(LOGO).convert("RGBA")
    bbox = im.getchannel("A").getbbox()
    im = im.crop(bbox)
    w = int(im.width * height / im.height)
    im = im.resize((w, height), Image.LANCZOS)
    base.paste(im, (int(cx - w / 2), int(cy - height / 2)), im)

INDIGO = (79, 70, 229); VIOLET = (147, 51, 234)

# ---------- welcome hero 1600x900 ----------
img = vgrad(1600, 900, INDIGO, VIOLET)
glow(img, 1250, 180, 380, (56, 189, 248), 70)
glow(img, 260, 760, 340, (236, 72, 153), 55)
ov = Image.new("RGBA", img.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
d.ellipse([-220, 560, 420, 1200], fill=(255, 255, 255, 26))
d.ellipse([1180, -260, 1720, 280], fill=(255, 255, 255, 30))
img.alpha_composite(ov)
d = ImageDraw.Draw(img)
bubble(img, 120, 150, 380, 115, 140)
bubble(img, 250, 330, 290, 95, 420, alpha=200)
paste_logo(img, 1030, 470, 680)
d = ImageDraw.Draw(img)
for (x, y, r, c) in [(560, 200, 30, (253, 224, 71, 230)), (700, 640, 22, (255, 255, 255, 200)),
                     (1420, 700, 28, (253, 224, 71, 220)), (480, 520, 16, (255, 255, 255, 170))]:
    sparkle(d, x, y, r, c)
deco_circles(img, 11)
img.convert("RGB").save(f"{OUT}/welcome_hero.png", optimize=True)

# ---------- intro: mic / steps 1200x1200 ----------
img = vgrad(1200, 1200, INDIGO, VIOLET)
glow(img, 600, 560, 460, (56, 189, 248), 65)
glow(img, 180, 1080, 320, (236, 72, 153), 50)
ov = Image.new("RGBA", img.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
for r, a in [(300, 200), (420, 150), (540, 100)]:
    d.arc([600 - r, 560 - r, 600 + r, 560 + r], start=300, end=420, fill=(125, 211, 252, a), width=22)
    d.arc([600 - r, 560 - r, 600 + r, 560 + r], start=120, end=240, fill=(253, 224, 71, a), width=22)
img.alpha_composite(ov)
d = ImageDraw.Draw(img)
d.rounded_rectangle([512, 250, 688, 610], radius=88, fill=(255, 255, 255, 255))
for gy in range(330, 520, 46):
    for gx in range(548, 665, 39):
        d.ellipse([gx - 9, gy - 9, gx + 9, gy + 9], fill=(99, 102, 241, 255))
d.arc([430, 380, 770, 720], start=0, end=180, fill=(255, 255, 255, 255), width=30)
d.line([600, 700, 600, 800], fill=(255, 255, 255, 255), width=30)
d.rounded_rectangle([470, 800, 730, 845], radius=22, fill=(255, 255, 255, 255))
bubble(img, 90, 170, 330, 105, 150, alpha=215)
bubble(img, 790, 200, 320, 100, 980, alpha=215)
sparkle(d, 300, 700, 34, (253, 224, 71, 235)); sparkle(d, 950, 760, 26, (255, 255, 255, 210))
deco_circles(img, 5)
img.convert("RGB").save(f"{OUT}/intro_steps.png", optimize=True)

# ---------- intro: AI refine 1200x1200 ----------
img = vgrad(1200, 1200, (99, 102, 241), (168, 85, 247))
glow(img, 880, 320, 380, (56, 189, 248), 60)
# messy paper (rotated layer)
paper = Image.new("RGBA", (440, 560), (0, 0, 0, 0)); pd = ImageDraw.Draw(paper)
pd.rounded_rectangle([6, 6, 434, 554], radius=34, fill=(248, 250, 252, 255))
rnd = random.Random(42)
for i in range(9):
    y0 = 80 + i * 52; pts = [(40 + j * 14, y0 + rnd.randrange(-9, 10)) for j in range(26)]
    pd.line(pts, fill=(100, 116, 139, 255), width=9)
paper = paper.rotate(-11, expand=True, resample=Image.BILINEAR)
img.alpha_composite(paper, (40, 330))
d = ImageDraw.Draw(img)
# clean paper
d.rounded_rectangle([610, 290, 1050, 850], radius=34, fill=(255, 255, 255, 255))
d.rounded_rectangle([650, 340, 930, 392], radius=26, fill=INDIGO + (255,))
for i, wf in enumerate([0.86, 0.95, 0.78, 0.9, 0.7, 0.88, 0.6]):
    y0 = 450 + i * 52
    d.rounded_rectangle([650, y0, 650 + 360 * wf, y0 + 26], radius=13, fill=(203, 213, 225, 255) if i % 2 else (148, 163, 184, 255))
# magic sparkle trail between papers
for (x, y, r) in [(520, 420, 26), (565, 540, 18), (540, 660, 22), (500, 770, 15)]:
    sparkle(d, x, y, r, (253, 224, 71, 240))
# check badge
d.ellipse([950, 230, 1080, 360], fill=(56, 189, 248, 255))
d.line([988, 296, 1012, 322, 1050, 268], fill=(255, 255, 255, 255), width=17)
deco_circles(img, 9)
img.convert("RGB").save(f"{OUT}/intro_ai.png", optimize=True)

# ---------- intro: API key 1200x1200 ----------
img = vgrad(1200, 1200, INDIGO, VIOLET)
glow(img, 520, 480, 430, (56, 189, 248), 60)
glow(img, 1020, 980, 300, (236, 72, 153), 50)
d = ImageDraw.Draw(img)
d.rounded_rectangle([400, 200, 760, 1000], radius=64, fill=(255, 255, 255, 255))
d.rounded_rectangle([432, 252, 728, 948], radius=44, fill=(49, 46, 129, 255))
d.rounded_rectangle([530, 278, 630, 304], radius=13, fill=(255, 255, 255, 120))
# golden key on screen
d.ellipse([500, 430, 660, 590], outline=(251, 191, 36, 255), width=34)
d.line([630, 560, 760, 690], fill=(251, 191, 36, 255), width=34)
d.line([700, 630, 760, 600], fill=(251, 191, 36, 255), width=28)
d.line([730, 660, 790, 630], fill=(251, 191, 36, 255), width=28)
for gx in range(480, 700, 44):
    d.ellipse([gx - 8, 800, gx + 8, 816], fill=(255, 255, 255, 110))
# shield badge overlapping phone
d.polygon([(912, 430), (1044, 482), (1044, 676), (912, 828), (780, 676), (780, 482)], fill=(56, 189, 248, 245))
d.line([848, 612, 896, 668, 982, 552], fill=(255, 255, 255, 255), width=26)
sparkle(d, 240, 300, 30, (253, 224, 71, 235)); sparkle(d, 180, 760, 22, (255, 255, 255, 210))
sparkle(d, 1020, 300, 24, (255, 255, 255, 200))
deco_circles(img, 13)
img.convert("RGB").save(f"{OUT}/intro_key.png", optimize=True)
print("art done")
