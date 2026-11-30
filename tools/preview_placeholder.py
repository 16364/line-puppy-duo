"""Internal approximation of PlaceholderPuppyView for visual QA (not shipped)."""
from PIL import Image, ImageDraw
import math

S = 400
INK = (30, 30, 30, 255)
WHITE = (255, 255, 255, 255)
GOLD = (222, 182, 130, 255)
CORAL = (229, 115, 115, 255)
CORAL_EDGE = (199, 91, 91, 255)
TAG = (242, 201, 76, 255)
BLUSH = (255, 177, 184, 255)
TONGUE = (244, 143, 177, 255)
BODY_W = round(0.040 * S)
FACE_W = round(0.026 * S)


def bezier(p0, p1, p2, p3, n=28):
    pts = []
    for i in range(n + 1):
        u = i / n
        v = 1 - u
        pts.append((
            v*v*v*p0[0] + 3*v*v*u*p1[0] + 3*v*u*u*p2[0] + u*u*u*p3[0],
            v*v*v*p0[1] + 3*v*v*u*p1[1] + 3*v*u*u*p2[1] + u*u*u*p3[1],
        ))
    return pts

def floppy_ear(draw, cx, cy, s, sc, sign, fill):
    def P(x, y):
        return (cx + (cx + x*s - cx)*sc, cy + (cy + y*s - cy)*sc)
    p0 = P(-.20 if sign < 0 else .20, -.18)
    p1 = P(-.34 if sign < 0 else .34, -.22)
    p2 = P(-.38 if sign < 0 else .38, -.02)
    p3 = P(-.35 if sign < 0 else .35, .16)
    pts = bezier(p0, p1, p2, p3)
    p4 = P(-.34 if sign < 0 else .34, .25)
    p5 = P(-.27 if sign < 0 else .27, .24)
    p6 = P(-.25 if sign < 0 else .25, .16)
    pts += bezier(p3, p4, p5, p6)
    p7 = P(-.24 if sign < 0 else .24, .02)
    p8 = P(-.22 if sign < 0 else .22, -.08)
    pts += bezier(p6, p7, p8, p0)
    draw.polygon(pts, fill=fill)
    draw.line(pts + [pts[0]], fill=INK, width=BODY_W, joint="curve")

def canvas():
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)

def cloud(draw, cx, cy, rx, ry, bumps, amp, fill):
    pts = []
    steps = 360
    for i in range(steps + 1):
        a = i / steps * math.tau
        r = 1 + amp * math.cos(bumps * a)
        pts.append((cx + math.cos(a) * rx * r, cy + math.sin(a) * ry * r))
    draw.polygon(pts, fill=fill)
    draw.line(pts, fill=INK, width=BODY_W, joint="curve")

def rotated_ellipse(im, cx, cy, rx, ry, angle, fill, width=BODY_W):
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=fill, outline=INK, width=width)
    layer = layer.rotate(angle, center=(cx, cy), resample=Image.BICUBIC)
    im.alpha_composite(layer)

def maltese():
    im, d = canvas()
    cx = cy = S / 2
    sc = 0.97
    def X(x): return cx + (x - cx) * sc
    def Y(y): return cy + (y - cy) * sc
    d.ellipse([X(cx-.27*S), Y(cy+.36*S), X(cx+.27*S), Y(cy+.455*S)], fill=(0,0,0,34))
    rotated_ellipse(im, X(cx-.30*S), Y(cy-.14*S), .070*S*sc, .130*S*sc, 30, WHITE)
    rotated_ellipse(im, X(cx+.30*S), Y(cy-.14*S), .070*S*sc, .130*S*sc, -30, WHITE)
    cloud(d, cx, Y(cy+.19*S), .255*S*sc, .195*S*sc, 7, .022, WHITE)
    cloud(d, cx, Y(cy-.105*S), .275*S*sc, .215*S*sc, 8, .020, WHITE)
    for off in (-.17, -.055, .055, .17):
        x = cx + off*S
        d.line([x, Y(cy+.26*S), x, Y(cy+.45*S)], fill=INK, width=BODY_W)
    d.arc([X(cx+.17*S), Y(cy+.12*S), X(cx+.39*S), Y(cy+.27*S)], 205, 315, fill=INK, width=BODY_W)
    r = .022*S
    for ex in (-.095, .095):
        d.ellipse([cx+ex*S-r, cy-.115*S-r, cx+ex*S+r, cy-.115*S+r], fill=INK)
    d.ellipse([cx-.023*S, cy-.06*S, cx+.023*S, cy-.022*S], fill=INK)
    d.arc([cx-.05*S, cy-.035*S, cx+.05*S, cy+.022*S], 20, 160, fill=INK, width=FACE_W)
    for bx in (-.19, .19):
        d.ellipse([cx+bx*S-.027*S, cy-.045*S-.027*S, cx+bx*S+.027*S, cy-.045*S+.027*S], fill=BLUSH)
    return im

