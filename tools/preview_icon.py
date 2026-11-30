"""Renders the adaptive-icon vector layers to PNG for visual QA (not shipped)."""
from pathlib import Path
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
NS = "{http://schemas.android.com/apk/res/android}"

def paths_of(xml_path):
    root = ET.parse(xml_path).getroot()
    out = []
    for p in root.findall("path"):
        attrs = {
            "d": p.get(NS + "pathData"),
            "fill": p.get(NS + "fillColor", "none"),
            "stroke": p.get(NS + "strokeColor", "none"),
            "stroke-width": p.get(NS + "strokeWidth", "0"),
            "stroke-linecap": p.get(NS + "strokeLineCap", "butt"),
            "stroke-linejoin": p.get(NS + "strokeLineJoin", "miter"),
            "fill-opacity": p.get(NS + "fillAlpha", "1"),
        }
        out.append(attrs)
    return out

def to_svg(paths):
    body = []
    for a in paths:
        body.append(
            '<path d="{d}" fill="{fill}" stroke="{stroke}" '
            'stroke-width="{stroke-width}" stroke-linecap="{stroke-linecap}" '
            'stroke-linejoin="{stroke-linejoin}" fill-opacity="{fill-opacity}" />'.format(**a)
        )
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" '
        'viewBox="0 0 108 108">' + "".join(body) + "</svg>"
    )

bg = paths_of(ROOT / "app/src/main/res/drawable/ic_launcher_background.xml")
fg = paths_of(ROOT / "app/src/main/res/drawable/ic_launcher_foreground.xml")
svg = to_svg(bg + fg)
(ROOT / "build_icon.svg").write_text(svg)
print("svg bytes:", len(svg))
