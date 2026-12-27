#!/usr/bin/env python3
"""Generate NewestPipe branding assets.

Usage: python3 scripts/generate_branding.py
Requires Pillow and numpy. Generates the icon, adaptive foreground, monochrome mark,
TV banner and fastlane icon. The SVG source lives in assets/newestpipe_logo.svg.
"""
import math
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

# Brand palette: aurora cyan -> blue -> violet with an amber download arrow.
NAVY = (11, 18, 32, 255)
AMBER_TOP = (253, 224, 71, 255)
AMBER_BOTTOM = (245, 158, 11, 255)
WHITE = (255, 255, 255, 255)

# Rounded play triangle in 512 design space.
A = (136.0, 128.0)
B = (136.0, 384.0)
C = (361.0, 256.0)
SIDE_AB = 256.0
SIDE_AC = math.hypot(C[0] - A[0], C[1] - A[1])
PERIMETER = SIDE_AB + 2 * SIDE_AC
INX = (A[0] * SIDE_AC + B[0] * SIDE_AC + C[0] * SIDE_AB) / PERIMETER
INY = 256.0
R_IN = (0.5 * SIDE_AB * (C[0] - A[0])) / (PERIMETER / 2)

# Composed glyph bounding box centre compensation (design units).
CENTER_SHIFT = (-13.0, 15.0)

CUT_CENTER = (334.0, 320.0)
CUT_RADIUS = 86.0
ARROW = [(323, 292), (345, 292), (345, 324), (371, 324), (334, 374), (297, 324), (323, 324)]


def font(size, bold=False):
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


def aurora(size):
    """Diagonal teal/blue/violet gradient with soft radial aurora blobs and a top gloss."""
    y, x = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)
    t = np.clip(x * 0.55 + y * 0.45, 0, 1)
    stops = [(0.0, (14, 116, 144)), (0.45, (37, 99, 235)), (1.0, (109, 40, 217))]
    rgb = np.zeros((size, size, 3), dtype=np.float32)
    for i in range(len(stops) - 1):
        t0, c0 = stops[i]
        t1, c1 = stops[i + 1]
        mask = (t >= t0) & (t <= t1)
        local = np.clip((t - t0) / (t1 - t0), 0, 1)
        for ch in range(3):
            rgb[..., ch] = np.where(mask, c0[ch] + (c1[ch] - c0[ch]) * local, rgb[..., ch])

    def blob(cx, cy, r, color, strength):
        dist = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / r
        weight = np.clip(1 - dist, 0, 1) ** 2 * strength
        for ch in range(3):
            rgb[..., ch] = rgb[..., ch] * (1 - weight) + color[ch] * weight

    blob(0.12, 0.05, 0.85, (34, 211, 238), 0.55)   # cyan top-left
    blob(0.95, 0.95, 0.85, (139, 92, 246), 0.55)   # violet bottom-right
    blob(0.80, 0.15, 0.55, (59, 130, 246), 0.35)
    blob(0.15, 0.95, 0.55, (14, 165, 233), 0.25)

    gloss = np.clip(1 - (y * 2.2), 0, 1)[..., None] * 0.08
    rgb = rgb * (1 - gloss) + 255 * gloss
    out = np.zeros((size, size, 4), dtype=np.uint8)
    out[..., :3] = np.clip(rgb, 0, 255).astype(np.uint8)
    out[..., 3] = 255
    return Image.fromarray(out, "RGBA")


def rounded_bg(size, radius):
    img = aurora(size)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1), radius=radius, fill=255)
    img.putalpha(mask)
    return img


def rounded_triangle(size, scale, cx, cy, color, offset=(0.0, 0.0), radius=22.0):
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    k = (R_IN - radius) / R_IN

    def pt(p):
        inner_x = INX + k * (p[0] - INX)
        inner_y = INY + k * (p[1] - INY)
        return (
            cx + (inner_x - 256.0) * scale + offset[0],
            cy + (inner_y - 256.0) * scale + offset[1],
        )

    inner = [pt(A), pt(B), pt(C)]
    draw.polygon(inner, fill=color)
    width = max(1, int(round(2 * radius * scale)))
    draw.line([inner[2], inner[0], inner[1], inner[2], inner[0]], fill=color, width=width, joint="curve")
    return layer


