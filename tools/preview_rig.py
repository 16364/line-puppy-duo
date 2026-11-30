"""Visual QA for the v1.3 SVG-backed soft-vinyl rig (not shipped in the APK).

Geometry is read from the SAME file the Android app parses at runtime:
    app/src/main/assets/svg/puppy_rig.svg
so this preview is guaranteed to match the app's silhouettes. Only animation-
driven primitives (eyes, soles, tail sphere, FX spirals) stay procedural here,
exactly as they do in PuppyRigRenderer.kt.

Usage:  python3 tools/preview_rig.py
Output: docs/preview-rig.png
"""
from pathlib import Path
import re
from PIL import Image, ImageDraw, ImageChops, ImageFilter
import numpy as np
import math

S = 140          # design-space size
K = 3            # pixels per design unit
W = S * K
ROOT = Path(__file__).resolve().parent.parent
SVG = ROOT / "app" / "src" / "main" / "assets" / "svg" / "puppy_rig.svg"
OUT = ROOT / "docs" / "preview-rig.png"

INK = (30, 30, 30, 255)
WHITE = (255, 255, 255, 255)
WHITE_SHADE = (231, 234, 240, 255)
WHITE_LIGHT = (255, 255, 255, 255)
GOLD = (229, 194, 152, 255)
GOLD_SHADE = (201, 167, 121, 255)
GOLD_LIGHT = (245, 223, 195, 255)
CORAL = (232, 93, 93, 255)
HEART = (232, 86, 63, 255)
HEART_SHADE = (201, 64, 44, 255)
ROSE = (242, 166, 166, 255)
ROSE_SHADE = (217, 129, 129, 255)
STEM = (110, 158, 94, 255)
LEAF = (124, 179, 106, 255)
BG = (242, 242, 244, 255)
OUT_W = round(1.68 * K)
FACE_W = round(2.4 * K)


def P(v):
    return v * K


def box(x0, y0, x1, y1):
    return [P(x0), P(y0), P(x1), P(y1)]


# ---------------------------------------------------------------------------
# SVG source of truth
# ---------------------------------------------------------------------------
PATH_RE = re.compile(r'<path\s+id="([^"]+)"\s+d="([^"]+)"[^>]*>')
TOKEN_RE = re.compile(r'[MmLlHhVvCcSsQqTtZz]|[-+]?(?:\d*\.\d+|\d+\.?\d*)(?:[eE][-+]?\d+)?')
REQUIRED_IDS = [
    "body", "ear_maltese_left", "ear_maltese_right",
    "ear_retriever_left", "ear_retriever_right",
    "nose", "mouth_left", "mouth_right", "collar",
    "heart", "hug_left", "hug_right",
    "rose_arm", "rose_stem", "rose_leaf_left", "rose_leaf_right",
]


def load_svg_paths():
    text = SVG.read_text(encoding="utf-8")
    found = {m.group(1): m.group(2) for m in PATH_RE.finditer(text)}
    missing = [i for i in REQUIRED_IDS if i not in found]
    if missing:
        raise SystemExit(f"SVG 真源缺少 path id: {missing}")
    return found


PATHS = load_svg_paths()


def _cubic(p0, c1, c2, p3, steps=22):
    out = []
    for i in range(steps + 1):
        t = i / steps
        u = 1 - t
        out.append((u**3*p0[0] + 3*u*u*t*c1[0] + 3*u*t*t*c2[0] + t**3*p3[0],
                    u**3*p0[1] + 3*u*u*t*c1[1] + 3*u*t*t*c2[1] + t**3*p3[1]))
    return out


def _quad(p0, c, p1, steps=24):
    out = []
    for i in range(steps + 1):
        t = i / steps
        u = 1 - t
        out.append((u*u*p0[0] + 2*u*t*c[0] + t*t*p1[0],
                    u*u*p0[1] + 2*u*t*c[1] + t*t*p1[1]))
    return out


