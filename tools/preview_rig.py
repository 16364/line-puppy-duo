"""Visual QA for the v1.2 soft-vinyl rig (not shipped in the APK).

Mirrors PuppyRigRenderer.kt geometry so the two breeds can be inspected
without an Android device. Four panels: idle x2 and signature x2.

Usage:  python3 tools/preview_rig.py
Output: docs/preview-rig.png
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageChops, ImageFilter
import numpy as np
import math

S = 140          # design-space size
K = 3            # pixels per design unit
W = S * K
ROOT = Path(__file__).resolve().parent.parent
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


def cubic(p0, c1, c2, p3, steps=22):
    pts = []
    for i in range(steps + 1):
        t = i / steps
        u = 1 - t
        x = u**3 * p0[0] + 3*u*u*t * c1[0] + 3*u*t*t * c2[0] + t**3 * p3[0]
        y = u**3 * p0[1] + 3*u*u*t * c1[1] + 3*u*t*t * c2[1] + t**3 * p3[1]
        pts.append((P(x), P(y)))
    return pts


def path_from(segments):
    pts = []
    for seg in segments:
        pts.extend(cubic(*seg)[:-1])
    return pts


BODY = [
    ((70, 26), (87, 26), (98, 38), (98, 56)),
    ((98, 56), (98, 70), (97, 78), (96, 84)),
    ((96, 84), (103, 88), (104, 100), (98, 106)),
    ((98, 106), (96, 109), (94, 111), (92, 112)),
    ((92, 112), (92, 118), (91, 123), (88, 126)),
    ((88, 126), (81, 126), (77, 126), (74, 126)),   # right sole (line)
    ((74, 126), (74, 118), (74, 112), (74, 109)),
    ((74, 109), (72, 106), (68, 106), (66, 109)),   # U gap
    ((66, 109), (66, 112), (66, 118), (66, 126)),
    ((66, 126), (62, 126), (56, 126), (52, 126)),   # left sole (line)
    ((52, 126), (49, 123), (48, 118), (48, 112)),
    ((48, 112), (46, 111), (44, 109), (42, 106)),
    ((42, 106), (36, 100), (37, 88), (44, 84)),
    ((44, 84), (43, 78), (42, 70), (42, 56)),
    ((42, 56), (42, 38), (53, 26), (70, 26)),
]
BODY_PTS = path_from(BODY)


def ear_segments(root, outer, tip, long):
    rx, ry = root
    ox, oy = outer
    tx, ty = tip
    m = 1 if rx < 70 else -1
    sway = 4 if long else 2
    return [
        ((rx, ry), (rx - 10*m, ry - 4), (ox - sway*m, oy - 12), (ox, oy)),
        ((ox, oy), (ox - 2*m, oy + 10), (ox + 6*m, ty + 4), (tx, ty)),
        ((tx, ty), (tx + 7*m, ty), (tx + 9*m, ty - 10), (rx + 1*m, ry + 18)),
        ((rx + 1*m, ry + 18), (rx + 2*m, ry + 8), (rx + 1*m, ry + 2), (rx, ry)),
    ]


def heart_segments():
    return [
        ((70, 103), (61, 95), (54, 89), (54, 82)),
        ((54, 82), (54, 74), (62, 72), (70, 80)),
        ((70, 80), (78, 72), (86, 74), (86, 82)),
        ((86, 82), (86, 89), (79, 95), (70, 103)),
    ]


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
    # exposed half only; a full ring reads as a hollow handle
    d.arc(box(93, 99, 105, 111), -90, 90, fill=INK, width=OUT_W)


def draw_ears(im, d, long, body, shade):
    roots = ((46, 38), (94, 38)) if not long else ((46, 36), (94, 36))
    outers = ((24, 54), (116, 54)) if not long else ((22, 60), (118, 60))
    tips = ((34, 72), (106, 72)) if not long else ((36, 88), (104, 88))
    for i in range(2):
        pts = path_from(ear_segments(roots[i], outers[i], tips[i], long))
        d.polygon(pts, fill=body)
        d.line(pts + [pts[0]], fill=INK, width=OUT_W, joint="curve")
    # inner shading, clipped to each ear
    for i, (x0, y0, x1, y1) in enumerate(((32, 44, 42, 68), (98, 44, 108, 68))):
        m = Image.new("L", (W, W), 0)
        pts = path_from(ear_segments(roots[i], outers[i], tips[i], long))
        ImageDraw.Draw(m).polygon(pts, fill=255)
        clipped(im, m, lambda dd, b=(x0, y0, x1, y1): dd.ellipse(box(*b), fill=(*shade[:3], 95)))


def draw_face(d, happy=False, talking=False):
    for x in (63.65, 76.35):
        if happy:
            d.arc(box(x-4.2, 52, x+4.2, 58.2), 200, 340, fill=INK, width=FACE_W)
        else:
            d.ellipse(box(x-2.4, 52.6, x+2.4, 57.4), fill=INK)
    # nose
    nose = path_from([
        ((70, 58.2), (72.6, 58.2), (73.6, 59.8), (73.1, 61.4)),
        ((73.1, 61.4), (72.6, 62.9), (71, 63.6), (70, 63.6)),
        ((70, 63.6), (69, 63.6), (67.4, 62.9), (66.9, 61.4)),
        ((66.9, 61.4), (66.4, 59.8), (67.4, 58.2), (70, 58.2)),
    ])
    d.polygon(nose, fill=INK)
    if talking:
        d.ellipse(box(66.5, 65, 73.5, 69), fill=INK)
    else:
        left = path_from([((70, 63.6), (67.5, 67.4), (64.4, 68), (62.2, 65.2))])
        right = path_from([((70, 63.6), (72.5, 67.4), (75.6, 68), (77.8, 65.2))])
        d.line(left, fill=INK, width=FACE_W, joint="curve")
        d.line(right, fill=INK, width=FACE_W, joint="curve")


def draw_collar(d):
    pts = [(P(48), P(77))]
    for i in range(1, 25):
        t = i / 24
        x = (1-t)**2 * 48 + 2*(1-t)*t * 70 + t**2 * 92
        y = (1-t)**2 * 77 + 2*(1-t)*t * 83 + t**2 * 77
        pts.append((P(x), P(y)))
    d.line(pts, fill=INK, width=round(7.6*K), joint="curve")
    d.line(pts, fill=CORAL, width=round(6.2*K), joint="curve")


def draw_heart_hug(im, d, body):
    for segs in (
        [((46, 88), (47, 95), (52, 96), (56, 88))],
        [((94, 88), (93, 95), (88, 96), (84, 88))],
    ):
        pts = path_from(segs)
        d.line(pts, fill=INK, width=round(9.5*K), joint="curve")
        d.line(pts, fill=body, width=round(6.2*K), joint="curve")
    hp = path_from(heart_segments())
    d.polygon(hp, fill=HEART)
    m = Image.new("L", (W, W), 0)
    ImageDraw.Draw(m).polygon(hp, fill=255)
    clipped(im, m, lambda dd: dd.ellipse(box(54, 88, 86, 104), fill=(*HEART_SHADE[:3], 90)))
    d.line(hp + [hp[0]], fill=INK, width=round(2.6*K), joint="curve")
    for x in (56, 84):
        d.ellipse(box(x-3.6, 84.4, x+3.6, 91.6), fill=body, outline=INK, width=OUT_W)


def draw_rose(d, body):
    arm = path_from([((46, 88), (38, 84), (33, 78), (33, 70))])
    d.line(arm, fill=INK, width=round(9.5*K), joint="curve")
    d.line(arm, fill=body, width=round(6.2*K), joint="curve")
    stem = path_from([((33, 70), (29, 84), (29, 84), (34, 97))])
    d.line(stem, fill=STEM, width=round(3.4*K), joint="curve")
    for segs in (
        [((31, 84), (19, 77), (21, 88), (31, 84))],
        [((33, 90), (45, 83), (43, 95), (33, 90))],
    ):
        d.polygon(path_from(segs), fill=LEAF)
    d.ellipse(box(29, 69, 35, 73), fill=LEAF)
    d.ellipse(box(23, 53, 41, 71), fill=ROSE, outline=INK, width=round(2.6*K))
    # one inward spiral reads as rolled rose petals, not a bullseye disc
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
    # body fill + clipped soft-vinyl shading + outline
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
        if maltese:
            draw_heart_hug(im, d, body)
        else:
            draw_rose(d, body)
    draw_face(d, happy=signature)
    return im


out = Image.new("RGBA", (W * 2, W * 2), BG)
for idx, (maltese, signature) in enumerate(
    ((True, False), (False, False), (True, True), (False, True))
):
    out.alpha_composite(panel(maltese, signature), ((idx % 2) * W, (idx // 2) * W))

# Labels
label = ImageDraw.Draw(out)
for idx, text in enumerate(("XiaoBai / idle", "XiaoJinMao / idle",
                           "XiaoBai / heart hug", "XiaoJinMao / rose")):
    label.text(((idx % 2) * W + 12, (idx // 2) * W + 10), text, fill=(90, 90, 96, 255))

OUT.parent.mkdir(parents=True, exist_ok=True)
out.convert("RGB").save(OUT)
print("saved:", OUT)
