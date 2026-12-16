#!/usr/bin/env python3
"""Regenerate the icon sizes in brand/ from brand/veylorah-logo.png (the logo published on
veylorah.co.uk). Nothing is redrawn: every file is the website logo scaled, or its V mark cropped
out of the same pixels and centred on the logo's own background colour.

Usage: python3 tools/make_brand_assets.py   (needs Pillow)
"""
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
BRAND = ROOT / "brand"
SIZES = [16, 24, 32, 48, 64, 128, 256, 512, 1024]
# Bounding box of the V mark inside the 1254 x 1254 website logo (wordmark starts at y = 918).
MARK_BOX = (224, 228, 1029, 895)
LOGO_BACKGROUND = (1, 2, 21)  # #010215, the logo's own ground


def mark_square(logo):
    mark = logo.crop(MARK_BOX)
    side = 1024
    scale = (side * 0.80) / mark.width
    mark = mark.resize((round(mark.width * scale), round(mark.height * scale)), Image.LANCZOS)
    canvas = Image.new("RGB", (side, side), LOGO_BACKGROUND)
    canvas.paste(mark, ((side - mark.width) // 2, (side - mark.height) // 2))
    return canvas


def main():
    logo = Image.open(BRAND / "veylorah-logo.png").convert("RGB")
    mark = mark_square(logo)
    mark.save(BRAND / "veylorah-mark.png", optimize=True)
    for size in SIZES:
        logo.resize((size, size), Image.LANCZOS).save(BRAND / "icons" / "png" / f"logo-{size}.png", optimize=True)
        mark.resize((size, size), Image.LANCZOS).save(BRAND / "icons" / "mark" / f"mark-{size}.png", optimize=True)
    # App icon: the mark for every size (the wordmark is unreadable on small icons).
    mark.save(BRAND / "icons" / "vey-wallet.ico", sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    mark.save(BRAND / "icons" / "vey-wallet.icns", sizes=[(s, s) for s in (16, 32, 64, 128, 256, 512, 1024)])
    mark.resize((512, 512), Image.LANCZOS).save(BRAND / "icons" / "vey-wallet.png", optimize=True)


if __name__ == "__main__":
    main()
