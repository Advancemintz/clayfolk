"""Draws the textures of the Underclay's blocks and items. Everything is made here from numbers; nothing is copied."""
import os
import sys
import numpy as np
from PIL import Image

OUT = sys.argv[1]
N = 16


def rng(name):
    return np.random.default_rng(abs(hash(name)) % (2 ** 32) if False else sum(ord(c) * (i + 7) for i, c in enumerate(name)))


def tile_noise(r, scale):
    """Smooth noise that repeats at the edges, from -1 to 1."""
    g = r.random((scale, scale))
    big = np.zeros((N, N))
    for y in range(N):
        for x in range(N):
            fx, fy = x * scale / N, y * scale / N
            x0, y0 = int(fx), int(fy)
            tx, ty = fx - x0, fy - y0
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a, b = g[y0 % scale, x0 % scale], g[y0 % scale, (x0 + 1) % scale]
            c, d = g[(y0 + 1) % scale, x0 % scale], g[(y0 + 1) % scale, (x0 + 1) % scale]
            big[y, x] = (a + tx * (b - a)) * (1 - ty) + (c + tx * (d - c)) * ty
    return big * 2 - 1


def clay(name, base, blotch=0.10, grain=0.05, scale=4):
    """The look of anything made of clay: soft blotches and a fine grain."""
    r = rng(name)
    v = 1 + blotch * tile_noise(r, scale) + blotch * 0.5 * tile_noise(r, 8) + grain * (r.random((N, N)) * 2 - 1)
    return np.clip(np.array(base, float)[None, None, :] * v[:, :, None], 0, 255)


def mix(img, colour, mask):
    return img * (1 - mask[:, :, None]) + np.array(colour, float)[None, None, :] * mask[:, :, None]


MADE = set()


def save(name, img, alpha=None, kind='block'):
    MADE.add(name)
    a = np.full((N, N), 255.0) if alpha is None else alpha
    Image.fromarray(np.dstack([np.clip(img, 0, 255), a]).astype(np.uint8), 'RGBA').save(f'{OUT}/{kind}/{name}.png')


# The land below takes its colours from the clay of the world above: CLAY is the middle of that block. What is wet is
# darker, what dries is paler and a little warmer, what grows on it leans to green, and what is baked has the colour
# clay bakes to above. The rare clays keep colours of their own.
UMBER, CLAY = (138, 78, 50), (160, 166, 179)
MARL, COIL, TURF, REED = (126, 132, 146), (134, 142, 160), (128, 152, 150), (126, 152, 150)
LEATHERHARD, BONEDRY, BONEDRY_CRACK = (184, 178, 172), (226, 228, 232), (146, 152, 166)

save('umber', clay('umber', UMBER, 0.13, 0.07))
save('baked_umber', clay('baked', (163, 95, 60), 0.05, 0.03, 2))

# Bricks: three courses, joints that do not line up.
b = clay('bricks', (124, 62, 44), 0.08, 0.06)
mortar = np.zeros((N, N))
for row in range(4):
    mortar[row * 4 + 3, :] = 1
    for x in range(N):
        if (x + (4 if row % 2 else 0)) % 8 == 7:
            mortar[row * 4:row * 4 + 3, x] = 1
shade = np.zeros((N, N))
for row in range(4):
    shade[row * 4, :] = 0.12
    shade[row * 4 + 2, :] = -0.10
b = b * (1 + shade[:, :, None])
save('umber_bricks', mix(b, (84, 52, 42), mortar * 0.9))


