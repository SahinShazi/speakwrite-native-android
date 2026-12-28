#!/usr/bin/env python3
"""Build the SpeakWrite AI blog cover (1920x1080) from real app screenshots."""
import math
import os

from PIL import Image, ImageDraw, ImageFont

BASE = os.path.dirname(os.path.abspath(__file__))
FONT_DIR = os.path.join(BASE, "assets", "fonts")
SHOT_DIR = os.path.join(BASE, "docs", "screenshots")
OUT = os.path.join(SHOT_DIR, "speakwrite-blog-cover.jpg")
W, H = 1920, 1080


def font(name, size):
    return ImageFont.truetype(os.path.join(FONT_DIR, name), size)


def rounded_phone(src, box_w, box_h, top_frac=0.0, height_frac=1.0):
    """Crop a screenshot to a phone-shaped rounded card."""
    im = Image.open(src).convert("RGB")
    w, h = im.size
    y0 = int(h * top_frac)
    y1 = y0 + int(h * height_frac)
    im = im.crop((0, y0, w, y1))
    # centre-crop to phone aspect
    target = box_w / box_h
    cw, ch = im.size
    if cw / ch > target:
        nw = int(ch * target)
        x0 = (cw - nw) // 2
        im = im.crop((x0, 0, x0 + nw, ch))
    else:
        nh = int(cw / target)
        im = im.crop((0, 0, cw, nh))
    im = im.resize((box_w, box_h), Image.LANCZOS)
    mask = Image.new("L", (box_w, box_h), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, box_w, box_h], radius=42, fill=255)
    card = Image.new("RGBA", (box_w, box_h), (0, 0, 0, 0))
    card.paste(im, (0, 0), mask)
    return card


def shadowed(base, card, x, y):
    sh = Image.new("RGBA", base.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    bw, bh = card.size
    sd.rounded_rectangle([x, y + 14, x + bw, y + bh + 14], radius=42, fill=(20, 8, 60, 110))
    base.alpha_composite(sh.filter(_blur()), (0, 0))
    base.alpha_composite(card, (x, y))


def _blur():
    from PIL import ImageFilter
    return ImageFilter.GaussianBlur(18)


def sparkle(draw, cx, cy, r, fill):
    pts = []
    for i in range(8):
        ang = math.pi / 4 * i
        rad = r if i % 2 == 0 else r * 0.32
        pts.append((cx + rad * math.cos(ang), cy + rad * math.sin(ang)))
    draw.polygon(pts, fill=fill)


def pill(draw, x, y, text, fnt, fill=(255, 255, 255, 255), text_fill=(67, 56, 202, 255)):
    tw = draw.textlength(text, font=fnt)
    th = 54
    draw.rounded_rectangle([x, y, x + tw + 48, y + th], radius=th // 2, fill=fill)
    draw.text((x + 24, y + 9), text, font=fnt, fill=text_fill)
    return x + tw + 48 + 18


def main():
    # diagonal-feel vertical gradient bg
    top = (49, 46, 129)
    bottom = (124, 58, 237)
    grad = Image.new("RGB", (1, H))
    for yy in range(H):
        t = yy / H
        grad.putpixel((0, yy), tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    img = grad.resize((W, H)).convert("RGBA")

    deco = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    dd.ellipse([-260, 700, 420, 1380], fill=(255, 255, 255, 26))
    dd.ellipse([1480, -320, 2120, 320], fill=(96, 165, 250, 70))
    dd.ellipse([1560, 780, 1960, 1180], fill=(236, 72, 153, 45))
    for (sx, sy, sr, sa) in [(1080, 150, 16, 200), (1010, 920, 13, 170), (700, 120, 10, 150), (560, 960, 12, 150)]:
        sparkle(dd, sx, sy, sr, (255, 255, 255, sa))
    img.alpha_composite(deco)

    draw = ImageDraw.Draw(img)

    # phones (back: onboarding, front: voice home)
    back = rounded_phone(os.path.join(SHOT_DIR, "intro-onboarding.jpg"), 400, 830, top_frac=0.03, height_frac=0.52)
    front = rounded_phone(os.path.join(SHOT_DIR, "home-voice.jpg"), 470, 950, top_frac=0.035, height_frac=0.97)
    shadowed(img, back, 1450, 120)
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([1450, 120, 1850, 950], radius=42, outline=(255, 255, 255, 255), width=9)
    shadowed(img, front, 1080, 65)
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([1080, 65, 1550, 1015], radius=42, outline=(255, 255, 255, 255), width=11)

    # logo
    logo_path = os.path.join(BASE, "res", "drawable-nodpi", "logo.png")
    if os.path.exists(logo_path):
        logo = Image.open(logo_path).convert("RGBA")
        logo.thumbnail((120, 120), Image.LANCZOS)
        img.alpha_composite(logo, (90, 72))
    draw = ImageDraw.Draw(img)

    # kicker
    kf = font("HindSiliguri-Bold.ttf", 30)
    kx = 235
    draw.rounded_rectangle([kx, 92, kx + 560, 142], radius=25, outline=(255, 255, 255, 190), width=3)
    draw.text((kx + 26, 101), "FROM AN HTML PAGE TO A REAL APP", font=kf, fill=(255, 255, 255, 235))

    # title
    draw.text((86, 235), "SpeakWrite AI", font=font("HindSiliguri-Bold.ttf", 118), fill=(255, 255, 255, 255))
    draw.text((90, 385), "I turned a voice-writer web page\ninto a native Android app", font=font("HindSiliguri-SemiBold.ttf", 52), fill=(199, 210, 254, 255))
    draw.text((90, 525), "Live Bengali & English dictation, Gemini writing\ntools and a floating voice bubble — in pure Java.", font=font("HindSiliguri-Regular.ttf", 33), fill=(221, 214, 254, 255))

    pf = font("HindSiliguri-Bold.ttf", 31)
    x = pill(draw, 90, 650, "Zero WebView", pf)
    x = pill(draw, x, 650, "13 AI Modes", pf)
    x = pill(draw, x, 650, "Bengali + English", pf)
    pill(draw, 90, 725, "Firebase Sync", pf, fill=(49, 46, 129, 255), text_fill=(255, 255, 255, 255))

    draw.text((90, 980), "GitHub: SahinShazi/speakwrite-native-android", font=font("HindSiliguri-Regular.ttf", 29), fill=(199, 210, 254, 255))
    img.convert("RGB").save(OUT, quality=90)
    print("saved", OUT, img.size)


if __name__ == "__main__":
    main()
