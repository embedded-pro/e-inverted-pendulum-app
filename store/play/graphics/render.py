"""Draws the Play store icon (512 x 512) and feature graphic (1024 x 500) from the launcher artwork.

Run from the repository root: python3 store/play/graphics/render.py [bold-font.ttf]
"""

import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

BACKGROUND = "#0F1216"
BODY = "#5AA9FF"
LINE = "#E8EAED"
SUBTLE = "#9AA4B2"
VIEWPORT = 108
OUT = Path(__file__).parent
DEFAULT_FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REGULAR_FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"


def draw_robot(draw: ImageDraw.ImageDraw, left: float, top: float, scale: float) -> None:
    """The launcher foreground (ic_launcher_foreground.xml), with its viewport origin at (left, top)."""

    def point(x: float, y: float) -> tuple[float, float]:
        return left + x * scale, top + y * scale

    draw.rounded_rectangle([point(45, 30), point(63, 68)], radius=4 * scale, fill=BODY)
    cx, cy = point(54, 64)
    radius = 8 * scale
    draw.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], outline=LINE, width=round(4 * scale))
    draw.line([point(38, 80), point(70, 80)], fill=LINE, width=round(3 * scale))


def icon(size: int = 512) -> Image.Image:
    image = Image.new("RGB", (size, size), BACKGROUND)
    scale = size / VIEWPORT * 1.35
    offset = size / 2 - 54 * scale
    draw_robot(ImageDraw.Draw(image), offset, size / 2 - 55 * scale, scale)
    return image


def feature_graphic(font_path: str) -> Image.Image:
    width, height = 1024, 500
    image = Image.new("RGB", (width, height), BACKGROUND)
    draw = ImageDraw.Draw(image)
    scale = height / VIEWPORT * 1.1
    draw_robot(draw, 150 - 54 * scale, height / 2 - 55 * scale, scale)
    draw.text((360, 140), "Pendulum", font=ImageFont.truetype(font_path, 96), fill=LINE)
    tagline = ImageFont.truetype(REGULAR_FONT, 36)
    draw.text((364, 265), "Drive, watch and tune", font=tagline, fill=SUBTLE)
    draw.text((364, 315), "a self-balancing robot", font=tagline, fill=SUBTLE)
    return image


def main() -> None:
    font_path = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_FONT
    icon().save(OUT / "icon-512.png")
    feature_graphic(font_path).save(OUT / "feature-graphic.png")


if __name__ == "__main__":
    main()
