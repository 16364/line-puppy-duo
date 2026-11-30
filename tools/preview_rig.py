"""Visual QA for PuppyRigRenderer geometry (not shipped)."""
from PIL import Image, ImageDraw, ImageFilter, ImageChops
import math

S = 140
K = 4
W = S * K
INK = (30, 30, 30, 255)
WHITE = (255, 255, 255, 255)
WHITE_SHADE = (240, 242, 245, 255)
GOLD = (222, 182, 130, 255)
GOLD_SHADE = (201, 158, 103, 255)
BLUSH = (255, 182, 193, 153)
CORAL = (229, 115, 115, 255)
TONGUE = (255, 182, 193, 255)
OUT = round(1.68 * K)
FACE = round(2.2 * K)

def P(v): return v * K

def silhouette_points(wave):
    cx, cy, rx, ry = 70, 63, 28, 38.5
    pts = []
    for i in range(361):
        a = i / 360 * math.tau
        scale = 1 + .055 * math.sin(a) + (.050 * math.cos(7 * a) if wave else 0)
        pts.append((P(cx + math.cos(a) * rx * scale), P(cy + math.sin(a) * ry * scale)))
    return pts

def silhouette(target, pts, fill, shade, extra=()):
    mask = Image.new("L", (W, W), 0)
    md = ImageDraw.Draw(mask)
    md.polygon(pts, fill=255)
    for (x0, y0, x1, y1) in extra:
        md.ellipse([P(x0), P(y0), P(x1), P(y1)], fill=255)
    layer = Image.new("RGBA", (W, W), fill)
    target.alpha_composite(Image.composite(layer, Image.new("RGBA", (W, W), (0,0,0,0)), mask))
    # 2-band lower shade clipped to silhouette
    shade_layer = Image.new("RGBA", (W, W), (0,0,0,0))
    sd = ImageDraw.Draw(shade_layer)
    sd.ellipse([P(38), P(78), P(102), P(106)], fill=(shade[0], shade[1], shade[2], 90))
    target.alpha_composite(Image.composite(shade_layer, Image.new("RGBA", (W, W), (0,0,0,0)), mask))
    # outline
    edge = ImageChops.subtract(mask, mask.filter(ImageFilter.MinFilter(9))).filter(ImageFilter.MaxFilter(5))
    target.alpha_composite(Image.composite(Image.new("RGBA", (W, W), INK), Image.new("RGBA", (W, W), (0,0,0,0)), edge))

def capsule(d, rootx, rooty, length, width, angle, fill):
    # local +y runs from root; rotate around root
    a = math.radians(angle)
    def R(x, y):
        return (P(rootx) + x * math.cos(a) - y * math.sin(a), P(rooty) + x * math.sin(a) + y * math.cos(a))
    # approximate rounded rect by thick line with round caps
    end = R(0, length)
    d.line([(P(rootx), P(rooty)), end], fill=INK, width=round(width * K))
    d.line([(P(rootx), P(rooty)), end], fill=fill, width=round((width - 3.4) * K))

def legs(d, fill):
    for x in (58, 66, 74, 82):
        d.line([(P(x), P(99)), (P(x), P(126))], fill=INK, width=round(7.6 * K))
        d.line([(P(x), P(99)), (P(x), P(126))], fill=fill, width=round(4.2 * K))

def face(d, happy=False):
    for x in (63.65, 76.35):
        if happy:
            d.arc([P(x-4.6), P(55.2), P(x+4.6), P(61.4)], 200, 340, fill=INK, width=FACE)
        else:
            d.ellipse([P(x-2.9), P(55.1), P(x+2.9), P(60.9)], fill=INK)
    d.ellipse([P(67.8), P(58.8), P(72.2), P(63.2)], fill=INK)
    # w mouth
    d.arc([P(64), P(65), P(70), P(70)], 20, 95, fill=INK, width=FACE)
    d.arc([P(70), P(65), P(76), P(70)], 85, 160, fill=INK, width=FACE)
    d.ellipse([P(52), P(62), P(60), P(66.8)], fill=BLUSH)
    d.ellipse([P(80), P(62), P(88), P(66.8)], fill=BLUSH)

def maltese():
    im = Image.new("RGBA", (W, W), (0,0,0,0))
    d = ImageDraw.Draw(im)
    legs(d, WHITE)
    # cloud tail
    tail = []
    for i in range(37):
        a = i / 36 * math.tau
        r = 1 + .10 * math.cos(6 * a)
        tail.append((P(98 + math.cos(a) * 8 * r), P(95 + math.sin(a) * 7 * r)))
    d.polygon(tail, fill=WHITE)
    d.line(tail + [tail[0]], fill=INK, width=OUT)
    silhouette(im, silhouette_points(True), WHITE, WHITE_SHADE,
               extra=((44, 24, 56, 46), (84, 24, 96, 46)))
    face(d, happy=True)
    return im

def golden():
    im = Image.new("RGBA", (W, W), (0,0,0,0))
    d = ImageDraw.Draw(im)
    # long ears
    left = [(52,50),(42,52),(36,62),(36,74),(40,91),(46,91),(52,91),(54,84),(54,74),(54,64)]
    right = [(88,50),(98,52),(104,62),(104,74),(100,91),(94,91),(88,91),(86,84),(86,74),(86,64)]
    # draw as smooth polygon approximation
    d.polygon([(P(x), P(y)) for x, y in left], fill=GOLD, outline=INK, width=OUT)
    d.polygon([(P(x), P(y)) for x, y in right], fill=GOLD, outline=INK, width=OUT)
    legs(d, GOLD)
    # blunt tail
    capsule(d, 94, 101, 16, 7, -160, GOLD)
    silhouette(im, silhouette_points(False), GOLD, GOLD_SHADE)
    # collar
    d.line([(P(54), P(79)), (P(86), P(79))], fill=INK, width=round(5.2*K))
    d.line([(P(54), P(79)), (P(86), P(79))], fill=CORAL, width=round(3.0*K))
    face(d, happy=False)
    return im

out = Image.new("RGBA", (W*2, W), (255, 251, 245, 255))
out.alpha_composite(maltese(), (0,0))
out.alpha_composite(golden(), (W,0))
out.save("/var/minis/workspace/line-puppy-duo/preview-rig.png")
print("saved")