def sample_d(d, steps=22):
    """解析 SVG path d（绝对+相对 M/L/H/V/C/Q/Z），返回 design-space 点列表。"""
    toks = TOKEN_RE.findall(d)
    i = 0
    out = []
    cx = cy = sx = sy = 0.0
    cmd = None

    def num():
        nonlocal i
        v = float(toks[i]); i += 1; return v

    while i < len(toks):
        if len(toks[i]) == 1 and toks[i].isalpha():
            cmd = toks[i]; i += 1
        rel = cmd.islower()
        c = cmd.upper()
        if c == "M":
            x = num(); y = num()
            cx = cx + x if rel else x
            cy = cy + y if rel else y
            out.append((cx, cy)); sx, sy = cx, cy
            cmd = "l" if rel else "L"
        elif c == "L":
            x = num(); y = num()
            cx = cx + x if rel else x
            cy = cy + y if rel else y
            out.append((cx, cy))
        elif c == "H":
            x = num(); cx = cx + x if rel else x; out.append((cx, cy))
        elif c == "V":
            y = num(); cy = cy + y if rel else y; out.append((cx, cy))
        elif c == "C":
            x1 = num(); y1 = num(); x2 = num(); y2 = num(); x = num(); y = num()
            if rel:
                x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy
            out.extend(_cubic((cx, cy), (x1, y1), (x2, y2), (x, y), steps)[1:])
            cx, cy = x, y
        elif c == "Q":
            x1 = num(); y1 = num(); x = num(); y = num()
            if rel:
                x1 += cx; y1 += cy; x += cx; y += cy
            out.extend(_quad((cx, cy), (x1, y1), (x, y), steps)[1:])
            cx, cy = x, y
        elif c == "Z":
            out.append((sx, sy)); cx, cy = sx, sy
        else:
            raise SystemExit(f"预览不支持的 SVG 命令: {c}")
    return out


def pts(pid):
    """Scaled point list for a named SVG path."""
    return [(P(x), P(y)) for x, y in sample_d(PATHS[pid])]


BODY_PTS = pts("body")
EAR_PTS = {
    False: (pts("ear_maltese_left"), pts("ear_maltese_right")),
    True: (pts("ear_retriever_left"), pts("ear_retriever_right")),
}


def clipped(im, mask, draw_fn):
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(layer))
    transparent = Image.new("RGBA", im.size, (0, 0, 0, 0))
    im.alpha_composite(Image.composite(layer, transparent, mask))


def body_mask():
    m = Image.new("L", (W, W), 0)
    ImageDraw.Draw(m).polygon(BODY_PTS, fill=255)
    return m


def gradient_layers(shade, light):
    """Vertical cel shade + radial crown light; gradients have no hard seam."""
    ys = np.arange(W, dtype=np.float32) / K
    t = np.clip((ys - 70.0) / 56.0, 0.0, 1.0)
    a = (t * 105).astype(np.uint8)
    sh = np.zeros((W, W, 4), dtype=np.uint8)
    sh[..., 0], sh[..., 1], sh[..., 2] = shade[0], shade[1], shade[2]
    sh[..., 3] = a[:, None]
    yy, xx = np.mgrid[0:W, 0:W]
    dist = np.sqrt((xx - P(70)) ** 2 + (yy - P(34)) ** 2) / P(40)
    la = (np.clip(1.0 - dist, 0.0, 1.0) * 70).astype(np.uint8)
    li = np.zeros((W, W, 4), dtype=np.uint8)
    li[..., 0], li[..., 1], li[..., 2] = light[0], light[1], light[2]
    li[..., 3] = la
    return Image.fromarray(sh, "RGBA"), Image.fromarray(li, "RGBA")


def draw_soles(d, light):
    """Black soles + soft toe band, clipped to the single body shell."""
    for x in (59, 81):
        d.ellipse(box(x-8, 121.5, x+8, 128), fill=INK)
        d.ellipse(box(x-7, 117.5, x+7, 121.5), fill=(*light[:3], 170))


def draw_tail(d, body, shade):
    d.ellipse(box(93, 99, 105, 111), fill=body)
    d.ellipse(box(94, 100, 105, 111), fill=shade)
    d.arc(box(93, 99, 105, 111), -90, 90, fill=INK, width=OUT_W)


def draw_ears(im, d, long, body, shade):
    ears = EAR_PTS[long]
    for poly in ears:
        d.polygon(poly, fill=body)
        d.line(poly + [poly[0]], fill=INK, width=OUT_W, joint="curve")
    # inner shading, clipped to each ear
    for i, (x0, y0, x1, y1) in enumerate(((32, 44, 42, 68), (98, 44, 108, 68))):
        m = Image.new("L", (W, W), 0)
        ImageDraw.Draw(m).polygon(ears[i], fill=255)
        clipped(im, m, lambda dd, b=(x0, y0, x1, y1): dd.ellipse(box(*b), fill=(*shade[:3], 95)))


def draw_face(d, happy=False, talking=False):
    for x in (63.65, 76.35):
        if happy:
            d.arc(box(x-4.2, 52, x+4.2, 58.2), 200, 340, fill=INK, width=FACE_W)
        else:
            d.ellipse(box(x-2.4, 52.6, x+2.4, 57.4), fill=INK)
    d.polygon(pts("nose"), fill=INK)
    if talking:
        d.ellipse(box(66.5, 65, 73.5, 69), fill=INK)
    else:
        d.line(pts("mouth_left"), fill=INK, width=FACE_W, joint="curve")
        d.line(pts("mouth_right"), fill=INK, width=FACE_W, joint="curve")


