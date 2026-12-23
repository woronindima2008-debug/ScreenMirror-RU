#!/usr/bin/env python3
"""Generate crisp, native-resolution cosmic artwork for the phone and Android TV apps.

The old version enlarged small crops from the UI mockup. This version creates a
fresh 1920x1080 deep-space background procedurally, so no low-resolution mockup
pixels are stretched across the TV screen.
"""
from pathlib import Path
import math
import random
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter

if len(sys.argv) != 4:
    raise SystemExit("usage: generate_cosmic_reference_art.py INPUT_IMAGE OUTPUT_DIR MODULE")
reference_path, output_path, module = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
if module not in {"sender", "receiver"}:
    raise SystemExit("module must be sender or receiver")
if not reference_path.is_file():
    raise SystemExit(f"Approved menu reference image is missing: {reference_path}")
out = output_path
out.mkdir(parents=True, exist_ok=True)

W, H = 1920, 1080
random.seed(20261223)

# Deep navy vertical gradient with a subtle blue lift through the centre.
base = Image.new("RGB", (W, H))
draw = ImageDraw.Draw(base)
stops = [(0.0, (2, 7, 19)), (0.42, (5, 18, 43)), (0.72, (4, 14, 35)), (1.0, (2, 6, 18))]
for y in range(H):
    t = y / (H - 1)
    for i in range(len(stops) - 1):
        if stops[i][0] <= t <= stops[i + 1][0]:
            p = (t - stops[i][0]) / (stops[i + 1][0] - stops[i][0])
            c = tuple(round(stops[i][1][k] * (1-p) + stops[i+1][1][k] * p) for k in range(3))
            draw.line((0, y, W, y), fill=c)
            break

# Broad, soft nebula clouds: layered radial glows with no hard edges.
def glow(cx, cy, rx, ry, color, alpha):
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    ld.ellipse((cx-rx, cy-ry, cx+rx, cy+ry), fill=(*color, alpha))
    layer = layer.filter(ImageFilter.GaussianBlur(max(rx, ry) * 0.42))
    return layer

canvas = base.convert("RGBA")
for spec in [
    (520, 390, 600, 300, (13, 74, 145), 58),
    (1450, 240, 560, 310, (17, 83, 158), 54),
    (1120, 760, 760, 250, (9, 55, 116), 48),
    (300, 900, 520, 230, (8, 42, 94), 42),
    (960, 470, 300, 190, (24, 117, 180), 24),
    (1660, 760, 360, 220, (22, 75, 145), 30),
]:
    canvas = Image.alpha_composite(canvas, glow(*spec))

# Fine cloud texture, blended gently into the nebula so the artwork stays calm behind UI.
noise = Image.effect_noise((480, 270), 88).resize((W, H), Image.Resampling.BICUBIC)
noise = noise.filter(ImageFilter.GaussianBlur(10))
mask = noise.point(lambda v: max(0, min(34, int((v - 118) * 0.42))))
cloud = Image.new("RGBA", (W, H), (40, 133, 205, 0))
cloud.putalpha(mask)
canvas = Image.alpha_composite(canvas, cloud)

# Fine blue haze streaks.
streaks = Image.new("RGBA", (W, H), (0, 0, 0, 0))
sd = ImageDraw.Draw(streaks)
for i in range(18):
    y = random.randint(120, 1000)
    x1 = random.randint(-300, 800)
    x2 = random.randint(1000, 2200)
    sd.line((x1, y, x2, y-random.randint(50, 180)), fill=(48, 135, 205, random.randint(7, 18)), width=random.randint(2, 8))
streaks = streaks.filter(ImageFilter.GaussianBlur(26))
canvas = Image.alpha_composite(canvas, streaks)

# Stars are rendered at native resolution, with a few subtle six-point glints.
stars = Image.new("RGBA", (W, H), (0, 0, 0, 0))
sd = ImageDraw.Draw(stars)
for _ in range(620):
    x, y = random.randrange(W), random.randrange(H)
    r = random.choices([1, 2, 3], [0.72, 0.24, 0.04])[0]
    a = random.randint(75, 205)
    col = random.choice([(207, 235, 255, a), (132, 205, 255, a), (230, 248, 255, a)])
    sd.ellipse((x-r, y-r, x+r, y+r), fill=col)
for x, y in [(260, 210), (1510, 170), (1680, 610), (690, 830), (1040, 310), (410, 680)]:
    sd.line((x-8, y, x+8, y), fill=(220, 246, 255, 155), width=2)
    sd.line((x, y-8, x, y+8), fill=(220, 246, 255, 155), width=2)
    sd.ellipse((x-2, y-2, x+2, y+2), fill=(255, 255, 255, 220))
canvas = Image.alpha_composite(canvas, stars)
background = canvas.convert("RGB")
background.save(out / "cosmic_photo_background.png", format="PNG", optimize=True)

background.save(out / "connection_photo_background.png", format="PNG", optimize=True)

# Preserve the exact approved astronaut artwork from the supplied menu reference.
# Only its pixel dimensions change; the phone launcher icon composition stays identical.
approved_mark = Image.open(reference_path).convert("RGBA").crop((96, 66, 286, 256))
astronaut_art = approved_mark.resize((768, 768), Image.Resampling.LANCZOS)
astronaut_art.save(out / "launcher_icon_art.png", format="PNG", optimize=True)
astronaut_art.save(out / "tv_banner_art.png", format="PNG", optimize=True)

if module == "receiver":
    background.resize((1280, 720), Image.Resampling.LANCZOS).save(out / "tv_banner_background.png", format="PNG", optimize=True)

    # Reuse the app's approved astronaut mark, but render it sharply at banner size.
    try:
        font_bold = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
        top_font = ImageFont.truetype(font_bold, 168)
        bottom_font = ImageFont.truetype(font_bold, 132)
    except OSError:
        top_font = ImageFont.load_default()
        bottom_font = ImageFont.load_default()

    wordmark = Image.new("RGBA", (1280, 720), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wordmark)
    # Reserve the left third for the astronaut and centre the two-line title in the remaining area.
    area_left, area_right = 330, 1180
    for text, y, font in [("Dmitry", 215, top_font), ("Translation", 365, bottom_font)]:
        bbox = wd.textbbox((0, 0), text, font=font, stroke_width=1)
        text_width = bbox[2] - bbox[0]
        x = area_left + (area_right - area_left - text_width) / 2
        wd.text((x+4, y+5), text, font=font, fill=(35, 177, 235, 100), stroke_width=3, stroke_fill=(35, 177, 235, 95))
        wd.text((x, y), text, font=font, fill=(232, 249, 255, 255), stroke_width=1, stroke_fill=(103, 207, 255, 255))
    # Small restrained frost highlights, not a texture that obscures the lettering.
    for x in range(370, 1180, 44):
        wd.line((x, 205, x+3, 199), fill=(255, 255, 255, 110), width=2)
    wordmark.save(out / "tv_banner_wordmark_art.png", format="PNG", optimize=True)

print(f"Generated native-resolution cosmic artwork for {module} in {out}")
