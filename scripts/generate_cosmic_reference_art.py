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

# Use the actual astronaut/planet artwork from the approved mockup. The previous
# procedural star field looked like a snow texture and omitted the astronaut.
reference = Image.open(reference_path).convert("RGB")
cosmic_crop = reference.crop((18, 431, 453, 705))
connection_crop = reference.crop((18, 756, 453, 1005))
if cosmic_crop.width < 300 or connection_crop.width < 300:
    raise SystemExit("Approved cosmic background crop is outside the reference image")

# Keep the composition from the approved mockup and render it at native app
# resource dimensions. This is a deliberate resample of the approved artwork,
# not a newly invented star/snow background.
background = cosmic_crop.resize((W, H), Image.Resampling.LANCZOS)
background.save(out / "cosmic_photo_background.png", format="PNG", optimize=True)
connection_background = connection_crop.resize((W, H), Image.Resampling.LANCZOS)
connection_background.save(out / "connection_photo_background.png", format="PNG", optimize=True)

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