def draw_collar(d):
    band = pts("collar")
    d.line(band, fill=INK, width=round(7.6*K), joint="curve")
    d.line(band, fill=CORAL, width=round(6.2*K), joint="curve")


def draw_heart_hug(im, d, body):
    for pid in ("hug_left", "hug_right"):
        arm = pts(pid)
        d.line(arm, fill=INK, width=round(9.5*K), joint="curve")
        d.line(arm, fill=body, width=round(6.2*K), joint="curve")
    hp = pts("heart")
    d.polygon(hp, fill=HEART)
    m = Image.new("L", (W, W), 0)
    ImageDraw.Draw(m).polygon(hp, fill=255)
    clipped(im, m, lambda dd: dd.ellipse(box(54, 88, 86, 104), fill=(*HEART_SHADE[:3], 90)))
    d.line(hp + [hp[0]], fill=INK, width=round(2.6*K), joint="curve")
    for x in (56, 84):
        d.ellipse(box(x-3.6, 84.4, x+3.6, 91.6), fill=body, outline=INK, width=OUT_W)


def draw_rose(d, body):
    arm = pts("rose_arm")
    d.line(arm, fill=INK, width=round(9.5*K), joint="curve")
    d.line(arm, fill=body, width=round(6.2*K), joint="curve")
    d.line(pts("rose_stem"), fill=STEM, width=round(3.4*K), joint="curve")
    for pid in ("rose_leaf_left", "rose_leaf_right"):
        d.polygon(pts(pid), fill=LEAF)
    d.ellipse(box(29, 69, 35, 73), fill=LEAF)
    d.ellipse(box(23, 53, 41, 71), fill=ROSE, outline=INK, width=round(2.6*K))
    spiral_pts = []
    for i in range(61):
        t = i / 60
        a = t * math.tau * 1.8 + .6
        r = 7.2 - t * 5.6
        spiral_pts.append((P(32 + math.cos(a) * r), P(62 + math.sin(a) * r)))
    d.line(spiral_pts, fill=ROSE_SHADE, width=round(1.6*K), joint="curve")
    d.ellipse(box(30.5, 60.5, 33.5, 63.5), fill=ROSE_SHADE)
    d.ellipse(box(30.2, 92.2, 37.8, 99.8), fill=body, outline=INK, width=OUT_W)


def panel(maltese, signature):
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    body, shade, light = (WHITE, WHITE_SHADE, WHITE_LIGHT) if maltese else (GOLD, GOLD_SHADE, GOLD_LIGHT)

    draw_tail(d, body, shade)
    draw_ears(im, d, long=not maltese, body=body, shade=shade)

    mask = body_mask()
    fill_layer = Image.new("RGBA", (W, W), body)
    im.alpha_composite(Image.composite(fill_layer, Image.new("RGBA", (W, W), (0, 0, 0, 0)), mask))
    shade_layer, light_layer = gradient_layers(shade, light)
    transparent = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    im.alpha_composite(Image.composite(shade_layer, transparent, mask))
    im.alpha_composite(Image.composite(light_layer, transparent, mask))
    clipped(im, mask, lambda dd: draw_soles(dd, light))
    edge = ImageChops.subtract(mask, mask.filter(ImageFilter.MinFilter(9)))
    edge = edge.filter(ImageFilter.MaxFilter(5))
    im.alpha_composite(Image.composite(Image.new("RGBA", (W, W), INK),
                                       Image.new("RGBA", (W, W), (0, 0, 0, 0)), edge))

    d = ImageDraw.Draw(im)
    if not maltese:
        draw_collar(d)
    if signature:
        draw_heart_hug(im, d, body) if maltese else draw_rose(d, body)
    draw_face(d, happy=signature)
    return im


out = Image.new("RGBA", (W * 2, W * 2), BG)
for idx, (maltese, signature) in enumerate(
    ((True, False), (False, False), (True, True), (False, True))
):
    out.alpha_composite(panel(maltese, signature), ((idx % 2) * W, (idx // 2) * W))

label = ImageDraw.Draw(out)
for idx, text in enumerate(("XiaoBai / idle", "XiaoJinMao / idle",
                           "XiaoBai / heart hug", "XiaoJinMao / rose")):
    label.text(((idx % 2) * W + 12, (idx // 2) * W + 10), text, fill=(90, 90, 96, 255))

OUT.parent.mkdir(parents=True, exist_ok=True)
out.convert("RGB").save(OUT)
print("saved:", OUT, "| geometry from:", SVG.relative_to(ROOT))