def golden():
    im, d = canvas()
    cx = cy = S / 2
    sc = 1.04
    def X(x): return cx + (x - cx) * sc
    def Y(y): return cy + (y - cy) * sc
    d.ellipse([X(cx-.27*S), Y(cy+.36*S), X(cx+.27*S), Y(cy+.455*S)], fill=(0,0,0,34))
    d.ellipse([X(cx-.30*S), Y(cy-.01*S), X(cx+.30*S), Y(cy+.435*S)], fill=GOLD, outline=INK, width=BODY_W)
    rotated_ellipse(im, X(cx-.27*S), Y(cy+.09*S), .085*S*sc, .210*S*sc, 6, GOLD)
    rotated_ellipse(im, X(cx+.27*S), Y(cy+.09*S), .085*S*sc, .210*S*sc, -6, GOLD)
    d.ellipse([X(cx-.285*S), Y(cy-.305*S), X(cx+.285*S), Y(cy+.145*S)], fill=GOLD, outline=INK, width=BODY_W)
    for off in (-.17, -.055, .055, .17):
        x = cx + off*S
        d.line([x, Y(cy+.26*S), x, Y(cy+.45*S)], fill=INK, width=BODY_W)
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    ld.ellipse([X(cx+.20*S), Y(cy+.10*S), X(cx+.38*S), Y(cy+.30*S)], fill=GOLD, outline=INK, width=BODY_W)
    layer = layer.rotate(-25, center=(X(cx+.28*S), Y(cy+.20*S)), resample=Image.BICUBIC)
    im.alpha_composite(layer)
    d.arc([X(cx-.215*S), Y(cy-.03*S), X(cx+.215*S), Y(cy+.195*S)], 28, 152, fill=CORAL, width=round(.055*S))
    d.arc([X(cx-.215*S), Y(cy-.03*S), X(cx+.215*S), Y(cy+.195*S)], 28, 152, fill=CORAL_EDGE, width=round(.012*S))
    d.ellipse([cx-.022*S, cy+.153*S, cx+.022*S, cy+.197*S], fill=TAG, outline=CORAL_EDGE, width=round(.012*S))
    d.arc([cx-.18*S, cy-.16*S, cx-.05*S, cy-.075*S], 202, 338, fill=INK, width=FACE_W)
    d.arc([cx+.05*S, cy-.16*S, cx+.18*S, cy-.075*S], 202, 338, fill=INK, width=FACE_W)
    d.ellipse([cx-.024*S, cy-.045*S, cx+.024*S, cy-.015*S], fill=INK)
    d.arc([cx-.06*S, cy-.005*S, cx+.06*S, cy+.055*S], 20, 160, fill=INK, width=FACE_W)
    d.rounded_rectangle([cx-.032*S, cy+.04*S, cx+.032*S, cy+.08*S], radius=.018*S, fill=TONGUE)
    for bx in (-.205, .205):
        d.ellipse([cx+bx*S-.026*S, cy-.03*S-.026*S, cx+bx*S+.026*S, cy-.03*S+.026*S], fill=BLUSH)
    return im

out = Image.new("RGBA", (S*2, S), (255, 253, 248, 255))
out.alpha_composite(maltese(), (0, 0))
out.alpha_composite(golden(), (S, 0))
out.save("/var/minis/workspace/line-puppy-duo/preview-characters.png")
print("saved")
