#!/usr/bin/env python3
"""Generate QORZ Android launcher artwork from the approved source logo."""
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "assets" / "qorz_uploaded_logo.png"
FOREGROUND = ROOT / "assets" / "qorz_launcher_foreground.png"
LEGACY = ROOT / "assets" / "qorz_launcher_icon.png"
SIZE = 1024

if not SOURCE.exists():
    raise SystemExit(f"Approved QORZ logo source not found: {SOURCE}")

src = Image.open(SOURCE).convert("RGBA")
rgb = src.convert("RGB")
# Derive transparency from distance to white using Pillow only (no NumPy dependency).
white = Image.new("RGB", rgb.size, (255, 255, 255))
difference = ImageChops.difference(rgb, white)
mask = ImageOps.grayscale(difference).point(lambda p: 0 if p < 9 else min(255, int((p - 9) * 1.35)))
mask = mask.filter(ImageFilter.MedianFilter(3))
rgba = src.copy()
rgba.putalpha(mask)
bbox = mask.getbbox()
if not bbox:
    raise SystemExit("Could not detect the QORZ logo in the approved source image.")
logo = rgba.crop(bbox)

# Keep the entire wordmark inside Android's adaptive-icon safe zone.
target_width = 650
target_height = round(logo.height * target_width / logo.width)
logo = logo.resize((target_width, target_height), Image.Resampling.LANCZOS)

foreground = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
x = (SIZE - target_width) // 2
y = (SIZE - target_height) // 2 - 18
shadow = Image.new("RGBA", logo.size, (35, 22, 12, 0))
shadow.putalpha(logo.getchannel("A").filter(ImageFilter.GaussianBlur(13)).point(lambda p: int(p * 0.18)))
foreground.alpha_composite(shadow, (x + 2, y + 10))
foreground.alpha_composite(logo, (x, y))

# Subtle QORZ-colour glossy accent below the wordmark.
sweep = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
draw = ImageDraw.Draw(sweep)
draw.arc((215, 565, 809, 925), 198, 342, fill=(255, 190, 0, 165), width=24)
draw.arc((225, 590, 799, 935), 198, 342, fill=(255, 92, 0, 145), width=17)
draw.arc((240, 610, 784, 945), 198, 342, fill=(226, 35, 25, 115), width=10)
foreground = Image.alpha_composite(foreground, sweep.filter(ImageFilter.GaussianBlur(2)))
foreground.save(FOREGROUND, optimize=True)

# Opaque white legacy icon; Android applies the launcher mask on device.
base = Image.new("RGBA", (SIZE, SIZE), "#FFFFFF")
gloss = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
gd = ImageDraw.Draw(gloss)
gd.arc((70, 28, 954, 410), 190, 350, fill=(255, 255, 255, 110), width=9)
base = Image.alpha_composite(base, gloss.filter(ImageFilter.GaussianBlur(3)))
base = Image.alpha_composite(base, foreground)
base.convert("RGB").save(LEGACY, optimize=True)
print(f"Generated {FOREGROUND.relative_to(ROOT)} and {LEGACY.relative_to(ROOT)}")
