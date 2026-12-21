#!/usr/bin/env python3
"""Use the approved glossy QORZ artwork unchanged for Flutter Android launchers."""
from base64 import b64decode
from io import BytesIO
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "assets" / "qorz_customer_glossy_icon.webp.b64"
FOREGROUND = ROOT / "assets" / "qorz_launcher_foreground.png"
LEGACY = ROOT / "assets" / "qorz_launcher_icon.png"

if not SOURCE.exists():
    raise SystemExit(f"Approved glossy QORZ icon source not found: {SOURCE}")

try:
    artwork = Image.open(BytesIO(b64decode(SOURCE.read_text().strip(), validate=True))).convert("RGBA")
except Exception as exc:
    raise SystemExit(f"Could not decode approved QORZ icon artwork: {exc}")

if artwork.width != artwork.height:
    raise SystemExit(f"Launcher artwork must be square, got {artwork.size}")

# No redrawing, cropping, recolouring, overlays, waves, or inset adjustments:
# both Android icon sources are exported from the approved artwork itself.
artwork.save(FOREGROUND, format="PNG", optimize=True)
artwork.save(LEGACY, format="PNG", optimize=True)
print(f"Approved artwork ({artwork.width}x{artwork.height}) copied unchanged to launcher sources.")
