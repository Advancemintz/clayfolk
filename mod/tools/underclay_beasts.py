#!/usr/bin/env python3
"""Paints the soft animals of the land below, and their spawn eggs.

  python3 tools/underclay_beasts.py src/main/resources/assets/clayfolk/textures [sheet.png]

Each animal is a few boxes. Where a box lies on its picture is x, y, width, height and depth, and
BeastRenderers.java has the same numbers. With a second argument it also writes a sheet of all pictures to look at.
"""
import os
import sys
import numpy as np
from PIL import Image

OUT = sys.argv[1]
os.makedirs(f'{OUT}/entity/beast', exist_ok=True)


def rng(name):
    return np.random.default_rng(sum(ord(c) * (i + 7) for i, c in enumerate(name)))


class Picture:
    def __init__(self, name, w, h):
        self.name, self.r = name, rng(name)
        self.rgb = np.zeros((h, w, 3))
        self.a = np.zeros((h, w))

    def fill(self, x, y, w, h, colour, shade=1.0, grain=0.06):
        """Clay: its colour, a little uneven."""
        for j in range(y, y + h):
            for i in range(x, x + w):
                self.rgb[j, i] = np.array(colour, float) * shade * (1 + grain * (self.r.random() - 0.5) * 2)
                self.a[j, i] = 255

    def faces(self, part):
        """Where each side of a box lies: top, bottom, right, front, left, back."""
        u, v, w, h, d = part
        return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h), 'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}

    def box(self, part, colour, grain=0.06, top=None):
        """A whole box, lit from above."""
        light = {'top': 1.1, 'bottom': 0.68, 'right': 0.9, 'front': 1.0, 'left': 0.9, 'back': 0.84}
        for side, (x, y, w, h) in self.faces(part).items():
            self.fill(x, y, w, h, top if top is not None and side == 'top' else colour, light[side], grain)

    def dot(self, part, side, x, y, colour, w=1, h=1):
        fx, fy, _, _ = self.faces(part)[side]
        self.rgb[fy + y:fy + y + h, fx + x:fx + x + w] = colour

    def band(self, part, y, colour, much=1.0, h=1):
        """A stripe round a box, on its four sides."""
        for side in ('right', 'front', 'left', 'back'):
            fx, fy, w, _ = self.faces(part)[side]
            self.rgb[fy + y:fy + y + h, fx:fx + w] = self.rgb[fy + y:fy + y + h, fx:fx + w] * (1 - much) + np.array(colour, float) * much

    def shade_down(self, part, by=0.25):
        """Darker towards the ground."""
        for side in ('right', 'front', 'left', 'back'):
            fx, fy, w, h = self.faces(part)[side]
            for j in range(h):
                self.rgb[fy + j, fx:fx + w] *= 1 - by * j / max(1, h - 1)

    def save(self):
        Image.fromarray(np.dstack([np.clip(self.rgb, 0, 255), self.a]).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/{self.name}.png')


DARK = (34, 28, 26)

# Slipworm: wet and grey-brown, with paler rings.
WET = (150, 136, 118)
p = Picture('slipworm', 32, 16)
HEAD, BODY, TAIL = (0, 0, 4, 3, 4), (0, 7, 4, 3, 5), (18, 0, 3, 2, 4)
for part in (HEAD, BODY, TAIL):
    p.box(part, WET)
    p.shade_down(part, 0.2)
for part, at in ((BODY, (1, 3)), (TAIL, (1,))):
    for side in ('top', 'right', 'left'):
        fx, fy, w, h = p.faces(part)[side]
        for z in at:
            if side == 'top':
                p.rgb[fy + z, fx:fx + w] *= 1.16
            else:
                p.rgb[fy:fy + h, fx + (z if side == 'left' else w - 1 - z)] *= 1.16
p.dot(HEAD, 'front', 0, 1, DARK)
p.dot(HEAD, 'front', 3, 1, DARK)
p.dot(HEAD, 'front', 1, 2, (110, 92, 80), 2, 1)
p.save()

# Potbelly: a round pot. Full, there is water in its mouth.
POT, POT_DARK = (178, 122, 88), (120, 76, 58)
BELLY, RIM, LEG, SPOUT, HANDLE = (0, 0, 10, 8, 10), (0, 18, 6, 2, 6), (40, 0, 2, 4, 2), (40, 6, 2, 2, 2), (48, 0, 1, 3, 2)
for name, inside in (('potbelly', (96, 128, 150)), ('potbelly_empty', (52, 36, 30))):
    p = Picture(name, 64, 32)
    p.box(BELLY, POT)
    p.shade_down(BELLY, 0.22)
    p.band(BELLY, 1, POT_DARK, 0.55)
    p.band(BELLY, 2, (214, 170, 120), 0.5)
    p.band(BELLY, 6, POT_DARK, 0.3)
    p.box(RIM, POT_DARK, top=inside)
    fx, fy, w, h = p.faces(RIM)['top']
    for i in range(w):
        for j in range(h):
            if i in (0, w - 1) or j in (0, h - 1):
                p.rgb[fy + j, fx + i] = np.array(POT_DARK) * 1.1
    p.box(LEG, POT_DARK)
    p.box(SPOUT, POT)
    p.dot(SPOUT, 'front', 0, 1, DARK, 2, 1)
    p.box(HANDLE, POT_DARK)
    # Eyes, on either side of the spout.
    p.dot(BELLY, 'front', 2, 2, DARK, 1, 2)
    p.dot(BELLY, 'front', 7, 2, DARK, 1, 2)
    p.dot(BELLY, 'front', 2, 2, (240, 232, 214))
    p.dot(BELLY, 'front', 7, 2, (240, 232, 214))
    p.save()

# Urnback: a leathery tortoise, an urn with bands and a lid, two chests and a saddle cloth.
HIDE, URN_C, URN_DARK, WOOD, CLOTH = (124, 112, 92), (172, 110, 74), (112, 66, 48), (136, 98, 58), (126, 58, 52)
BODY, HEAD, LEG, TAIL, URN, NECK, LID, CHEST, SADDLE = (0, 0, 12, 5, 16), (0, 21, 5, 4, 5), (20, 21, 4, 5, 4), (36, 21, 2, 2, 3), (0, 30, 10, 9, 10), (0, 49, 6, 2, 6), (24, 49, 8, 1, 8), (40, 30, 3, 6, 6), (0, 58, 8, 1, 4)
p = Picture('urnback', 64, 64)
p.box(BODY, HIDE, 0.1)
fx, fy, w, h = p.faces(BODY)['top']
for j in range(h):
    for i in range(w):
        if i % 4 == 0 or j % 4 == 0:
            p.rgb[fy + j, fx + i] *= 0.8
p.band(BODY, 4, (90, 80, 66), 0.6)
p.box(HEAD, HIDE, 0.1)
p.dot(HEAD, 'right', 1, 1, DARK)
p.dot(HEAD, 'left', 3, 1, DARK)
p.dot(HEAD, 'front', 1, 3, (80, 68, 58), 3, 1)
p.box(LEG, (104, 94, 78), 0.1)
p.shade_down(LEG, 0.25)
p.box(TAIL, (104, 94, 78))
p.box(URN, URN_C)
p.shade_down(URN, 0.2)
p.band(URN, 1, URN_DARK, 0.7)
p.band(URN, 3, (222, 186, 128), 0.6)
for side in ('right', 'front', 'left', 'back'):
    fx, fy, w, h = p.faces(URN)[side]
    for i in range(w):
        p.rgb[fy + 4 + (i % 2), fx + i] = URN_DARK
p.band(URN, 6, (222, 186, 128), 0.6)
p.band(URN, 8, URN_DARK, 0.5)
p.box(NECK, URN_DARK)
p.box(LID, URN_C)
fx, fy, w, h = p.faces(LID)['top']
p.rgb[fy + 3:fy + 5, fx + 3:fx + 5] = URN_DARK
p.box(CHEST, WOOD)
p.band(CHEST, 0, (70, 50, 32), 0.8)
p.band(CHEST, 5, (70, 50, 32), 0.8)
p.dot(CHEST, 'right', 2, 2, (200, 196, 188), 2, 2)
p.dot(CHEST, 'left', 2, 2, (200, 196, 188), 2, 2)
p.box(SADDLE, CLOTH)
fx, fy, w, h = p.faces(SADDLE)['top']
p.rgb[fy, fx:fx + w] = (214, 176, 96)
p.rgb[fy + h - 1, fx:fx + w] = (214, 176, 96)
p.save()

# Clay pigeon: thin pale clay, darker at the tips of its wings and tail.
PALE, TIP = (204, 188, 164), (140, 118, 98)
BODY, HEAD, BEAK, WING, TAIL, LEG = (0, 0, 4, 2, 6), (0, 8, 3, 3, 3), (12, 8, 1, 1, 1), (0, 14, 6, 1, 4), (0, 19, 3, 1, 3), (20, 0, 1, 2, 1)
p = Picture('clay_pigeon', 32, 32)
p.box(BODY, PALE)
p.box(HEAD, PALE)
p.dot(HEAD, 'right', 1, 1, DARK)
p.dot(HEAD, 'left', 1, 1, DARK)
p.box(BEAK, (150, 96, 60))
p.box(WING, PALE)
for side in ('top', 'bottom'):
    fx, fy, w, h = p.faces(WING)[side]
    p.rgb[fy:fy + h, fx:fx + 2] = np.array(TIP) * (1.0 if side == 'top' else 0.7)
    p.rgb[fy + h - 1, fx:fx + w] *= 0.85
p.box(TAIL, PALE)
fx, fy, w, h = p.faces(TAIL)['top']
p.rgb[fy + h - 1, fx:fx + w] = TIP
p.box(LEG, (150, 96, 60))
p.save()

# Marsh hound: dark wet clay, paler under the jaw, with yellow eyes.
MUD, MUD_PALE = (98, 88, 78), (140, 126, 108)
BODY, HEAD, SNOUT, EAR, LEG, TAIL = (0, 0, 5, 5, 10), (30, 0, 5, 5, 5), (50, 0, 3, 3, 3), (50, 6, 2, 2, 1), (0, 15, 2, 9, 2), (8, 15, 2, 2, 6)
p = Picture('marsh_hound', 64, 32)
p.box(BODY, MUD, 0.1)
p.shade_down(BODY, 0.25)
fx, fy, w, h = p.faces(BODY)['top']
p.rgb[fy:fy + h, fx + 2] *= 0.8
p.box(HEAD, MUD, 0.1)
p.dot(HEAD, 'front', 0, 1, (232, 200, 90))
p.dot(HEAD, 'front', 4, 1, (232, 200, 90))
p.box(SNOUT, MUD_PALE, 0.1)
p.dot(SNOUT, 'front', 1, 0, DARK)
p.dot(SNOUT, 'front', 0, 2, DARK, 3, 1)
p.box(EAR, (70, 62, 56))
p.box(LEG, MUD, 0.1)
p.shade_down(LEG, 0.45)
p.box(TAIL, MUD, 0.1)
p.save()

# Wild lump: a heap of clay, wet in places, with one eye, half a mouth and one arm.
HEAP, DAMP = (164, 142, 118), (120, 102, 86)
BASE, TOP, HEAD, ARM = (0, 0, 12, 5, 12), (0, 17, 8, 4, 8), (32, 17, 5, 4, 5), (52, 17, 2, 5, 2)
p = Picture('wild_lump', 64, 32)
for part in (BASE, TOP, HEAD, ARM):
    p.box(part, HEAP, 0.12)
p.shade_down(BASE, 0.3)
for _ in range(26):
    x, y = int(p.r.integers(0, 47)), int(p.r.integers(0, 28))
    if p.a[y, x] and p.a[y, x + 1]:
        p.rgb[y, x:x + 2] = p.rgb[y, x:x + 2] * 0.4 + np.array(DAMP) * 0.6
p.dot(HEAD, 'front', 1, 1, DARK)
p.dot(HEAD, 'front', 3, 1, (150, 128, 106))
p.dot(HEAD, 'front', 1, 3, (96, 78, 66), 2, 1)
# Finger marks, where somebody might have pressed.
p.dot(TOP, 'front', 2, 1, DAMP, 1, 2)
p.dot(TOP, 'front', 5, 2, DAMP, 1, 2)
p.save()

# ---- Spawn eggs: the animal's own two colours on the shape of an egg. ----
EGG = ['.....####.....', '....######....', '...########...', '..##########..', '..##########..', '.############.', '.############.', '.############.', '.############.', '.############.', '..##########..', '...########...', '....######....']
for name, shell, spots in (('slipworm', WET, (198, 184, 160)), ('potbelly', POT, POT_DARK), ('urnback', URN_C, HIDE), ('clay_pigeon', PALE, TIP), ('marsh_hound', MUD, (232, 200, 90)), ('wild_lump', HEAP, DAMP)):
    r = rng(name + 'egg')
    rgb, a = np.zeros((16, 16, 3)), np.zeros((16, 16))
    for y, row in enumerate(EGG):
        for x, ch in enumerate(row):
            if ch == '#':
                edge = y == 0 or y == len(EGG) - 1 or row[x - 1] != '#' or x + 1 >= len(row) or row[x + 1] != '#'
                rgb[y + 2, x + 1] = np.array(shell, float) * (0.62 if edge else 1.08 if x < 6 and y < 5 else 0.96)
                a[y + 2, x + 1] = 255
    for _ in range(7):
        x, y = int(r.integers(3, 12)), int(r.integers(4, 13))
        rgb[y:y + 2, x:x + (2 if r.random() < 0.5 else 1)] = spots
    rgb *= (a > 0)[:, :, None]
    Image.fromarray(np.dstack([np.clip(rgb, 0, 255), a]).astype(np.uint8), 'RGBA').save(f'{OUT}/item/{name}_spawn_egg.png')

if len(sys.argv) > 2:
    names = ['slipworm', 'potbelly', 'potbelly_empty', 'urnback', 'clay_pigeon', 'marsh_hound', 'wild_lump']
    sheet = Image.new('RGBA', (4 * 264, 2 * 264 + 72), (70, 90, 70, 255))
    for i, n in enumerate(names):
        im = Image.open(f'{OUT}/entity/beast/{n}.png')
        k = 256 // max(im.size)
        sheet.paste(im.resize((im.width * k, im.height * k), Image.NEAREST), ((i % 4) * 264 + 4, (i // 4) * 264 + 4))
    for i, n in enumerate(n for n in names if n != 'potbelly_empty'):
        sheet.paste(Image.open(f'{OUT}/item/{n}_spawn_egg.png').resize((64, 64), Image.NEAREST), (i * 72 + 4, 2 * 264 + 4))
    sheet.save(sys.argv[2])
