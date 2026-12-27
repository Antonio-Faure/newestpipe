#!/usr/bin/env python3
"""Generate NewestPipe branding assets.

Usage: python3 scripts/generate_branding.py
Requires Pillow. Uses the classic NewPipe play mark with the NewestPipe blue palette.
"""
import os
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

# NewestPipe brand blue, matching light_youtube_primary_color / Material primary.
BLUE = (14, 116, 144, 255)
WHITE = (255, 255, 255, 255)
WORDMARK = (238, 238, 238, 255)

# Classic NewPipe play-mark polygon (470x464 design space, straight-line vector version).
TRI_POINTS = [
    (144.1, 388.93),
    (191.69, 358.59),
    (192.69, 157.51),
    (315.15, 230.22),
    (226.54, 281.32),
    (226.54, 339.8),
    (410.63, 230.22),
    (143.85, 73.44),
]


def font(size, bold=True):
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
    ]
    for path in candidates:
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def draw_triangle(img, scale, dx, dy, color=WHITE):
    draw = ImageDraw.Draw(img)
    points = [(dx + x * scale, dy + y * scale) for x, y in TRI_POINTS]
    draw.polygon(points, fill=color)


def make_icon(size):
    """Legacy launcher icon: blue circle with the classic white play mark."""
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    k = ss / 256.0
    cx, cy, radius = 127.5 * k, 128.0 * k, 118.0 * k
    ImageDraw.Draw(img).ellipse(
        (cx - radius, cy - radius, cx + radius, cy + radius),
        fill=BLUE,
    )
    # Triangle placement matches the classic NewPipe launcher icon (256px design).
    draw_triangle(img, 0.4873 * k, 12.92 * k, 14.21 * k)
    return img.resize((size, size), Image.LANCZOS)


def make_foreground(size):
    """Adaptive icon foreground: classic white play mark on transparent canvas."""
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    k = ss / 432.0
    draw_triangle(img, 0.596 * k, 75.27 * k, 76.23 * k)
    return img.resize((size, size), Image.LANCZOS)


def make_monochrome(size):
    """Notification / monochrome icon: classic white play mark."""
    ss = max(size * 8, 256)
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    k = ss / 96.0
    draw_triangle(img, 0.239 * k, -11.40 * k, -7.55 * k)
    return img.resize((size, size), Image.LANCZOS)


def make_tv_banner():
    width, height = 640, 360
    img = Image.new("RGBA", (width, height), BLUE)
    # Same layout as assets/android-tv-banner.svg, recolored to NewestPipe blue.
    scale = 0.2086 * (width / 320.0)
    draw_triangle(img, scale, 18.84 * (width / 320.0), 41.77 * (height / 180.0))
    draw = ImageDraw.Draw(img)
    text = "NewestPipe"
    x_text = int(116 * (width / 320.0))
    max_text_width = width - x_text - int(14 * (width / 320.0))
    font_size = int(34 * (height / 180.0))
    while font_size > 8:
        title_font = font(font_size, bold=True)
        bbox = draw.textbbox((0, 0), text, font=title_font)
        if bbox[2] - bbox[0] <= max_text_width:
            break
        font_size -= 1
    bbox = draw.textbbox((0, 0), text, font=title_font)
    text_height = bbox[3] - bbox[1]
    y_text = int((height - text_height) / 2 - bbox[1])
    draw.text((x_text, y_text), text, font=title_font, fill=WORDMARK)
    return img.resize((320, 180), Image.LANCZOS)


def main():
    make_icon(512).save(ROOT / "assets/newestpipe_icon.png")
    make_tv_banner().save(ROOT / "assets/newestpipe_tv_banner.png")

    launcher = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    foreground = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
    for density, size in launcher.items():
        make_icon(size).save(RES / f"mipmap-{density}/ic_launcher.png")
    for density, size in foreground.items():
        make_foreground(size).save(RES / f"mipmap-{density}/ic_launcher_foreground.png")
    make_tv_banner().save(RES / "mipmap-xhdpi/newpipe_tv_banner.png")

    mono = {"mdpi": 24, "hdpi": 36, "xhdpi": 48, "xxhdpi": 72, "xxxhdpi": 96}
    for density, size in mono.items():
        make_monochrome(size).save(RES / f"drawable-{density}/ic_newpipe_triangle_white.png")

    make_icon(192).save(ROOT / "fastlane/metadata/android/en-US/images/icon.png")
    print("NewestPipe blue classic branding assets generated")


if __name__ == "__main__":
    main()
