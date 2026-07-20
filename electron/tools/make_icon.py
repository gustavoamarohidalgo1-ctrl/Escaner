#!/usr/bin/env python3
"""Genera el ícono de la app: una moneda dorada con "S/" (sol peruano).

Dibuja a 4096px (4x) y reduce con antialiasing a cada tamaño del iconset de
Apple; luego `iconutil -c icns` empaqueta el .icns. Requiere Pillow.

Uso:
    python3 tools/make_icon.py build/icon.iconset
    iconutil -c icns build/icon.iconset -o build/icon.icns
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

SS = 4  # supersampling para bordes suaves
SIZE = 1024

GOLD_DARK = "#A86E12"
GOLD = "#F2B32C"
GOLD_LIGHT = "#F7C948"
TEXT = "#7A4E06"

# Tamaños requeridos por iconutil (nombre, px).
ICONSET_SIZES = [
    ("icon_16x16.png", 16),
    ("icon_16x16@2x.png", 32),
    ("icon_32x32.png", 32),
    ("icon_32x32@2x.png", 64),
    ("icon_128x128.png", 128),
    ("icon_128x128@2x.png", 256),
    ("icon_256x256.png", 256),
    ("icon_256x256@2x.png", 512),
    ("icon_512x512.png", 512),
    ("icon_512x512@2x.png", 1024),
]


def draw_coin() -> Image.Image:
    canvas = SIZE * SS
    img = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = cy = canvas / 2

    # Aro exterior (dorado oscuro).
    r = 470 * SS
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=GOLD_DARK)
    # Cuerpo de la moneda.
    r2 = r * 0.92
    d.ellipse([cx - r2, cy - r2, cx + r2, cy + r2], fill=GOLD)
    # Centro más claro con su anillo.
    r3 = r * 0.74
    d.ellipse([cx - r3, cy - r3, cx + r3, cy + r3], fill=GOLD_LIGHT)
    d.ellipse([cx - r3, cy - r3, cx + r3, cy + r3], outline=GOLD_DARK, width=8 * SS)

    # "S/" centrado.
    font = ImageFont.truetype("/System/Library/Fonts/Helvetica.ttc", 400 * SS)
    d.text((cx, cy), "S/", font=font, fill=TEXT, anchor="mm")
    return img


def main() -> None:
    out_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "build/icon.iconset")
    out_dir.mkdir(parents=True, exist_ok=True)
    master = draw_coin().resize((SIZE, SIZE), Image.LANCZOS)
    for name, px in ICONSET_SIZES:
        master.resize((px, px), Image.LANCZOS).save(out_dir / name)
    print(f"iconset generado en {out_dir}")


if __name__ == "__main__":
    main()
