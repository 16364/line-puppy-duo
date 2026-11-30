"""Visual QA for the v1.3.1 hand-drawn SVG rig (not shipped in the APK).

Geometry is read from the SAME file the Android app parses at runtime:
    app/src/main/assets/svg/puppy_rig.svg
so this preview is guaranteed to match the app's silhouettes. Dynamic
primitives (eyes, FX spirals, food bowl) stay procedural, exactly as in
PuppyRigRenderer.kt.

Usage:  python3 tools/preview_rig.py
Output: docs/preview-rig.png
"""
from pathlib import Path
import re
from PIL import Image, ImageDraw
import math

S = 140          # design-space size
K = 3            # pixels per design unit
W = S * K
ROOT = Path(__file__).resolve().parent.parent
SVG = ROOT / "app" / "src" / "main" / "assets" / "svg" / "puppy_rig.svg"
OUT = ROOT / "docs" / "preview-rig.png"

INK = (30, 30, 30, 255)
WHITE = (255, 255, 255, 255)
GOLD = (232, 200, 154, 255)         # #E8C89A
CORAL = (232, 110, 122, 255)        # collar
HEART = (244, 169, 174, 255)        # pink hearts
FLOWER = (242, 214, 92, 255)        # yellow bloom
FLOWER_C = (224, 169, 58, 255)
STEM = (111, 168, 95, 255)
LEAF = (125, 190, 114, 255)
TONGUE = (200, 75, 75, 255)
BG = (242, 242, 244, 255)
OUT_W = round(2.88 * K)             # chunky doodle line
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
    "body", "ear_left", "ear_right", "tail_left", "tail_right",
    "nose", "mouth", "tongue", "collar",
    "arm_flower", "flower_stem", "flower_leaf_left", "flower_leaf_right",
    "flower_bloom", "flower_center",
    "arm_heart_left", "arm_heart_right", "heart_left", "heart_right",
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
    return [(P(x), P(y)) for x, y in sample_d(PATHS[pid])]


def line(d, pid, color, width, closed=False):
    p = pts(pid)
    if closed:
        p = p + [p[0]]
    d.line(p, fill=color, width=width, joint="curve")


def panel(maltese, signature):
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    body = WHITE if maltese else GOLD

    # back layer: side tail + crown ears
    line(d, "tail_left" if maltese else "tail_right", INK, OUT_W)
    for pid in ("ear_left", "ear_right"):
        d.polygon(pts(pid), fill=body)
        line(d, pid, INK, OUT_W, closed=True)

    # flat body: fill auto-closes, stroke keeps crown gap (open path)
    bp = pts("body")
    d.polygon(bp, fill=body)
    d.line(bp, fill=INK, width=OUT_W, joint="curve")

    if not maltese:
        line(d, "collar", INK, round(7.6*K))
        line(d, "collar", CORAL, round(6.0*K))

    # signature props (drawn every frame in the sticker pose)
    if maltese:
        line(d, "arm_flower", INK, round(9.5*K))
        line(d, "arm_flower", body, round(6.2*K))
        line(d, "flower_stem", STEM, round(3.4*K))
        d.polygon(pts("flower_leaf_left"), fill=LEAF)
        d.polygon(pts("flower_leaf_right"), fill=LEAF)
        d.polygon(pts("flower_bloom"), fill=FLOWER)
        line(d, "flower_bloom", INK, round(2.4*K), closed=True)
        d.polygon(pts("flower_center"), fill=FLOWER_C)
    else:
        for pid in ("arm_heart_left", "arm_heart_right"):
            line(d, pid, INK, round(9.5*K))
            line(d, pid, body, round(6.2*K))
        for pid in ("heart_left", "heart_right"):
            d.polygon(pts(pid), fill=HEART)
            line(d, pid, INK, round(2.4*K), closed=True)

    # face: two dot eyes, nose, open mouth + tongue
    for x in (70 - 6.35, 70 + 6.35):
        d.ellipse(box(x-2.4, 52.6, x+2.4, 57.4), fill=INK)
    d.polygon(pts("nose"), fill=INK)
    d.polygon(pts("mouth"), fill=INK)
    d.polygon(pts("tongue"), fill=TONGUE)
    return im


out = Image.new("RGBA", (W * 2, W * 2), BG)
for idx, (maltese, signature) in enumerate(
    ((True, False), (False, False), (True, True), (False, True))
):
    out.alpha_composite(panel(maltese, signature), ((idx % 2) * W, (idx // 2) * W))

label = ImageDraw.Draw(out)
for idx, text in enumerate(("XiaoBai / flower", "XiaoJinMao / twin hearts",
                           "XiaoBai / signature", "XiaoJinMao / signature")):
    label.text(((idx % 2) * W + 12, (idx // 2) * W + 10), text, fill=(90, 90, 96, 255))

OUT.parent.mkdir(parents=True, exist_ok=True)
out.convert("RGB").save(OUT)
print("saved:", OUT, "| geometry from:", SVG.relative_to(ROOT))
