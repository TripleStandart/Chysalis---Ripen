#!/usr/bin/env python3
"""Generates Ripen's grass-side overlays (original art): grey grass tufts on transparency, tinted in game like the
vanilla side overlay. Level 1-3 = growing density; each level contains the tufts of the one below, so a wall that
fades from dirt to grass changes smoothly. Tiles seamlessly (tufts wrap around the edges).

Run from the repository root:  python3 tools/gen_grass_textures.py
"""
import os, random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'ripen', 'textures', 'block')
COUNTS = {1: 16, 2: 42, 3: 92}

def tufts(seed):
    rnd = random.Random(seed)
    cells = [(x, y) for y in range(0, 16, 2) for x in range(0, 16)]  # 128 cells: even spread
    rnd.shuffle(cells)
    out = []
    for cx, cy in cells:
        x, y = cx, cy + rnd.randrange(2)
        h = rnd.choice((1, 2, 2, 3))
        lean = rnd.choice((0, 0, 0, -1, 1))
        base = rnd.randint(118, 150)
        out.append((x, y, h, lean, base))
    return out

def render(ts, n):
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = img.load()
    for (x, y, h, lean, base) in ts[:n]:
        for k in range(h):  # k = 0 bottom of the blade, brighter towards the tip
            yy = (y - k) % 16
            xx = (x + (lean if k == h - 1 and h > 1 else 0)) % 16
            g = min(230, base + 28 * k + (14 if k == h - 1 else 0))
            px[xx, yy] = (g, g, g, 255)
    return img

VARIANTS = 3  # different tuft layouts per level, picked per block side

def main():
    os.makedirs(OUT, exist_ok=True)
    for v in range(VARIANTS):
        ts = tufts(20261126 + 7919 * v)
        for level, n in COUNTS.items():
            render(ts, n).save(os.path.join(OUT, f'grass_side_{level}_{v}.png'))
    for level in COUNTS:  # the unsuffixed names of 0.4.1
        old = os.path.join(OUT, f'grass_side_{level}.png')
        if os.path.exists(old):
            os.remove(old)
    print('wrote', VARIANTS * len(COUNTS), 'overlays to', os.path.normpath(OUT))

if __name__ == '__main__':
    main()