def streaks(name, base, colour, much):
    r = rng(name)
    img = clay(name, base, 0.07, 0.04)
    m = np.zeros((N, N))
    for _ in range(much):
        x, y, w = r.integers(0, N), r.integers(0, N), r.integers(4, 9)
        for i in range(w):
            m[(y + i // 3) % N, (x + i) % N] = 0.55 + 0.4 * r.random()
            if r.random() < 0.3:
                m[(y + i // 3 + 1) % N, (x + i) % N] = 0.4
    return mix(img, colour, m)


save('streaked_clay', streaks('streaked', CLAY, UMBER, 6))
wet = streaks('seep', (122, 128, 146), (132, 70, 44), 8)
r = rng('gloss')
gloss = (tile_noise(r, 4) > 0.45) * 0.35
save('seep', mix(wet, (214, 222, 235), gloss))

save('marl', clay('marl', MARL, 0.07, 0.05) * (1 + 0.04 * np.sin(np.arange(N) * 1.3)[:, None, None]))

# Coiled clay: ropes of clay laid on each other, and a spiral where one is cut through.
GREEN = COIL
c = clay('coil', GREEN, 0.05, 0.04)
band = np.array([0.16, 0.06, -0.06, -0.24] * 4)
save('coiled_clay', c * (1 + band[:, None, None]))
top = clay('coil_top', GREEN, 0.04, 0.03)
sp = np.zeros((N, N))
for i in range(400):
    t = i / 400 * 5.5 * np.pi
    rad = 0.5 + t * 0.42
    x, y = 7.5 + rad * np.cos(t), 7.5 + rad * np.sin(t)
    if 0 <= x < N and 0 <= y < N:
        sp[int(y), int(x)] = 1
save('coiled_clay_top', top * (1 - 0.26 * sp[:, :, None]))

# Turf.
turf = clay('turf', TURF, 0.12, 0.08)
r = rng('tufts')
tuft = (r.random((N, N)) < 0.12) * 0.18
save('clay_turf_top', turf * (1 + tuft[:, :, None]))
side = clay('marl', MARL, 0.07, 0.05) * (1 + 0.04 * np.sin(np.arange(N) * 1.3)[:, None, None])
m = np.zeros((N, N))
for x in range(N):
    depth = 2 + int(r.integers(0, 3))
    m[:depth, x] = 1
save('clay_turf_side', mix(side, TURF, m) * (1 + 0.1 * (r.random((N, N, 1)) - 0.5) * m[:, :, None]))

# Leatherhard: firm and smooth, with the marks of a tool.
l = clay('leather', LEATHERHARD, 0.05, 0.03, 2)
marks = np.zeros((N, N))
for y in (3, 9, 13):
    marks[y, :] = -0.07
    marks[(y + 1) % N, :] = 0.05
save('leatherhard', l * (1 + marks[:, :, None]))

# Bone dry: pale, and cracked like a dry lake.
d = clay('bonedry', BONEDRY, 0.04, 0.03)
r = rng('cracks')
pts = r.random((7, 2)) * N
best = np.full((N, N), 99.0)
second = np.full((N, N), 99.0)
for y in range(N):
    for x in range(N):
        ds = sorted(min(abs(x - px), N - abs(x - px)) ** 2 + min(abs(y - py), N - abs(y - py)) ** 2 for px, py in pts)
        best[y, x], second[y, x] = ds[0] ** 0.5, ds[1] ** 0.5
edge = (second - best) < 0.9
save('bonedry', mix(d, BONEDRY_CRACK, edge * 0.8))

# Shards: bits of pots of every colour of fired clay.
r = rng('shards')
pts = r.random((22, 2)) * N
cols = [(176, 98, 58), (150, 84, 52), (198, 122, 70), (128, 66, 48), (186, 140, 100), (160, 104, 80)]
img = np.zeros((N, N, 3))
gap = np.zeros((N, N))
for y in range(N):
    for x in range(N):
        ds = sorted((min(abs(x - px), N - abs(x - px)) ** 2 + min(abs(y - py), N - abs(y - py)) ** 2, i) for i, (px, py) in enumerate(pts))
        img[y, x] = cols[ds[0][1] % len(cols)]
        gap[y, x] = 1.0 if ds[1][0] ** 0.5 - ds[0][0] ** 0.5 < 0.55 else 0
img = img * (1 + 0.08 * (r.random((N, N, 1)) - 0.5))
save('shards', mix(img, (74, 50, 40), gap * 0.85))

# Grog: clay with grit in it.
g = clay('grog', (128, 112, 98), 0.07, 0.05)
r = rng('grit')
light = (r.random((N, N)) < 0.10) * 1.0
dark = (r.random((N, N)) < 0.09) * 1.0
save('grog', mix(mix(g, (214, 196, 170), light * 0.8), (62, 50, 44), dark * 0.8))

# Ironclay: dark, red and heavy.
ic = clay('ironclay', (112, 44, 36), 0.12, 0.06)
r = rng('iron')
fleck = (r.random((N, N)) < 0.07) * 1.0
save('ironclay', mix(ic, (52, 36, 40), fleck * 0.75))

# Kaolin: white, with a breath of blue.
k = clay('kaolin', (240, 238, 232), 0.03, 0.015)
r = rng('veins')
vein = np.abs(tile_noise(r, 4)) < 0.08
save('kaolin', mix(k, (196, 206, 222), vein * 0.35))

# Taproot.
bark = clay('root', (104, 78, 56), 0.06, 0.05)
r = rng('bark')
fib = np.zeros(N)
for x in range(N):
    fib[x] = (-0.16 if r.random() < 0.3 else 0.07 if r.random() < 0.3 else 0)
save('taproot', bark * (1 + fib[None, :, None]))
end = clay('root_top', (140, 108, 78), 0.04, 0.03)
yy, xx = np.mgrid[0:N, 0:N]
ring = np.sqrt((xx - 7.5) ** 2 + (yy - 7.5) ** 2)
rings = ((ring.astype(int) % 3) == 0) * -0.14
rim = (np.maximum(np.abs(xx - 7.5), np.abs(yy - 7.5)) > 6.6)
save('taproot_top', mix(end * (1 + rings[:, :, None]), (104, 78, 56), rim * 1.0))

# The crack, from above: rock with umber in it. Inside it is dark, and warm at the far end.
rock = clay('crack', (112, 100, 92), 0.10, 0.07)
r = rng('crackveins')
v = np.abs(tile_noise(r, 4)) < 0.10
save('crack', mix(rock, UMBER, v * 0.8))
inside = np.zeros((N, N, 3))
for y in range(N):
    for x in range(N):
        glow = max(0, 1 - np.hypot(x - 7.5, y - 9) / 9)
        inside[y, x] = np.array((30, 18, 14)) + np.array((225, 130, 40)) * glow ** 1.6
save('crack_inside', inside)

# The same door from below: daylight coming through.
r = rng('light')
lt = np.zeros((N, N, 3))
sw = tile_noise(r, 4)
for y in range(N):
    for x in range(N):
        lt[y, x] = np.array((255, 240, 200)) * (0.9 + 0.1 * sw[y, x])
save('crack_light', lt, np.clip(190 + 50 * sw, 120, 255))

# Reeds: thin stalks with a knob on top, on nothing.
r = rng('reed')
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
for x, top in ((2, 5), (5, 1), (8, 6), (10, 3), (13, 7)):
    lean = int(r.integers(-1, 2))
    for y in range(top, N):
        px = x + (lean if y < top + 4 else 0)
        px = min(N - 1, max(0, px))
        shadev = 0.85 + 0.3 * r.random()
        img[y, px] = np.array(REED) * shadev
        al[y, px] = 255
    for dy in range(3):
        px = min(N - 1, max(0, x + lean))
        img[top + dy, px] = np.array((150, 110, 78)) * (1 - 0.1 * dy)
        al[top + dy, px] = 255
        if px + 1 < N and dy == 1:
            img[top + dy, px + 1] = (132, 96, 68)
            al[top + dy, px + 1] = 255
save('clay_reed', img, al)

# ---- What is made of the four clays ----
# For each: the soft clay, the same baked, a darker brick, and what lies between bricks.
PALETTE = {
    'umber': (UMBER, (163, 95, 60), (124, 62, 44), (84, 52, 42)),
    'grog': ((128, 112, 98), (178, 150, 116), (160, 132, 102), (92, 76, 62)),
    'ironclay': ((112, 44, 36), (92, 36, 34), (100, 40, 38), (44, 24, 28)),
    'kaolin': ((240, 238, 232), (244, 246, 250), (232, 236, 244), (170, 182, 204)),
}


def speckle(name, img, light, dark, much=0.09):
    r = rng(name)
    a = (r.random((N, N)) < much) * 0.8
    b2 = (r.random((N, N)) < much) * 0.8
    return mix(mix(img, light, a), dark, b2)


def bricks(name, base, joint):
    """Four courses, with joints that do not line up."""
    img = clay(name, base, 0.08, 0.06)
    mortar = np.zeros((N, N))
    shade = np.zeros((N, N))
    for row in range(4):
        mortar[row * 4 + 3, :] = 1
        shade[row * 4, :] = 0.12
        shade[row * 4 + 2, :] = -0.10
        for x in range(N):
            if (x + (4 if row % 2 else 0)) % 8 == 7:
                mortar[row * 4:row * 4 + 3, x] = 1
    return mix(img * (1 + shade[:, :, None]), joint, mortar * 0.9)


def tiles(name, base, joint):
    """Four square tiles, each a little raised in the middle and each its own shade."""
    r = rng(name)
    img = clay(name, base, 0.05, 0.04)
    grout = np.zeros((N, N))
    shade = np.zeros((N, N))
    for ty in range(2):
        for tx in range(2):
            own = 0.10 * (r.random() - 0.5)
            for y in range(8):
                for x in range(8):
                    edge = 0.13 if (x == 0 or y == 0) else -0.12 if (x == 6 or y == 6) else 0
                    shade[ty * 8 + y, tx * 8 + x] = own + edge
            grout[ty * 8 + 7, :] = 1
            grout[:, tx * 8 + 7] = 1
    return mix(img * (1 + shade[:, :, None]), joint, grout * 0.9)


def ball_item(col, rim, glint):
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    r = rng('ball')
    for y in range(N):
        for x in range(N):
            dist = np.hypot(x - 7.5, y - 8)
            if dist < 5.6:
                lightv = 1.0 + 0.32 * ((7.5 - x) + (8 - y)) / 8 + 0.06 * (r.random() - 0.5)
                img[y, x] = np.array(rim) if dist > 4.6 else np.array(col) * lightv
                al[y, x] = 255
    img[5, 5] = img[5, 6] = glint
    return img, al


def slab_item(top, side, rim, high, name):
    """A slab that leans, seen a little from above: a brick if it is high, a tile if it is not."""
    r = rng(name)
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    y0, y1 = (5, 12) if high else (6, 11)
    for y in range(N):
        for x in range(N):
            u, w = x - 1.5 + (y - 8) * 0.35, y
            if 0 <= u < 13 and y0 <= w < y1:
                col = np.array(top if w < y1 - (5 if high else 2) else side) * (1 + 0.06 * (r.random() - 0.5))
                if u < 1 or u >= 12 or w == y0 or w == y1 - 1:
                    col = np.array(rim)
                img[y, x] = col
                al[y, x] = 255
    return img, al


def darker(c, by):
    return tuple(int(v * by) for v in c)


for name, (soft, baked, brick, joint) in PALETTE.items():
    grit = name == 'grog'
    if name != 'umber':
        hard = clay('baked_' + name, baked, 0.05, 0.03, 2)
        if grit:
            hard = speckle('baked_grit', hard, (220, 204, 180), (70, 58, 52), 0.07)
        if name == 'kaolin':
            # Porcelain: smooth, with a sheen across it.
            hard = hard * (1 + 0.035 * np.sin((np.arange(N)[None, :] + np.arange(N)[:, None]) * 0.8)[:, :, None])
        save('baked_' + name, hard)
        bk = bricks(name + '_bricks', brick, joint)
        save(name + '_bricks', speckle('brick_grit', bk, (214, 198, 174), (66, 54, 48), 0.05) if grit else bk)
    tl = tiles(name + '_tiles', baked if name != 'ironclay' else (106, 42, 38), joint)
    save(name + '_tiles', speckle('tile_grit', tl, (220, 204, 180), (70, 58, 52), 0.05) if grit else tl)
    # In the hand: soft things are dull and round at the edge, baked ones have a hard rim and a light top.
    img, al = ball_item(soft, darker(soft, 0.6), tuple(min(255, int(v * 1.4)) for v in soft))
    save(name + '_ball', img, al, 'item')
    img, al = slab_item(tuple(min(255, int(v * 1.1)) for v in baked), darker(baked, 0.88), darker(brick, 0.62), True, name + 'brick')
    save(name + '_brick', img, al, 'item')
    img, al = slab_item(soft, darker(soft, 0.9), darker(soft, 0.78), False, name + 'rawtile')
    save('raw_' + name + '_tile', img, al, 'item')
    img, al = slab_item(tuple(min(255, int(v * 1.12)) for v in baked), darker(baked, 0.85), darker(brick, 0.6), False, name + 'tile')
    save(name + '_tile', img, al, 'item')

# Loops: a ring of baked clay on a stick, held like a shovel.
for name, (soft, baked, brick, joint) in PALETTE.items():
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    for i in range(8):
        # The stick, from the lower left to the middle.
        x, y = 1 + i, 14 - i
        for dx, dy, col in ((0, 0, (137, 103, 39)), (1, 0, (104, 78, 30)), (0, -1, (73, 54, 21))):
            if i < 7 or (dx, dy) == (0, 0):
                img[y + dy, x + dx] = col
                al[y + dy, x + dx] = 255
    rim = darker(brick, 0.6)
    lit = tuple(min(255, int(v * 1.15)) for v in baked)
    for y in range(N):
        for x in range(N):
            # A ring that is pointed where it meets the stick.
            d = np.hypot(x - 10.5, y - 5.5)
            if 2.3 <= d < 4.6 or (7 <= x <= 8 and 8 <= y <= 9):
                img[y, x] = rim if d >= 3.9 or d < 2.9 else (lit if x + y < 16 else baked)
                al[y, x] = 255
    save(name + '_loop', img, al, 'item')

# The kiln: umber brick, sooty towards the top, with a fire mouth in front and a hole on top.
UB, UJ = PALETTE['umber'][2], PALETTE['umber'][3]
soot = np.linspace(0.45, 0.0, N)[:, None] ** 2
side = bricks('kiln_side', UB, UJ)
save('kiln_side', mix(side, (40, 30, 28), np.repeat(soot, N, axis=1)))
for lit in (False, True):
    front = mix(bricks('kiln_side', UB, UJ), (40, 30, 28), np.repeat(soot, N, axis=1))
    for y in range(9, N):
        for x in range(4, 12):
            # An arch, with a rim of brick set on end.
            inside = 5 <= x <= 10 and (y >= 12 or (y == 11 and 5 <= x <= 10) or (y == 10 and 6 <= x <= 9))
            rim = not inside and ((y >= 11 and x in (4, 11)) or (y == 10 and x in (5, 10)) or (y == 9 and 6 <= x <= 9))
            if rim:
                front[y, x] = darker(UB, 1.25 if (x + y) % 2 else 0.8)
            if inside:
                deep = (y - 10) / 5
                front[y, x] = np.array((255, 150 + 60 * deep, 40 + 60 * deep)) * (0.85 + 0.15 * ((x * 7 + y * 3) % 3) / 2) if lit else np.array((26, 20, 20)) * (1 + 0.5 * deep)
    if lit:
        # The heat shows on the brick over the mouth.
        for y in range(6, 10):
            for x in range(3, 13):
                front[y, x] = front[y, x] * 0.8 + np.array((230, 110, 40)) * 0.2
    save('kiln_front_on' if lit else 'kiln_front', front)
top = bricks('kiln_top', UB, UJ)
for y in range(N):
    for x in range(N):
        d = max(abs(x - 7.5), abs(y - 7.5))
        if d < 2:
            top[y, x] = (18, 14, 14)
        elif d < 3:
            top[y, x] = (48, 34, 30)
save('kiln_top', top)

# ---- Armour of baked tiles: what lies in the hand and what is worn, each whole, cracked and crazed ----
SHAPES = {
    'helmet': ['', '', '', '....########', '...##########', '..############', '..############', '..############', '..############', '..############', '..####....####', '..###......###', '..###......###'],
    'chestplate': ['', '..###......###', '.####......####', '.#####....#####', '.##############', '.##############', '..############', '...##########', '...##########', '...##########', '...##########', '...##########',
                   '...##########', '....########'],
    'leggings': ['', '...##########', '...##########', '...##########', '...####..####', '...###....###', '...###....###', '...###....###', '...###....###', '...###....###', '...###....###', '...###....###', '...###....###'],
    'boots': ['', '', '', '..####....####', '..####....####', '..####....####', '..####....####', '..####....####', '.#####....#####', '.#####....#####', '.#####....#####'],
}


def crack_lines(name, on, lines, long):
    """Crooked lines over what is there. Each starts somewhere on it and wanders."""
    r = rng(name)
    h, w = on.shape
    out = np.zeros((h, w))
    ys, xs = np.nonzero(on)
    for _ in range(lines):
        i = r.integers(len(ys))
        y, x = int(ys[i]), int(xs[i])
        dy, dx = [(1, 1), (1, -1), (-1, 1), (1, 0)][r.integers(4)]
        for _ in range(long):
            if not (0 <= y < h and 0 <= x < w) or not on[y, x]:
                break
            out[y, x] = 1
            if r.random() < 0.5:
                x += dx
            else:
                y += dy
            if r.random() < 0.2:
                dx = -dx
    return out


def worn_look(name, img, on, look, crack=(30, 22, 20)):
    """Cracks for the second look. More of them for the third, a duller colour, and bits gone."""
    al = on * 255.0
    if look == 0:
        return img, al
    area = int(on.sum())
    chips = max(2, area // 60)
    lines = crack_lines(name, on, max(2, area // 60) if look == 1 else max(4, area // 28), 9)
    if look == 2:
        img = img * 0.93 + np.array((120, 112, 104)) * 0.07
        r = rng(name + 'chips')
        ys, xs = np.nonzero(on)
        for _ in range(chips):
            i = r.integers(len(ys))
            al[ys[i], xs[i]] = 0
            lines[max(0, ys[i] - 1):ys[i] + 2, max(0, xs[i] - 1):xs[i] + 2] = np.maximum(lines[max(0, ys[i] - 1):ys[i] + 2, max(0, xs[i] - 1):xs[i] + 2], 0.5)
    return mix(img, crack, lines * 0.85), al


def tiled(name, h, w, base, joint, on, step=4):
    """Small tiles laid over a shape, lit from the top left."""
    r = rng(name)
    img = np.zeros((h, w, 3))
    own = r.random((h // step + 2, w // step + 2))
    for y in range(h):
        for x in range(w):
            c = np.array(base, float) * (0.94 + 0.12 * own[y // step, x // step] + 0.03 * (r.random() - 0.5))
            if x % step == step - 1 or y % step == step - 1:
                c = c * 0.45 + np.array(joint, float) * 0.55
            elif x % step == 0 or y % step == 0:
                c = c * 1.1
            img[y, x] = c
    return img


def studs(img, on, step, colour):
    """Ironclay: a stud in the middle of every other plate."""
    h, w = on.shape
    for y in range(step // 2, h, step):
        for x in range(step // 2 + (y // step % 2) * step, w, step * 2):
            if on[y, x]:
                img[y, x] = colour
    return img


def lined(img, on, colour, much=0.5):
    """Porcelain: a thin line of blue just inside the edge of every piece, as on a plate."""
    edge = on & ~(np.roll(on, 1, 0) & np.roll(on, -1, 0) & np.roll(on, 1, 1) & np.roll(on, -1, 1))
    inner = on & ~edge
    second = inner & ~(np.roll(inner, 1, 0) & np.roll(inner, -1, 0) & np.roll(inner, 1, 1) & np.roll(inner, -1, 1))
    return mix(img, colour, second * much)


def glaze_over(new, img, al, step, bare):
    """What is laid over a glazed piece and takes the colour of the glaze: the faces of the tiles. The joints, the rims,
    the cracks and what `bare` names stay clay. `new` is the piece before it was worn: where it has grown darker, it cracked."""
    h, w = al.shape
    ys, xs = np.mgrid[0:h, 0:w]
    lum, was = img.mean(axis=2), new.mean(axis=2)
    face = (al > 0) & ~bare & (xs % step != step - 1) & (ys % step != step - 1) & (lum >= was * 0.8)
    mid = np.median(was[face]) if face.any() else 1
    grey = np.clip(was / mid, 0.72, 1.1) * 228
    return np.dstack([grey, grey, grey]), face * 255.0


# Ironclay is laid in larger plates with studs. Porcelain is all but smooth, with a blue line.
STEP = {'umber': (3, 4), 'grog': (3, 4), 'ironclay': (4, 5), 'kaolin': (3, 4), 'first_clay': (4, 5)}
STUD, LINE = (150, 96, 84), (70, 104, 176)
# First clay is nearly black. Its cracks are pale, and small lights sit in it as they do in the clay.
CRACK = {'first_clay': (150, 140, 200)}
SPARKS = [(255, 226, 150), (150, 232, 220), (238, 170, 200), (210, 214, 255), (176, 150, 255)]


def sparks(name, img, on, one_in):
    """First clay: here and there a small light."""
    r = rng(name + 'sparks')
    ys, xs = np.nonzero(on)
    for _ in range(max(2, len(ys) // one_in)):
        i = r.integers(len(ys))
        img[ys[i], xs[i]] = np.array(SPARKS[r.integers(len(SPARKS))]) * 0.85
    return img


def armour_of(c, base, joint):
    for piece, rows in SHAPES.items():
        on = np.zeros((N, N), bool)
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                on[y + 1, x] = ch == '#'
        img = tiled(f'{c}_{piece}', N, N, base, joint, on, STEP[c][0])
        if c == 'ironclay':
            img = studs(img, on, STEP[c][0], STUD)
        if c == 'kaolin':
            img = lined(img, on, LINE)
        # A dark rim, so that the piece stands out in a slot. Of first clay the rim is the lighter part, or nothing of it would show.
        rim = on & ~(np.roll(on, 1, 0) & np.roll(on, -1, 0) & np.roll(on, 1, 1) & np.roll(on, -1, 1))
        img = mix(img, {'kaolin': (120, 132, 156), 'first_clay': (84, 78, 122)}.get(c, darker(joint, 0.8)), rim * 0.9)
        if c == 'first_clay':
            img = sparks(f'{c}_{piece}', img, on & ~rim, 14)
        for look, word in enumerate(('', '_cracked', '_crazed')):
            shown, al = worn_look(f'{c}_{piece}', img, on, look, CRACK.get(c, (30, 22, 20)))
            save(f'{c}_{piece}{word}', shown, al, kind='item')
            save(f'{c}_{piece}{word}_glaze', *glaze_over(img, shown, al, STEP[c][0], rim), kind='item')

    # Worn. The sheets are laid out as the game's own: a head at the top left, legs, a body and arms below.
    H, W = 32, 64
    outer, legs = np.zeros((H, W), bool), np.zeros((H, W), bool)
    outer[0:8, 8:16] = True          # the crown
    outer[8:16, 0:32] = True         # round the head
    outer[11:15, 10:14] = False      # the face looks out
    outer[16:20, 20:28] = True       # the shoulders of the body
    outer[20:32, 16:40] = True       # round the body
    outer[16:20, 44:48] = True       # the top of an arm
    outer[20:26, 40:56] = True       # a plate on the shoulder
    outer[27:32, 0:16] = True        # boots
    outer[16:20, 8:12] = True        # their soles
    legs[27:32, 16:40] = True        # a belt
    legs[20:29, 0:16] = True         # down each leg
    legs[16:20, 4:8] = True
    # Rims, a belt and boots of a darker clay, so that the pieces can be told apart.
    dark = np.ones((H, W))
    dark[14:16, 0:32] = 0.72
    dark[10, 8:16] = 0.72
    dark[30:32, 16:40] = 0.72
    dark[24:26, 40:56] = 0.72
    dark[27:32, 0:16] = 0.8
    dark[27, 0:16] = 0.62
    belt = np.ones((H, W))
    belt[27:32, 16:40] = 0.7
    belt[27:29, 0:16] = 0.85
    for kind, on, shade in (('humanoid', outer, dark), ('humanoid_leggings', legs, belt)):
        os.makedirs(f'{OUT}/entity/equipment/{kind}', exist_ok=True)
        img = tiled(f'{c}_{kind}', H, W, base, joint, on, STEP[c][1])
        if c == 'ironclay':
            img = studs(img, on, STEP[c][1], STUD)
        if c == 'kaolin':
            # The darker rims of the others are blue here.
            img = mix(img, LINE, (shade < 0.75) * 0.75)
            img = img * np.where(shade < 0.75, 1, 0.5 + 0.5 * shade)[:, :, None]
        elif c == 'first_clay':
            # The rims of the others are darker. These are lighter, and the lights are in the plates.
            img = mix(img, (84, 78, 122), (shade < 0.75) * 0.8)
            img = sparks(f'{c}_{kind}', img, on & (shade >= 0.75), 26)
        else:
            img = img * shade[:, :, None]
        for look, word in enumerate(('', '_cracked', '_crazed')):
            shown, al = worn_look(f'{c}_{kind}', img, on, look, CRACK.get(c, (30, 22, 20)))
            save(f'{c}{word}', shown, al, kind=f'entity/equipment/{kind}')
            save(f'{c}{word}_glaze', *glaze_over(img, shown, al, STEP[c][1], shade < 0.75), kind=f'entity/equipment/{kind}')


for c in ('umber', 'grog', 'ironclay', 'kaolin'):
    armour_of(c, PALETTE[c][1], (204, 210, 222) if c == 'kaolin' else PALETTE[c][3])
armour_of('first_clay', (40, 37, 62), (16, 14, 28))

# The four cones that seal the Great Kiln: a thin leaning pyramid on a pat of clay, each of its own clay.
for name, col, dot in (('wet', (126, 142, 122), (86, 104, 96)), ('shard', (190, 160, 122), (88, 70, 60)), ('ember', (232, 120, 44), (255, 214, 120)), ('white', (236, 238, 240), (176, 190, 204))):
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    r = rng(name + 'cone')
    for y in range(2, 13):
        # It leans to the right as it goes down.
        mid = 6 + (y - 2) * 0.28
        half = 0.5 + (y - 2) * 0.24
        for x in range(N):
            if abs(x - mid) <= half:
                edge = abs(x - mid) > half - 1
                lightv = (0.74 if x > mid else 1.12) * (1 + 0.08 * (r.random() - 0.5))
                img[y, x] = np.array(darker(col, 0.55)) if edge and x > mid else np.array(col) * lightv
                al[y, x] = 255
    for x in range(3, 14):
        for y in (13, 14):
            img[y, x] = np.array(darker(col, 0.62 if y == 14 else 0.8))
            al[y, x] = 255
    for (x, y) in ((6, 5), (8, 8), (7, 10), (9, 11)):
        img[y, x] = dot
    save(name + '_cone', np.clip(img, 0, 255), al, 'item')

# ---- Glazes ----
# The six glazes, with the colours that under/Glaze.java has. Change both together.
GLAZES = {'celadon': (0xA9, 0xC9, 0xA4), 'tenmoku': (0x3A, 0x24, 0x16), 'cobalt': (0x1F, 0x3F, 0x9E), 'ash': (0x8A, 0x94, 0x78), 'crackle': (0xEC, 0xE6, 0xD6), 'lustre': (0xD9, 0xA9, 0x3A)}
JAR = ['', '', '.....######', '.....#cccc#', '......#nn#', '.....##nn##', '....#gggggg#', '...#gggggggg#', '...#gggggggg#', '...#bggggggb#', '...#bbbbbbbb#', '...#bbbbbbbb#', '....#bbbbbb#', '.....######']


def jar_item(glaze):
    """A small jar of pale stoneware with a cloth tied over it. The glaze has run down from its neck."""
    r = rng('jar')
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    body, rim, cloth = (206, 190, 164), (92, 74, 60), (150, 120, 88)
    for y, row in enumerate(JAR):
        for x, ch in enumerate(row):
            if ch == '.':
                continue
            lightv = (1.12 if x < 7 else 0.86 if x > 9 else 1.0) * (1 + 0.05 * (r.random() - 0.5))
            col = {'#': rim, 'c': cloth, 'n': body, 'b': body, 'g': glaze}[ch]
            img[y, x] = np.array(col) * (lightv if ch != '#' else 1)
            al[y, x] = 255
    # It runs unevenly, and shines.
    for x, y in ((5, 9), (8, 9), (9, 10)):
        img[y, x] = np.array(glaze) * 0.9
    img[7, 5] = np.minimum(255, np.array(glaze) * 1.5 + 40)
    return np.clip(img, 0, 255), al


for name, col in GLAZES.items():
    img, al = jar_item(col)
    if name == 'crackle':
        # Fine cracks, which is all that tells it from the jar.
        for x, y in ((6, 6), (6, 7), (7, 8), (9, 7), (10, 8), (10, 6)):
            img[y, x] = (120, 112, 100)
    save(f'{name}_glaze_jar', img, al, kind='item')

# Raw glaze as it lies in a pool: thick and glossy, with slow swirls. Three colours, as RawGlazeBlock has.
for name, col, shine in (('green', (150, 196, 150), (226, 244, 220)), ('brown', (92, 54, 30), (214, 150, 70)), ('blue', (36, 72, 172), (150, 190, 250))):
    r = rng('glaze' + name)
    # All but one colour, so that blocks side by side run into each other: a pool is one skin. A few points of light on it.
    swirl = tile_noise(r, 2) + 0.5 * tile_noise(r, 4)
    img = np.array(col, float)[None, None, :] * (1 + 0.035 * swirl[:, :, None])
    for _ in range(4):
        y, x = int(r.integers(N)), int(r.integers(N))
        img[y, x] = img[y, x] * 0.6 + np.array(shine, float) * 0.4
    save(f'raw_glaze_{name}', img)

# A bottle of it: the glass bottle of the game in shape, with a pale slurry in it that has not found its colour yet.
BOTTLE = ['', '', '.....####', '.....#cc#', '......#..#'[:10], '.....#gg#', '....#gssg#', '...#gssssg#', '...#ssssss#', '...#ssssss#', '...#ssssss#', '....#ssss#', '.....####']
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
r = rng('rawbottle')
for y, row in enumerate(BOTTLE):
    for x, ch in enumerate(row):
        if ch == '.':
            continue
        col = {'#': (70, 84, 96), 'c': (150, 110, 70), 'g': (200, 220, 230), 's': (176, 168, 150)}[ch]
        img[y + 1, x + 1] = np.array(col) * ((1.1 if x < 6 else 0.9) if ch == 's' else 1) * (1 + 0.06 * (r.random() - 0.5))
        al[y + 1, x + 1] = 255 if ch != 'g' else 200
for x, y, c in ((5, 9, (120, 150, 120)), (7, 10, (70, 90, 160)), (8, 9, (110, 74, 50)), (6, 11, (120, 150, 120))):
    img[y + 1, x + 1] = c
save('raw_glaze_bottle', np.clip(img, 0, 255), al, 'item')

# The ash of a kiln moth: a small heap, pale on top.
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
r = rng('ash')
for y in range(8, 14):
    half = 1.2 + (y - 8) * 1.1
    for x in range(N):
        if abs(x - 7.5) <= half:
            v = 0.75 + 0.5 * r.random()
            img[y, x] = np.array((150, 152, 140)) * v * (1.15 if y < 10 else 1)
            al[y, x] = 255
for x in range(2, 14):
    img[14, x] = (74, 74, 70)
    al[14, x] = 255
for x, y in ((4, 6), (11, 5), (9, 3)):
    img[y, x] = (176, 176, 164)
    al[y, x] = 255
save('kiln_moth_ash', img, al, 'item')

# The shell of a glaze beetle: a dome split down the middle, green that turns to gold where the light falls.
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
for y in range(N):
    for x in range(N):
        d = np.hypot((x - 7.5) / 5.6, (y - 8.5) / 4.6)
        if d < 1 and y < 13:
            lightv = max(0, 1 - np.hypot(x - 5, y - 6) / 7)
            col = np.array((40, 120, 96)) * (0.7 + 0.5 * lightv) + np.array((230, 190, 70)) * lightv ** 2 * 0.8
            if d > 0.82:
                col = np.array((20, 52, 48))
            if x in (7, 8) and d < 0.82:
                col = col * 0.55
            img[y, x] = col
            al[y, x] = 255
save('beetle_shell', np.clip(img, 0, 255), al, 'item')

# The Wire: a wire for cutting clay from the wheel, drawn tight between two wooden grips. Held like a sword.
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
for i in range(11):
    x, y = 3 + i, 12 - i
    img[y, x] = (214, 220, 228) if i % 3 else (150, 158, 170)
    al[y, x] = 255
for cx, cy in ((2, 13), (13, 2)):
    for dx in range(-1, 2):
        for dy in range(-1, 2):
            if abs(dx - dy) < 2:
                img[cy + dy, cx + dx] = (137, 103, 39) if dx == dy else (96, 70, 28)
                al[cy + dy, cx + dx] = 255
save('wire', img, al, 'item')

# The Sponge: a lump full of holes. Dry it is pale. Wet it is darker, and drips.
for name, body, hole, wet in (('potters_sponge', (214, 196, 120), (150, 128, 62), False), ('potters_sponge_wet', (158, 162, 104), (88, 100, 70), True)):
    img = np.zeros((N, N, 3))
    al = np.zeros((N, N))
    r = rng(name)
    for y in range(N):
        for x in range(N):
            d = np.hypot((x - 7.5) / 6.4, (y - 7.5) / 5.0) + (r.random() - 0.5) * 0.08
            if d < 1:
                col = np.array(body) * (1.1 - 0.3 * (y / N) - 0.12 * max(0, d - 0.75) * 4)
                if r.random() < 0.2 and d < 0.9:
                    col = np.array(hole)
                img[y, x] = col
                al[y, x] = 255
    if wet:
        for x, y in ((4, 13), (9, 14), (12, 13)):
            img[y, x] = (96, 150, 222)
            al[y, x] = 255
        for y in range(N):
            for x in range(N):
                if al[y, x] and y < 6 and (x + y) % 5 == 0:
                    img[y, x] = np.array(img[y, x]) * 0.5 + np.array((150, 200, 240)) * 0.5
    save(name, np.clip(img, 0, 255), al, 'item')

# ---- The King's hall ----
# A vent in the floor: a frame of dark brick round an iron grate. Lit, the fire under it shows between the bars.
frame = bricks('vent_frame', (96, 52, 42), (52, 36, 34))
save('floor_vent_side', frame * 0.9)
r = rng('vent')
for name, lit in (('floor_vent_top', False), ('floor_vent_top_on', True)):
    img = clay('vent_top', (88, 50, 42), 0.08, 0.06)
    for y in range(N):
        for x in range(N):
            rim = x in (0, N - 1) or y in (0, N - 1)
            inner = 2 <= x <= 13 and 2 <= y <= 13
            if rim:
                img[y, x] = img[y, x] * 0.7
            elif inner:
                bar = x % 3 == 2 or y in (2, 7, 8, 13)
                if bar:
                    img[y, x] = np.array((70, 66, 68)) * (0.9 + 0.2 * r.random()) if not lit else np.array((120, 78, 60)) * (0.9 + 0.2 * r.random())
                elif lit:
                    heat = 0.55 + 0.45 * r.random()
                    img[y, x] = (255, 110 + 120 * heat, 30 + 110 * heat * heat)
                else:
                    img[y, x] = np.array((22, 18, 18)) * (0.8 + 0.4 * r.random())
            elif lit:
                img[y, x] = img[y, x] * 0.8 + np.array((255, 120, 40)) * 0.2
    save(name, img)

# The King's crown, in the hand: a band of blackened clay with five points and three stones like coals.
CROWN_SHAPE = ['', '', '', '..#....#....#..', '..#...###...#..', '.###..###..###.', '.###.#####.###.', '.#############.', '.#############.', '.#############.', '.#############.', '..###########..']
img = np.zeros((N, N, 3))
al = np.zeros((N, N))
r = rng('crown')
for y, row in enumerate(CROWN_SHAPE):
    for x, ch in enumerate(row):
        if ch == '#':
            edge = x == 0 or row[x - 1] != '#' or x + 1 >= len(row) or row[x + 1] != '#' or y + 1 >= len(CROWN_SHAPE) or len(CROWN_SHAPE[y + 1]) <= x or CROWN_SHAPE[y + 1][x] != '#'
            top = y == 0 or len(CROWN_SHAPE[y - 1]) <= x or CROWN_SHAPE[y - 1][x] != '#'
            col = np.array((74, 54, 48), float) * (0.9 + 0.2 * r.random())
            img[y + 1, x] = col * 0.6 if edge else np.array((150, 112, 80)) if top else col
            al[y + 1, x] = 255
img[10, 2:14] = np.where(al[10, 2:14, None] > 0, np.array((104, 78, 60)), img[10, 2:14])
for x in (3, 7, 11):
    img[9, x] = (255, 170, 60)
img[9, 7] = (255, 226, 150)
save('kiln_crown', img, al, 'item')

# The same on the head: a thin band round the brow with points on it, and a rim round the top. Laid out as the game's own sheets are.
H, W = 32, 64
img = np.zeros((H, W, 3))
al = np.zeros((H, W))
for x in range(0, 32):
    side = x % 8
    for y in range(8, 11):
        # A row of points over two rows of band, high on the brow so that the eyes are free.
        # A point at each corner and one in the middle of each side.
        if y == 8 and side not in (0, 7, 3, 4):
            continue
        col = np.array((74, 54, 48), float) * (0.9 + 0.2 * r.random())
        img[y, x] = np.array((150, 112, 80)) if y == 8 else np.array((104, 78, 60)) if y == 10 else col
        al[y, x] = 255
    if side in (3, 4):
        img[9, x] = (255, 170, 60)
for x in range(8, 16):
    for y in range(0, 8):
        if x in (8, 15) or y in (0, 7):
            img[y, x] = np.array((74, 54, 48)) * 0.8
            al[y, x] = 255
os.makedirs(f'{OUT}/entity/equipment/humanoid', exist_ok=True)
Image.fromarray(np.dstack([np.clip(img, 0, 255), al]).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/equipment/humanoid/kiln_crown.png')

# ---- First clay ----
# Dark, with lights in it that move slowly. Its picture is a strip of frames, one under the other, and the game fades from
# each to the next. Every light crosses the picture a whole number of times in one round, so the round has no seam and a
# light that leaves one block comes into the next.
import json

FRAMES, FRAME_TICKS = 32, 5
FIRST = (24, 22, 38)
# Where each light starts, how many pictures it crosses in a round each way, its colour, how big it is, and where in its slow beat it starts.
LIGHTS = [((3, 4), (1, 0), (255, 226, 150), 1.5, 0.0), ((11, 2), (0, 1), (150, 232, 220), 1.2, 0.3), ((6, 11), (-1, 1), (238, 170, 200), 1.3, 0.55),
          ((13, 13), (1, -1), (210, 214, 255), 1.0, 0.8), ((1, 14), (0, -1), (255, 244, 214), 0.9, 0.15), ((9, 7), (-1, 0), (176, 150, 255), 1.1, 0.65)]


def glow(frame, on=None):
    """How much of each light falls on each pixel in this frame: an array of light, and its colour."""
    ys, xs = np.mgrid[0:N, 0:N]
    much, col = np.zeros((N, N)), np.zeros((N, N, 3))
    t = frame / FRAMES
    for (x0, y0), (wx, wy), colour, size, beat in LIGHTS:
        cx, cy = (x0 + wx * N * t) % N, (y0 + wy * N * t) % N
        dx, dy = np.abs(xs - cx), np.abs(ys - cy)
        dx, dy = np.minimum(dx, N - dx), np.minimum(dy, N - dy)
        bright = 0.72 + 0.28 * np.sin((t + beat) * 2 * np.pi)
        m = bright * np.exp(-(dx * dx + dy * dy) / (2 * (size * 0.62) ** 2))
        col += m[:, :, None] * np.array(colour, float)[None, None, :]
        much += m
    return np.clip(much, 0, 1), col / np.maximum(much, 1e-6)[:, :, None]


def save_moving(name, frames, alpha=None, kind='block'):
    MADE.add(name)
    a = np.full((N, N), 255.0) if alpha is None else alpha
    strip = np.vstack([np.dstack([np.clip(f, 0, 255), a]) for f in frames]).astype(np.uint8)
    Image.fromarray(strip, 'RGBA').save(f'{OUT}/{kind}/{name}.png')
    with open(f'{OUT}/{kind}/{name}.png.mcmeta', 'w') as f:
        json.dump({'animation': {'frametime': FRAME_TICKS, 'interpolate': True}}, f, indent='\t')
        f.write('\n')


body = clay('first_clay', FIRST, 0.16, 0.06)
frames = []
for i in range(FRAMES):
    much, col = glow(i)
    frames.append(body * (1 - much[:, :, None]) + col * much[:, :, None])
save_moving('first_clay', frames)

# The ball: as dark, with the same lights where the ball is.
ball, al = ball_item(FIRST, (10, 9, 18), (90, 84, 130))
frames = []
for i in range(FRAMES):
    much, col = glow(i)
    much = much * (al > 0) * 0.9
    frames.append(ball * (1 - much[:, :, None]) + col * much[:, :, None])
save_moving('first_clay_ball', frames, al, 'item')

# A sheet of all of them, to look at. Of a picture that moves, the first frame.
import glob, os
files = sorted(glob.glob(f'{OUT}/block/*.png') + glob.glob(f'{OUT}/item/*.png'))
names = {'umber', 'baked_umber', 'umber_bricks', 'streaked_clay', 'seep', 'marl', 'coiled_clay', 'coiled_clay_top', 'clay_turf_top', 'clay_turf_side', 'leatherhard', 'bonedry', 'shards', 'grog',
         'ironclay', 'kaolin', 'taproot', 'taproot_top', 'crack', 'crack_inside', 'crack_light', 'clay_reed'} | MADE
files = [f for f in files if os.path.basename(f)[:-4] in names]
COLS = 10
sheet = Image.new('RGBA', (COLS * 104, ((len(files) + COLS - 1) // COLS) * 104), (40, 40, 40, 255))
for i, f in enumerate(files):
    im = Image.open(f).crop((0, 0, N, N))
    t = Image.new('RGBA', (32, 32))
    for a in range(2):
        for b2 in range(2):
            t.paste(im, (a * 16, b2 * 16))
    if '/item/' in f:
        t = im
    sheet.paste(t.resize((96, 96), Image.NEAREST), ((i % COLS) * 104 + 4, (i // COLS) * 104 + 4))
sheet.save(sys.argv[2])
print([os.path.basename(f)[:-4] for f in files])