def draw_symbol(img, scale, cx, cy, mono=False):
    """Draw the NewestPipe glyph (stacked play layers + download arrow cut-out)."""
    size = img.size[0]

    if mono:
        def p(x, y):
            return (cx + (x - 256.0) * scale, cy + (y - 256.0) * scale)

        tri = rounded_triangle(size, scale, cx, cy, WHITE)
        hole = Image.new("L", (size, size), 0)
        hx, hy = p(*CUT_CENTER)
        hr = CUT_RADIUS * scale
        ImageDraw.Draw(hole).ellipse((hx - hr, hy - hr, hx + hr, hy + hr), fill=255)
        alpha = Image.composite(Image.new("L", (size, size), 0), tri.getchannel("A"), hole)
        tri.putalpha(alpha)
        img.alpha_composite(tri)
        arrow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        ImageDraw.Draw(arrow).polygon([p(px, py) for px, py in ARROW], fill=WHITE)
        img.alpha_composite(arrow)
        return img

    cx += CENTER_SHIFT[0] * scale
    cy += CENTER_SHIFT[1] * scale

    def p(x, y, off=(0.0, 0.0)):
        return (cx + (x - 256.0) * scale + off[0], cy + (y - 256.0) * scale + off[1])

    glyph = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    # Back "fork" play layer, offset up-right and translucent.
    back = rounded_triangle(size, scale * 0.88, cx + 54 * scale, cy - 46 * scale, (255, 255, 255, 120))
    glyph.alpha_composite(back)

    # Soft shadow under the front play layer.
    shadow = rounded_triangle(size, scale, cx, cy, (5, 10, 24, 95), offset=(0, 8 * scale))
    if scale > 0.5:
        shadow = shadow.filter(ImageFilter.GaussianBlur(max(1, 10 * scale)))
    glyph.alpha_composite(shadow)

    glyph.alpha_composite(rounded_triangle(size, scale, cx, cy, WHITE))

    # Circular cut-out revealing the background around the amber download arrow.
    hole = Image.new("L", (size, size), 0)
    hx, hy = p(*CUT_CENTER)
    hr = CUT_RADIUS * scale
    ImageDraw.Draw(hole).ellipse((hx - hr, hy - hr, hx + hr, hy + hr), fill=255)
    alpha = Image.composite(Image.new("L", (size, size), 0), glyph.getchannel("A"), hole)
    glyph.putalpha(alpha)
    img.alpha_composite(glyph)

    # Amber gradient arrow with a subtle shadow.
    p0 = p(286, 284)
    p1 = p(378, 386)
    ax0, ay0 = int(round(p0[0])), int(round(p0[1]))
    ax1, ay1 = int(round(p1[0])), int(round(p1[1]))
    aw, ah = max(1, ax1 - ax0), max(1, ay1 - ay0)
    arrow_mask = Image.new("L", (aw, ah), 0)
    ImageDraw.Draw(arrow_mask).polygon(
        [(p(px, py)[0] - ax0, p(px, py)[1] - ay0) for px, py in ARROW],
        fill=255,
    )
    gradient = np.zeros((ah, aw, 4), dtype=np.uint8)
    for yy in range(ah):
        f = yy / max(1, ah - 1)
        gradient[yy, :, 0:3] = [int(AMBER_TOP[i] + (AMBER_BOTTOM[i] - AMBER_TOP[i]) * f) for i in range(3)]
        gradient[yy, :, 3] = 255
    arrow_shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    sh_mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(sh_mask).polygon([p(px, py, off=(0, 2 * scale)) for px, py in ARROW], fill=110)
    arrow_shadow.paste((5, 10, 24, 110), mask=sh_mask)
    img.alpha_composite(arrow_shadow)

    arrow_layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    arrow_layer.paste(Image.fromarray(gradient, "RGBA"), (ax0, ay0), arrow_mask)
    img.alpha_composite(arrow_layer)
    return img


def make_icon(size):
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    radius = int(116 * ss / 512)
    img.alpha_composite(rounded_bg(ss, radius))
    rim = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    ImageDraw.Draw(rim).rounded_rectangle(
        (2, 2, ss - 3, ss - 3), radius=radius, outline=(255, 255, 255, 45), width=max(1, ss // 256)
    )
    img.alpha_composite(rim)
    draw_symbol(img, ss / 512.0, ss / 2.0, ss / 2.0)
    return img.resize((size, size), Image.LANCZOS)


def make_foreground(size):
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    scale = (0.58 * ss) / 300.0
    draw_symbol(img, scale, ss / 2.0, ss / 2.0)
    return img.resize((size, size), Image.LANCZOS)


def make_monochrome(size):
    ss = max(size * 8, 256)
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    scale = (0.84 * ss) / 278.0
    draw_symbol(img, scale, ss / 2.0, ss / 2.0, mono=True)
    return img.resize((size, size), Image.LANCZOS)


def make_tv_banner():
    width, height = 640, 360
    background = aurora(1024).crop((0, 224, 1024, 800)).resize((width, height), Image.LANCZOS)
    img = background.copy()
    overlay = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    ImageDraw.Draw(overlay).rectangle((0, 0, width, height), fill=(11, 18, 32, 35))
    img.alpha_composite(overlay)

    draw_symbol(img, 0.50, 108, 180)

    draw = ImageDraw.Draw(img)
    title_font = font(56, bold=True)
    tagline_font = font(22, bold=False)
    fork_font = font(13, bold=True)

    x_text = 198
    newest = "Newest"
    pipe = "Pipe"
    draw.text((x_text, 92), newest, font=title_font, fill=WHITE)
    newest_width = draw.textlength(newest, font=title_font)
    draw.text((x_text + newest_width, 92), pipe, font=title_font, fill=AMBER_TOP)
    draw.text((x_text + 4, 170), "yt-dlp  ·  offline library", font=tagline_font, fill=(226, 232, 240, 255))

    # Small letter-spaced amber caption.
    caption = "FORK DE NEWPIPE"
    cx = x_text + 4
    for char in caption:
        draw.text((cx, 210), char, font=fork_font, fill=AMBER_TOP)
        cx += draw.textlength(char, font=fork_font) + 2.2
    draw.rounded_rectangle((x_text + 4, 238, x_text + 104, 244), radius=3, fill=AMBER_TOP)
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

    make_icon(512).resize((192, 192), Image.LANCZOS).save(
        ROOT / "fastlane/metadata/android/en-US/images/icon.png"
    )
    print("NewestPipe branding assets generated")


if __name__ == "__main__":
    main()
