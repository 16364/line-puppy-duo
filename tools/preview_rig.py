"""Visual QA for the v1.3.1 hand-drawn SVG rig (not shipped in the APK).

Geometry is read from the SAME file the Android app parses at runtime:
    app/src/main/assets/svg/puppy_rig.svg
and rendered to SVG with explicit styles, then rasterised via cairosvg. This
guarantees the preview uses the exact same path data as the app; only the
state-driven eyes (dot/happy/sleep) are added here, as in PuppyRigRenderer.

Usage:  python3 tools/preview_rig.py
Output: docs/preview-rig.png
"""
from pathlib import Path
import re
import cairosvg
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SVG = ROOT / "app" / "src" / "main" / "assets" / "svg" / "puppy_rig.svg"
OUT = ROOT / "docs" / "preview-rig.png"

text = SVG.read_text(encoding="utf-8")
PATHS = {m.group(1): m.group(2) for m in
         re.finditer(r'<path\s+id="([^"]+)"\s+d="([^"]+)"', text)}
REQUIRED = [
    "body_maltese", "body_retriever", "nose", "mouth", "tongue", "collar",
    "flower", "flower_center", "flower_stem", "leaf_left", "leaf_right",
    "heart_left", "heart_right", "tail",
]
missing = [i for i in REQUIRED if i not in PATHS]
if missing:
    raise SystemExit(f"SVG 真源缺少 path id: {missing}")


def p(pid, style):
    return f'<path d="{PATHS[pid]}" style="{style}"/>'


def panel_svg(maltese, happy=False, talking=False):
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 140 140" width="140" height="140">']
    if maltese:
        out.append(p("body_maltese", "fill:#FFFFFF;stroke:#1E1E1E;stroke-width:3.4;stroke-linejoin:round"))
        # flower: stem + leaves first, then bloom + centre
        out.append(p("flower_stem", "fill:none;stroke:#6FA85F;stroke-width:4;stroke-linecap:round"))
        out.append(p("leaf_left", "fill:#7DBE72;stroke:#1E1E1E;stroke-width:2"))
        out.append(p("leaf_right", "fill:#7DBE72;stroke:#1E1E1E;stroke-width:2"))
        out.append(p("flower", "fill:#F2D65C;stroke:#1E1E1E;stroke-width:2.6;stroke-linejoin:round"))
        out.append(p("flower_center", "fill:#E0A93A"))
        eyes = [(49, 39), (67, 39)]
    else:
        out.append(p("tail", "fill:none;stroke:#1E1E1E;stroke-width:4;stroke-linecap:round"))
        out.append(p("body_retriever", "fill:#E8C89A;stroke:#1E1E1E;stroke-width:3.4;stroke-linejoin:round"))
        out.append(p("collar", "fill:none;stroke:#1E1E1E;stroke-width:7;stroke-linecap:round"))
        out.append(p("collar", "fill:none;stroke:#E86E7A;stroke-width:5;stroke-linecap:round"))
        out.append(p("heart_left", "fill:#F4A9AE;stroke:#1E1E1E;stroke-width:2.6;stroke-linejoin:round"))
        out.append(p("heart_right", "fill:#F4A9AE;stroke:#1E1E1E;stroke-width:2.6;stroke-linejoin:round"))
        eyes = [(53.5, 43), (75.5, 43)]
    # face
    for (x, y) in eyes:
        if happy:
            out.append(f'<path d="M{x-4} {y+1} Q{x} {y-4} {x+4} {y+1}" fill="none" stroke="#1E1E1E" stroke-width="2.4" stroke-linecap="round"/>')
        else:
            out.append(f'<circle cx="{x}" cy="{y}" r="2.4" fill="#1E1E1E"/>')
    out.append(p("nose", "fill:#1E1E1E"))
    if talking:
        out.append(f'<ellipse cx="63.5" cy="51" rx="3.5" ry="4" fill="#1E1E1E"/>')
    else:
        out.append(p("mouth", "fill:#1E1E1E"))
        out.append(p("tongue", "fill:#C84B4B"))
    out.append('</svg>')
    return "".join(out)


K = 3
W = 140 * K
tiles = []
for maltese, happy, talking, _ in [
    (True, False, False, "xiaobai"),
    (False, False, False, "xiaojinmao"),
    (True, True, False, "xiaobai"),
    (False, True, False, "xiaojinmao"),
]:
    png = cairosvg.svg2png(bytestring=panel_svg(maltese, happy, talking).encode(),
                           output_width=W, output_height=W)
    import io
    tiles.append(Image.open(io.BytesIO(png)).convert("RGBA"))

out = Image.new("RGB", (W * 2, W * 2), (242, 242, 244))
for i, tile in enumerate(tiles):
    out.paste(tile, ((i % 2) * W, (i // 2) * W), tile)
d = ImageDraw.Draw(out)
for i, text_ in enumerate(["XiaoBai / flower", "XiaoJinMao / twin hearts",
                          "XiaoBai / happy", "XiaoJinMao / happy"]):
    d.rectangle([(i % 2) * W, (i // 2) * W, (i % 2) * W + 120, (i // 2) * W + 16], fill=(242, 242, 244))
    d.text(((i % 2) * W + 4, (i // 2) * W + 2), text_, fill=(90, 90, 96))
OUT.parent.mkdir(parents=True, exist_ok=True)
out.save(OUT)
print("saved:", OUT, "| geometry from:", SVG.relative_to(ROOT))
