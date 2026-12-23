#!/usr/bin/env python3
"""Generate approved-reference artwork for the phone and Android TV variants."""
from pathlib import Path
import sys
from PIL import Image, ImageDraw, ImageFont

if len(sys.argv) != 4:
    raise SystemExit("usage: generate_cosmic_reference_art.py INPUT_IMAGE OUTPUT_DIR MODULE")
source_path, output_path, module = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
if module not in {"sender", "receiver"}:
    raise SystemExit("module must be sender or receiver")
if not source_path.is_file():
    raise SystemExit(f"Approved menu reference image is missing: {source_path}")
source = Image.open(source_path).convert("RGBA")
out = output_path
out.mkdir(parents=True, exist_ok=True)

def crop(name, x, y, width, height, output_size=None):
    if min(x, y, width, height) < 0 or x + width > source.width or y + height > source.height:
        raise ValueError(f"Crop for {name} is outside reference image ({source.width}x{source.height})")
    image = source.crop((x, y, x + width, y + height))
    if output_size:
        # Keep the approved composition but provide enough pixels for modern TV panels.
        image = image.resize(output_size, Image.Resampling.LANCZOS)
    image.save(out / name, format="PNG")

crop("cosmic_photo_background.png", 20, 434, 430, 268, (1720, 1072))
crop("connection_photo_background.png", 20, 756, 430, 248, (1720, 992))
crop("launcher_icon_art.png", 96, 66, 190, 190, (760, 760))
if module == "receiver":
    crop("tv_banner_art.png", 96, 66, 190, 190, (760, 760))
    source.crop((20, 447, 450, 689)).resize((1280, 720), Image.Resampling.LANCZOS).convert("RGB").save(out / "tv_banner_background.png")

    wordmark = Image.new("RGBA", (1280, 720), (0, 0, 0, 0))
    draw = ImageDraw.Draw(wordmark)
    font_path = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    font_top = ImageFont.truetype(font_path, 108)
    font_bottom = ImageFont.truetype(font_path, 84)
    # Subtle cyan shadow, icy gradient lettering, and frost highlights directly on glyph edges.
    for text, xy, font in (("Dmitry", (528, 212), font_top), ("Translation", (528, 364), font_bottom)):
        draw.text((xy[0] + 8, xy[1] + 8), text, font=font, fill=(56, 200, 255, 110), stroke_width=4, stroke_fill=(56, 200, 255, 100))
        mask = Image.new("L", wordmark.size, 0)
        ImageDraw.Draw(mask).text(xy, text, font=font, fill=255)
        bbox = mask.getbbox()
        if bbox:
            gradient = Image.new("RGBA", wordmark.size, (0, 0, 0, 0))
            px = gradient.load()
            for yy in range(bbox[1], bbox[3]):
                t = (yy - bbox[1]) / max(1, bbox[3] - bbox[1] - 1)
                color = (int(255 - 105*t), int(255 - 35*t), 255, 255)
                for xx in range(bbox[0], bbox[2]):
                    if mask.getpixel((xx, yy)):
                        px[xx, yy] = color
            wordmark.alpha_composite(gradient)
            # Tiny frost glints clipped to the lettering mask.
            frost = Image.new("RGBA", wordmark.size, (0, 0, 0, 0))
            fd = ImageDraw.Draw(frost)
            for xx in range(bbox[0] + 2, bbox[2] - 2, 10):
                fd.line((xx, bbox[1] + 2, xx + 2, bbox[1]), fill=(255, 255, 255, 235), width=1)
            frost.putalpha(Image.eval(frost.getchannel("A"), lambda a: a))
            wordmark.alpha_composite(frost)
    wordmark.save(out / "tv_banner_wordmark_art.png", format="PNG")
print(f"Generated approved-reference artwork for {module} in {out}")
