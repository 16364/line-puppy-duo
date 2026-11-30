"""Internal coordinate check for LinePuppyView (not shipped, not a screenshot)."""
from PIL import Image, ImageDraw
import math

D = 140
S = 4
W = D * S
INK = (30, 30, 30, 255)
WHITE = (255, 255, 255, 255)
GOLD = (222, 182, 130, 255)
BLUSH = (255, 182, 193, 153)
PINK = (255, 143, 171, 255)
CORAL = (229, 115, 115, 255)
TONGUE = (244, 143, 177, 255)
SW = round(3.2 * S)

def P(v): return v * S

def bezier(p0, p1, p2, p3, n=30):
    pts = []
    for i in range(n + 1):
        u = i / n
        v = 1 - u
        pts.append((
            v*v*v*p0[0] + 3*v*v*u*p1[0] + 3*v*u*u*p2[0] + u*u*u*p3[0],
            v*v*v*p0[1] + 3*v*v*u*p1[1] + 3*v*u*u*p2[1] + u*u*u*p3[1],
        ))
    return pts


def cloud(cx, cy, rx, ry, bumps, amp):
    pts = []
    for i in range(361):
        a = i / 360 * math.tau
        r = 1 + amp * math.cos(bumps * a)
        pts.append((P(cx + math.cos(a) * rx * r), P(cy + math.sin(a) * ry * r)))
    return pts

def draw_cloud(d, cx, cy, rx, ry, bumps, amp, fill):
    pts = cloud(cx, cy, rx, ry, bumps, amp)
    d.polygon(pts, fill=fill)
    d.line(pts + [pts[0]], fill=INK, width=SW, joint="curve")

def oval(d, cx, cy, rx, ry, fill, outline=True, width=SW):
    d.ellipse([P(cx-rx), P(cy-ry), P(cx+rx), P(cy+ry)], fill=fill, outline=INK if outline else None, width=width)

def rotated_oval(im, cx, cy, rx, ry, angle, fill):
    layer = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([P(cx-rx), P(cy-ry), P(cx+rx), P(cy+ry)], fill=fill, outline=INK, width=SW)
    # PIL angle is CCW; Android-positive angles are CW. Caller passes Android angle.
    layer = layer.rotate(-angle, center=(P(cx), P(cy)), resample=Image.BICUBIC)
    im.alpha_composite(layer)

def face(d, x_eye=60, y_eye=55, happy=False, brows=True, tongue=False, dizzy=False):
    if happy:
        for ex in (x_eye, 140 - x_eye):
            d.arc([P(ex-5), P(y_eye-3), P(ex+5), P(y_eye+4)], 200, 340, fill=INK, width=round(2.6*S))
    else:
        for ex in (x_eye, 140 - x_eye):
            d.ellipse([P(ex-2.6), P(y_eye-2.6), P(ex+2.6), P(y_eye+2.6)], fill=INK)
    if brows:
        for cx, ang in ((56, 8 if happy else 0), (84, -8 if happy else 0)):
            rad = math.radians(ang)
            dx = 3.2 * math.cos(rad)
            dy = 3.2 * math.sin(rad)
            d.line([(P(cx-dx), P(45-dy)), (P(cx+dx), P(45+dy))], fill=INK, width=round(2.1*S))
    d.ellipse([P(67.5), P(61), P(72.5), P(65)], fill=INK)
    d.arc([P(64), P(63), P(76), P(70)], 20, 160, fill=INK, width=round(2.6*S))
    if tongue:
        d.rounded_rectangle([P(67), P(68), P(73), P(72)], radius=P(2), fill=TONGUE)
    d.ellipse([P(48), P(62), P(56), P(66)], fill=BLUSH)
    d.ellipse([P(84), P(62), P(92), P(66)], fill=BLUSH)

def maltese():
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    # arms behind head/body
    left = bezier((52,90),(50,62),(54,40),(64,28))
    right = bezier((88,90),(90,62),(86,40),(76,28))
    left = [(P(x), P(y)) for x, y in left]
    right = [(P(x), P(y)) for x, y in right]
    d.line(left, fill=INK, width=round(5.4*S), joint="curve")
    d.line(left, fill=WHITE, width=round(2.2*S), joint="curve")
    d.line(right, fill=INK, width=round(5.4*S), joint="curve")
    d.line(right, fill=WHITE, width=round(2.2*S), joint="curve")

    d.ellipse([P(42), P(123.5), P(98), P(130)], fill=(0, 0, 0, 34))
    rotated_oval(im, 44, 48, 7, 12, -22, WHITE)
    rotated_oval(im, 96, 48, 7, 12, 22, WHITE)
    draw_cloud(d, 70, 100, 26.5, 22.5, 9, .040, WHITE)
    draw_cloud(d, 70, 59, 28.5, 24.5, 10, .045, WHITE)
    for off in (-18, -6, 6, 18):
        d.line([P(70+off), P(108), P(70+off), P(126)], fill=INK, width=SW)
    d.arc([P(88), P(88), P(106), P(104)], 210, 320, fill=INK, width=SW)
    face(d, happy=True, brows=True)
    for cx in (66, 74):
        d.ellipse([P(cx-3.2), P(27-3.2), P(cx+3.2), P(27+3.2)], fill=WHITE, outline=INK, width=round(1.6*S))
    pts=[]
    for deg in range(0, 361, 6):
        a=math.radians(deg)
        x=16*math.sin(a)**3
        y=-(13*math.cos(a)-5*math.cos(2*a)-2*math.cos(3*a)-math.cos(4*a))
        pts.append((P(70+x*0.30*1.35), P(21+y*0.30*1.35)))
    d.polygon(pts, fill=PINK, outline=INK)
    return im

def golden():
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([P(42), P(123.5), P(98), P(130)], fill=(0, 0, 0, 34))
    # body
    oval(d, 70, 101, 29, 23, GOLD)
    # ears behind head
    rotated_oval(im, 42, 70, 8.5, 23, 8, GOLD)
    rotated_oval(im, 98, 70, 8.5, 23, -8, GOLD)
    # head
    oval(d, 70, 59, 29, 26, GOLD)
    # collar
    d.arc([P(54), P(78), P(86), P(94)], 25, 155, fill=INK, width=round(6.2*S))
    d.arc([P(54), P(78), P(86), P(94)], 25, 155, fill=CORAL, width=round(4.2*S))
    d.ellipse([P(67), P(86), P(73), P(92)], fill=(255, 209, 102, 255), outline=INK, width=round(1.2*S))
    for off in (-18, -6, 6, 18):
        d.line([P(70+off), P(108), P(70+off), P(126)], fill=INK, width=SW)
    # tail
    d.ellipse([P(90), P(92), P(106), P(104)], fill=GOLD, outline=INK, width=SW)
    face(d, happy=False, brows=False, tongue=True)
    return im

out = Image.new("RGBA", (W*2, W), (255, 253, 248, 255))
out.alpha_composite(maltese(), (0, 0))
out.alpha_composite(golden(), (W, 0))
out.save("/var/minis/workspace/line-puppy-duo/preview-phase2.png")
print("saved")
