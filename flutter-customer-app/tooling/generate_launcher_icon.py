#!/usr/bin/env python3
"""Generate QORZ Android launcher artwork from the approved source logo."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "assets" / "qorz_uploaded_logo.png"
FOREGROUND = ROOT / "assets" / "qorz_launcher_foreground.png"
LEGACY = ROOT / "assets" / "qorz_launcher_icon.png"
SIZE = 1024

if not SOURCE.exists():
    raise SystemExit(f"Approved QORZ logo source not found: {SOURCE}")

src = Image.open(SOURCE).convert("RGBA")
rgb = np.asarray(src.convert("RGB"), dtype=np.uint8)
# Remove the white canvas while retaining the original logo colours and antialiased edges.
darkness = 255 - np.min(rgb, axis=2)
alpha = np.clip((darkness.astype(np.float32) - 3) * 1.15, 0, 255).astype(np.uint8)
alpha = Image.fromarray(alpha, "L").filter(ImageFilter.MedianFilter(3))
alpha = alpha.point(lambda p: 0 if p < 18 else p)
rgba = src.copy()
rgba.putalpha(alpha)
bbox = alpha.getbbox()
if not bbox:
    raise SystemExit("Could not detect the QORZ logo in the approved source image.")
logo = rgba.crop(bbox)

# Keep the entire wordmark inside the Android adaptive-icon 66% safe zone.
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

# Restrained glossy sweep beneath the wordmark; kept within the adaptive safe zone.
sweep = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
draw = ImageDraw.Draw(sweep)
draw.arc((215, 565, 809, 925), 198, 342, fill=(255, 190, 0, 165), width=24)
draw.arc((225, 590, 799, 935), 198, 342, fill=(255, 92, 0, 145), width=17)
draw.arc((240, 610, 784, 945), 198, 342, fill=(226, 35, 25, 115), width=10)
sweep = sweep.filter(ImageFilter.GaussianBlur(2))
foreground = Image.alpha_composite(foreground, sweep)
foreground.save(FOREGROUND, optimize=True)

# Legacy launcher icon for older Android launchers; Android applies its own device mask.
base = Image.new("RGBA", (SIZE, SIZE), "#FFFFFF")
gloss = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
gd = ImageDraw.Draw(gloss)
gd.arc((70, 28, 954, 410), 190, 350, fill=(255, 255, 255, 110), width=9)
gloss = gloss.filter(ImageFilter.GaussianBlur(3))
base = Image.alpha_composite(base, gloss)
base = Image.alpha_composite(base, foreground)
base.convert("RGB").save(LEGACY, optimize=True)

print(f"Generated {FOREGROUND.relative_to(ROOT)} and {LEGACY.relative_to(ROOT)}")
