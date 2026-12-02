"""Draws the app icon (a peeling sticker with a sparkle on a purple gradient).

Run:  python3 design/make_icons.py
It writes icon files for the iPhone app, the Android app and the store listings.
"""
import math
import os
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TOP = (139, 92, 246)      # violet
BOTTOM = (236, 72, 153)   # pink


def gradient(size):
    img = Image.new("RGB", (size, size))
    px = img.load()
    for y in range(size):
        for x in range(size):
            t = (x + y) / (2 * (size - 1))
            px[x, y] = tuple(int(TOP[i] + (BOTTOM[i] - TOP[i]) * t) for i in range(3))
    return img


def sparkle(draw, cx, cy, r, fill):
    pts = []
    for i in range(8):
        ang = math.pi / 4 * i - math.pi / 2
        rad = r if i % 2 == 0 else r * 0.28
        pts.append((cx + rad * math.cos(ang), cy + rad * math.sin(ang)))
    draw.polygon(pts, fill=fill)


def foreground(size, scale=1.0):
    """The sticker drawing on a transparent background."""
    s = size * 4  # draw big, then shrink for smooth edges
    layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    c = s / 2
    half = s * 0.30 * scale
    corner = s * 0.09 * scale
    fold = s * 0.17 * scale
    x0, y0, x1, y1 = c - half, c - half, c + half, c + half

    shadow = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle((x0, y0 + s * 0.02, x1, y1 + s * 0.02), corner, fill=(60, 0, 80, 110))
    layer = Image.alpha_composite(layer, shadow.filter(ImageFilter.GaussianBlur(s * 0.02)))
    d = ImageDraw.Draw(layer)

    # White sticker with the bottom-right corner cut off
    d.rounded_rectangle((x0, y0, x1, y1), corner, fill=(255, 255, 255, 255))
    d.polygon([(x1 - fold, y1 + 2), (x1 + 2, y1 + 2), (x1 + 2, y1 - fold)], fill=(0, 0, 0, 0))
    # The peeled-up flap
    d.polygon([(x1 - fold, y1), (x1, y1 - fold), (x1 - fold, y1 - fold)], fill=(221, 214, 254, 255))
    # Sparkles
    sparkle(d, c - half * 0.12, c - half * 0.12, half * 0.62, (168, 85, 247, 255))
    sparkle(d, c + half * 0.52, c - half * 0.55, half * 0.22, (236, 72, 153, 255))
    sparkle(d, c - half * 0.58, c + half * 0.52, half * 0.16, (236, 72, 153, 255))
    return layer.resize((size, size), Image.LANCZOS)


def full_icon(size, scale=1.0):
    base = gradient(size).convert("RGBA")
    return Image.alpha_composite(base, foreground(size, scale)).convert("RGB")


def save(img, *parts):
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)
    print("wrote", os.path.relpath(path, ROOT))


if __name__ == "__main__":
    # iPhone / iPad (App Store needs 1024x1024 with no transparency)
    save(full_icon(1024), "ios", "LiveStickerMaker", "Assets.xcassets", "AppIcon.appiconset", "AppIcon-1024.png")
    # Google Play store listing icon (512x512)
    save(full_icon(512), "design", "play-store-icon-512.png")
    # Android launcher icons (legacy square icons for older phones)
    for folder, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        save(full_icon(px), "android", "app", "src", "main", "res", f"mipmap-{folder}", "ic_launcher.png")
        # Adaptive icon foreground: 108dp canvas, art kept inside the middle 66dp
        fg_px = int(px * 108 / 48)
        save(foreground(fg_px, scale=0.62), "android", "app", "src", "main", "res", f"mipmap-{folder}", "ic_launcher_foreground.png")
