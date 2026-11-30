#!/usr/bin/env python3
"""Reproduce the v1.3.2 cutouts from the two original reference images.

The reference PNGs store the transparency checkerboard as OPAQUE grey/white
pixels, and XiaoBai's body is pure white.  A plain colour-key would delete the
white body, so we instead:
  1. build a barrier mask from dark ink / coloured pixels,
  2. close small gaps with a morphological close (ink outlines are hand-drawn
     and not perfectly closed),
  3. flood-fill the bright checkerboard from the image border and drop it.

Result: the character (including the pure-white body) is kept pixel-for-pixel.
"""
import sys
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / "tools" / "raw"
OUT = ROOT / "app" / "src" / "main" / "assets" / "img"


def cutout(src_name: str, dst_name: str, kernel: int = 7) -> None:
    im = Image.open(RAW / src_name).convert("RGBA")
    arr = np.array(im)
    r, g, b = arr[..., 0].astype(int), arr[..., 1].astype(int), arr[..., 2].astype(int)
    mx = np.maximum(np.maximum(r, g), b)
    mn = np.minimum(np.minimum(r, g), b)

    # barrier = dark ink or coloured artwork (beige body / pink heart / flower)
    barrier = (mx < 175) | ((mx - mn) > 16)
    barrier_img = Image.fromarray((barrier * 255).astype("uint8"))
    closed = np.array(
        barrier_img.filter(ImageFilter.MaxFilter(kernel)).filter(ImageFilter.MinFilter(kernel))
    ) > 127

    # traversable = non-barrier + bright grey (checkerboard or white body)
    traversable = (~closed) & (mn >= 222)
    h, w = traversable.shape
    seen = np.zeros((h, w), bool)
    q = deque()

    def push(x: int, y: int) -> None:
        if 0 <= x < w and 0 <= y < h and not seen[y, x] and traversable[y, x]:
            seen[y, x] = True
            q.append((x, y))

    for x in range(w):
        push(x, 0)
        push(x, h - 1)
    for y in range(h):
        push(0, y)
        push(w - 1, y)
    while q:
        x, y = q.popleft()
        push(x - 1, y)
        push(x + 1, y)
        push(x, y - 1)
        push(x, y + 1)

    out = np.zeros_like(arr)
    out[..., 3] = 0
    keep = ~seen
    out[keep] = arr[keep]
    result = Image.fromarray(out)
    bbox = result.getbbox()
    if bbox:
        result = result.crop(bbox)
    OUT.mkdir(parents=True, exist_ok=True)
    result.save(OUT / dst_name)
    print(f"{src_name} -> {dst_name}: kept={keep.sum()}, size={result.size}")


if __name__ == "__main__":
    cutout("maltese.png", "puppy_maltese.png")
    cutout("retriever.png", "puppy_retriever.png")
    print("Done. Output:", OUT)
