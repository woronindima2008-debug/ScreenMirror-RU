#!/usr/bin/env python3
"""Generate app artwork from the astronaut and space scenes in the approved mockup.

The original approved compositions are retained for the phone and TV backgrounds,
then resampled to native app resource dimensions. The TV launcher wordmark receives
an independent high-contrast snow/ice treatment for legibility.
"""
from pathlib import Path
import math
import random
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageOps, ImageEnhance

if len(sys.argv) != 5:
    raise SystemExit("usage: generate_cosmic_reference_art.py MENU_REFERENCE BACKGROUND_PHOTO OUTPUT_DIR MODULE")
reference_path, background_path, output_path, module = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4]
if module not in {"sender", "receiver"}:
    raise SystemExit("module must be sender or receiver")
if not reference_path.is_file():
    raise SystemExit(f"Approved menu reference image is missing: {reference_path}")
if not background_path.is_file():
    raise SystemExit(f"Approved cosmic background photo is missing: {background_path}")
out = output_path
out.mkdir(parents=True, exist_ok=True)

W, H = 1920, 1080
random.seed(20261223)

# Use the user's uploaded full-resolution photograph for all app backgrounds.
# The new source is landscape: retain the astronaut in the phone's portrait crop
# while using the complete 16:9 composition for Android TV.
photo = Image.open(background_path).convert("RGB")
if min(photo.size) < 900:
    raise SystemExit(f"Approved background photo is unexpectedly small: {photo.size}")
if module == "sender":
    canvas_size = (1440, 2560)
else:
    canvas_size = (1920, 1080)

# Fill the canvas with a softly blurred, proportion-preserving crop, then place
# the complete original photograph on top using CONTAIN. This avoids stretching
# and keeps the full uploaded composition visible on both portrait and TV screens.
cover = ImageOps.fit(photo, canvas_size, method=Image.Resampling.LANCZOS)
background = cover.filter(ImageFilter.GaussianBlur(radius=28))
foreground = ImageOps.contain(photo, canvas_size, method=Image.Resampling.LANCZOS)
x = (canvas_size[0] - foreground.width) // 2
y = (canvas_size[1] - foreground.height) // 2
background.paste(foreground, (x, y))
background = background.filter(ImageFilter.UnsharpMask(radius=1.2, percent=105, threshold=3))
background.save(out / "cosmic_photo_background.png", format="PNG", optimize=True)

# A darker photographic variant keeps connection dialogs and QR content readable.
connection_background = ImageEnhance.Brightness(background).enhance(0.48)
connection_background = ImageEnhance.Color(connection_background).enhance(0.82)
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
        font_bold = None
        top_font = ImageFont.load_default()
        bottom_font = ImageFont.load_default()

    wordmark = Image.new("RGBA", (1280, 720), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wordmark)
    area_left, area_right = 330, 1180
    for label, y, preferred_size in [("Dmitry", 215, 150), ("Translation", 365, 112)]:
        size = preferred_size
        font = ImageFont.truetype(font_bold, size) if font_bold else ImageFont.load_default()
        bbox = wd.textbbox((0, 0), label, font=font)
        while bbox[2] - bbox[0] > area_right - area_left and size > 58:
            size -= 4
            font = ImageFont.truetype(font_bold, size) if font_bold else ImageFont.load_default()
            bbox = wd.textbbox((0, 0), label, font=font)
        text_width = bbox[2] - bbox[0]
        x = int(area_left + (area_right - area_left - text_width) / 2)

        # Deep outline and offset shadow keep the wordmark legible on bright nebula details.
        wd.text((x + 7, y + 9), label, font=font, fill=(0, 5, 16, 220),
                stroke_width=15, stroke_fill=(0, 5, 16, 235))
        wd.text((x, y), label, font=font, fill=(80, 190, 245, 255),
                stroke_width=11, stroke_fill=(32, 132, 205, 255))

        # Build the glyph fill from a snowy ice gradient, then clip real frost specks to the letters.
        mask = Image.new("L", (1280, 720), 0)
        md = ImageDraw.Draw(mask)
        md.text((x, y), label, font=font, fill=255)
        fill = Image.new("RGBA", (1280, 720), (0, 0, 0, 0))
        fd = ImageDraw.Draw(fill)
        top = max(0, y - 4)
        bottom = min(720, y + (bbox[3] - bbox[1]) + 12)
        for py in range(top, bottom):
            t = (py - top) / max(1, bottom - top - 1)
            col = (int(255 - 13*t), int(255 - 4*t), 255, 255)
            fd.line((x - 2, py, x + text_width + 2, py), fill=col)
        fill.putalpha(mask)
        wordmark.alpha_composite(fill)

        specks = Image.new("RGBA", (1280, 720), (0, 0, 0, 0))
        sd = ImageDraw.Draw(specks)
        for _ in range(max(240, text_width * 2)):
            px = random.randint(max(0, x), min(1279, x + text_width))
            py = random.randint(max(0, top), min(719, bottom))
            if mask.getpixel((px, py)) > 0:
                radius = random.choice((1, 1, 2))
                sd.ellipse((px-radius, py-radius, px+radius, py+radius),
                           fill=(255, 255, 255, random.randint(100, 235)))
        wordmark.alpha_composite(specks)

    # A few restrained icy glints sit on the letter surfaces, not over the background.
    for x, y in [(430, 250), (690, 278), (930, 405), (1100, 450), (590, 450)]:
        if 0 <= x < 1280 and 0 <= y < 720:
            wd.line((x-5, y, x+5, y), fill=(255, 255, 255, 220), width=2)
            wd.line((x, y-5, x, y+5), fill=(255, 255, 255, 220), width=2)
    wordmark.save(out / "tv_banner_wordmark_art.png", format="PNG", optimize=True)

print(f"Generated native-resolution cosmic artwork for {module} in {out}")
