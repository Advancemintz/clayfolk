#!/usr/bin/env python3
"""Paints the animals of the land below, soft and baked, the sherdling, Old Crazing, the Bottle Kiln, the Empress, the Kiln King, and their spawn eggs.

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

# ---- The baked animals: the same boxes as the soft ones they were, pale orange, with a dark line along every edge. ----
BAKED, BAKED_DARK, BAKED_PALE, EMBER = (214, 148, 98), (150, 92, 62), (236, 184, 132), (255, 170, 60)


class Baked(Picture):
    def __init__(self, name, w, h, parts):
        super().__init__(name, w, h)
        self.parts = parts
        for part in parts:
            self.box(part, BAKED, 0.03)
            self.edges(part)

    def edges(self, part, by=0.78):
        """Hard edged: every side has a darker rim, as if it came out of a mould."""
        for side, (x, y, w, h) in self.faces(part).items():
            if w < 3 or h < 3:
                continue
            self.rgb[y, x:x + w] *= by
            self.rgb[y + h - 1, x:x + w] *= by
            self.rgb[y + 1:y + h - 1, x] *= by
            self.rgb[y + 1:y + h - 1, x + w - 1] *= by

    def glows(self):
        """Two more pictures to lay over this one: a dull glow for a hot one, and cracks of light for a crazed one."""
        h, w = self.a.shape
        hot, cracks = np.zeros((h, w, 4)), np.zeros((h, w, 4))
        r = rng(self.name + 'glow')
        for part in self.parts:
            for side, (x, y, fw, fh) in self.faces(part).items():
                for j in range(fh):
                    for i in range(fw):
                        rim = i in (0, fw - 1) or j in (0, fh - 1)
                        hot[y + j, x + i] = (255, 96 + 40 * r.random(), 20, 60 if rim else 120 + 40 * r.random())
                        cracks[y + j, x + i] = (255, 120, 30, 26)
                # Cracks run across each side that is big enough to hold one: thin, from rim to rim, with a kink now and then.
                if fw < 3 or fh < 3:
                    continue
                for _ in range(1 + fw * fh // 60):
                    along = r.random() < fw / (fw + fh)
                    i, j = (0, int(r.integers(0, fh))) if along else (int(r.integers(0, fw)), 0)
                    lean = 0
                    while 0 <= i < fw and 0 <= j < fh:
                        cracks[y + j, x + i] = (255, 226, 150, 255)
                        if r.random() < 0.3:
                            lean = int(r.integers(-1, 2))
                        if along:
                            i, j = i + 1, j + (lean if r.random() < 0.6 else 0)
                        else:
                            i, j = i + (lean if r.random() < 0.6 else 0), j + 1
        for kind, im in (('hot', hot), ('cracks', cracks)):
            Image.fromarray(np.clip(im, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/{self.name}_{kind}.png')

    def save(self):
        super().save()
        self.glows()


# Crackhound: a marsh hound, with eyes like coals.
BODY, HEAD, SNOUT, EAR, LEG, TAIL = (0, 0, 5, 5, 10), (30, 0, 5, 5, 5), (50, 0, 3, 3, 3), (50, 6, 2, 2, 1), (0, 15, 2, 9, 2), (8, 15, 2, 2, 6)
p = Baked('crackhound', 64, 32, (BODY, HEAD, SNOUT, EAR, LEG, TAIL))
p.shade_down(LEG, 0.3)
p.dot(HEAD, 'front', 0, 1, EMBER)
p.dot(HEAD, 'front', 4, 1, EMBER)
p.dot(SNOUT, 'front', 1, 0, DARK)
p.dot(SNOUT, 'front', 0, 2, DARK, 3, 1)
p.box(EAR, BAKED_DARK, 0.03)
fx, fy, w, h = p.faces(BODY)['top']
p.rgb[fy + 1:fy + h - 1, fx + 2] *= 0.82
p.save()

# Steamer: a potbelly. What is in its mouth is white with steam.
BELLY, RIM, LEG, SPOUT, HANDLE = (0, 0, 10, 8, 10), (0, 18, 6, 2, 6), (40, 0, 2, 4, 2), (40, 6, 2, 2, 2), (48, 0, 1, 3, 2)
p = Baked('steamer', 64, 32, (BELLY, RIM, LEG, SPOUT, HANDLE))
p.band(BELLY, 2, BAKED_DARK, 0.6)
p.band(BELLY, 3, BAKED_PALE, 0.5)
p.band(BELLY, 6, BAKED_DARK, 0.4)
p.box(RIM, BAKED_DARK, 0.03, top=(232, 232, 226))
fx, fy, w, h = p.faces(RIM)['top']
for i in range(w):
    for j in range(h):
        if i in (0, w - 1) or j in (0, h - 1):
            p.rgb[fy + j, fx + i] = np.array(BAKED_DARK) * 1.05
p.box(LEG, BAKED_DARK, 0.03)
p.dot(SPOUT, 'front', 0, 0, (240, 240, 236), 2, 1)
p.dot(SPOUT, 'front', 0, 1, DARK, 2, 1)
p.box(HANDLE, BAKED_DARK, 0.03)
p.dot(BELLY, 'front', 2, 2, DARK, 1, 2)
p.dot(BELLY, 'front', 7, 2, DARK, 1, 2)
p.dot(BELLY, 'front', 2, 2, EMBER)
p.dot(BELLY, 'front', 7, 2, EMBER)
p.save()

# Kiln ox: an urnback, shell and urn all of one baking. It carries nothing of anybody's.
BODY, HEAD, LEG, TAIL, URN, NECK, LID = (0, 0, 12, 5, 16), (0, 21, 5, 4, 5), (20, 21, 4, 5, 4), (36, 21, 2, 2, 3), (0, 30, 10, 9, 10), (0, 49, 6, 2, 6), (24, 49, 8, 1, 8)
p = Baked('kiln_ox', 64, 64, (BODY, HEAD, LEG, TAIL, URN, NECK, LID))
fx, fy, w, h = p.faces(BODY)['top']
for j in range(1, h - 1):
    for i in range(1, w - 1):
        if i % 4 == 0 or j % 4 == 0:
            p.rgb[fy + j, fx + i] *= 0.84
p.band(BODY, 4, BAKED_DARK, 0.5)
p.dot(HEAD, 'right', 1, 1, EMBER)
p.dot(HEAD, 'left', 3, 1, EMBER)
p.dot(HEAD, 'front', 1, 3, BAKED_DARK, 3, 1)
p.shade_down(LEG, 0.25)
p.band(URN, 1, BAKED_DARK, 0.7)
p.band(URN, 3, BAKED_PALE, 0.6)
for side in ('right', 'front', 'left', 'back'):
    fx, fy, w, h = p.faces(URN)[side]
    for i in range(w):
        p.rgb[fy + 4 + (i % 2), fx + i] = BAKED_DARK
p.band(URN, 6, BAKED_PALE, 0.6)
p.box(NECK, BAKED_DARK, 0.03)
fx, fy, w, h = p.faces(LID)['top']
p.rgb[fy + 3:fy + 5, fx + 3:fx + 5] = BAKED_DARK
p.save()

# Gargoyle: a clay pigeon, drawn many times the size. Dark at the tips, and its eyes burn.
BODY, HEAD, BEAK, WING, TAIL, LEG = (0, 0, 4, 2, 6), (0, 8, 3, 3, 3), (12, 8, 1, 1, 1), (0, 14, 6, 1, 4), (0, 19, 3, 1, 3), (20, 0, 1, 2, 1)
p = Baked('gargoyle', 32, 32, (BODY, HEAD, BEAK, WING, TAIL, LEG))
p.dot(HEAD, 'right', 1, 1, EMBER)
p.dot(HEAD, 'left', 1, 1, EMBER)
p.box(BEAK, BAKED_DARK, 0.03)
for side in ('top', 'bottom'):
    fx, fy, w, h = p.faces(WING)[side]
    p.rgb[fy:fy + h, fx:fx + 2] = np.array(BAKED_DARK) * (1.0 if side == 'top' else 0.7)
    p.rgb[fy + h - 1, fx:fx + w] *= 0.8
    for i in range(2, w, 2):
        p.rgb[fy:fy + h - 1, fx + i] *= 0.88
fx, fy, w, h = p.faces(TAIL)['top']
p.rgb[fy + h - 1, fx:fx + w] = BAKED_DARK
p.box(LEG, BAKED_DARK, 0.03)
p.save()

# Sherdling: pieces of many pots, none of which fit. Dark where they broke, and two holes for eyes.
POTS = ((200, 120, 80), (160, 100, 70), (150, 78, 58), (196, 150, 90), (150, 130, 118), (214, 148, 98))
TORSO, HEAD, ARM, LEG, SPIKE = (0, 0, 6, 9, 3), (18, 0, 4, 5, 4), (34, 0, 2, 11, 2), (42, 0, 2, 8, 2), (50, 0, 1, 5, 1)
p = Picture('sherdling', 64, 16)
for n, part in enumerate((TORSO, HEAD, ARM, LEG, SPIKE)):
    p.box(part, POTS[n], 0.05)
    for side, (x, y, w, h) in p.faces(part).items():
        # Each side is a few pieces, cut along slanting lines.
        cut, slant, other = int(p.r.integers(1, max(2, h - 1))), p.r.random() * 1.2 - 0.6, np.array(POTS[int(p.r.integers(0, len(POTS)))], float)
        for i in range(w):
            edge = int(round(cut + slant * (i - w / 2)))
            for j in range(h):
                if j > edge:
                    p.rgb[y + j, x + i] = other * (0.9 + 0.1 * p.r.random())
                if j == edge and w > 1:
                    p.rgb[y + j, x + i] = np.array(DARK) * 1.6
p.dot(HEAD, 'front', 0, 1, DARK)
p.dot(HEAD, 'front', 3, 2, DARK)
p.shade_down(ARM, 0.25)
p.shade_down(LEG, 0.3)
p.save()

# Old Crazing: its head and one length of its body. Shards of every pot there ever was, with light in the cracks between them.
# The light is a picture of its own, laid over while it is up. BossRenderers.java has the boxes.
class Shards(Picture):
    def __init__(self, name, w, h, parts, piece=34):
        super().__init__(name, w, h)
        self.glow = np.zeros((h, w, 4))
        seeds = [(self.r.random() * w, self.r.random() * h, POTS[int(self.r.integers(0, len(POTS)))], 0.82 + 0.3 * self.r.random()) for _ in range(w * h // piece)]
        which = np.zeros((h, w), int)
        for j in range(h):
            for i in range(w):
                which[j, i] = min(range(len(seeds)), key=lambda k: (seeds[k][0] - i) ** 2 + (seeds[k][1] - j) ** 2)
        light = {'top': 1.1, 'bottom': 0.62, 'right': 0.9, 'front': 1.0, 'left': 0.9, 'back': 0.82}
        for part in parts:
            for side, (x, y, fw, fh) in self.faces(part).items():
                for j in range(y, y + fh):
                    for i in range(x, x + fw):
                        _, _, colour, shade = seeds[which[j, i]]
                        gap = fw > 2 and fh > 2 and ((i + 1 < x + fw and which[j, i + 1] != which[j, i]) or (j + 1 < y + fh and which[j + 1, i] != which[j, i]))
                        self.rgb[j, i] = np.array(DARK, float) * 1.3 if gap else np.array(colour, float) * shade * light[side] * (0.96 + 0.08 * self.r.random())
                        self.a[j, i] = 255
                        self.glow[j, i] = (230, 110 + 40 * self.r.random(), 30, 255) if gap else (0, 0, 0, 0)

    def eye(self, part, side, x, y, w=2, h=2):
        self.dot(part, side, x, y, DARK, w, h)
        fx, fy, _, _ = self.faces(part)[side]
        self.glow[fy + y:fy + y + h, fx + x:fx + x + w] = (255, 244, 190, 255)

    def save(self):
        super().save()
        Image.fromarray(np.clip(self.glow, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/{self.name}_glow.png')


SKULL, JAW, NECK, HORN, TOOTH = (0, 0, 12, 10, 12), (0, 22, 10, 3, 10), (0, 35, 8, 8, 8), (48, 0, 2, 7, 2), (56, 0, 1, 2, 1)
p = Shards('old_crazing', 64, 64, (SKULL, JAW, NECK, HORN, TOOTH))
p.eye(SKULL, 'front', 1, 3, 3, 2)
p.eye(SKULL, 'front', 8, 3, 3, 2)
p.eye(SKULL, 'right', 8, 3, 2, 2)
p.eye(SKULL, 'left', 2, 3, 2, 2)
p.box(TOOTH, (226, 214, 190), 0.03)
fx, fy, w, h = p.faces(JAW)['top']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = np.array(DARK) * 0.9
p.glow[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = (255, 120, 30, 90)
p.save()

LENGTH, BLADE = (0, 0, 14, 12, 14), (56, 0, 2, 6, 2)
p = Shards('old_crazing_part', 64, 32, (LENGTH, BLADE))
p.shade_down(LENGTH, 0.25)
p.save()

# The Bottle Kiln: courses of brick, bands of iron, soot round its neck, and a fire door in front.
# Its fire is a picture of its own, laid over while it burns.
BRICK, MORTAR, IRON, SOOT = (158, 84, 60), (96, 62, 52), (66, 62, 64), (40, 34, 32)
BELLY, SHOULDER, NECK, LEG = (0, 0, 24, 16, 24), (0, 40, 16, 8, 16), (96, 0, 8, 12, 8), (96, 20, 5, 10, 5)
p = Picture('bottle_kiln', 128, 64)
fire = np.zeros((64, 128, 4))
for part in (BELLY, SHOULDER, NECK, LEG):
    p.box(part, BRICK, 0.05)
    for side, (x, y, w, h) in p.faces(part).items():
        for j in range(h):
            for i in range(w):
                # Courses three high, every other one set half a brick along.
                if j % 3 == 2 or (i + (j // 3 % 2) * 3) % 6 == 5:
                    p.rgb[y + j, x + i] = np.array(MORTAR, float) * (0.9 + 0.2 * p.r.random()) * (1.0 if side != 'bottom' else 0.7)
p.band(BELLY, 1, IRON, 0.9)
p.band(BELLY, 14, IRON, 0.9)
p.band(SHOULDER, 6, IRON, 0.9)
p.shade_down(LEG, 0.35)
# Soot, heavier towards the top of the neck, and all over its mouth.
for side in ('right', 'front', 'left', 'back'):
    fx, fy, w, h = p.faces(NECK)[side]
    for j in range(h):
        p.rgb[fy + j, fx:fx + w] = p.rgb[fy + j, fx:fx + w] * (j / h * 0.8 + 0.2) + np.array(SOOT, float) * (1 - (j / h * 0.8 + 0.2))
fx, fy, w, h = p.faces(NECK)['top']
p.rgb[fy:fy + h, fx:fx + w] = np.array(SOOT) * 0.8
p.rgb[fy + 2:fy + h - 2, fx + 2:fx + w - 2] = (12, 10, 10)
fire[fy + 2:fy + h - 2, fx + 2:fx + w - 2] = (255, 150, 40, 255)
# The fire door: an arch, with eyes over it that are holes into the fire.
fx, fy, w, h = p.faces(BELLY)['front']
DOOR = ['..######..', '.########.', '##########', '##########', '##########', '##########', '##########', '##########']
for j, row in enumerate(DOOR):
    for i, ch in enumerate(row):
        if ch == '#':
            x, y = fx + 7 + i, fy + 6 + j
            rim = j == 0 or row[i - 1] != '#' if i > 0 else True
            rim = rim or i == len(row) - 1 or row[i + 1] != '#' or (j > 0 and DOOR[j - 1][i] != '#')
            p.rgb[y, x] = IRON if rim else (16, 12, 12)
            if not rim:
                heat = j / (len(DOOR) - 1)
                fire[y, x] = (255, 110 + 130 * heat * (0.7 + 0.3 * p.r.random()), 30 + 90 * heat * p.r.random(), 255)
for ex in (5, 16):
    p.rgb[fy + 3:fy + 5, fx + ex:fx + ex + 3] = (16, 12, 12)
    fire[fy + 3:fy + 5, fx + ex:fx + ex + 3] = (255, 220, 120, 255)
# Light leaks between the courses round the belly.
for side in ('right', 'left', 'back'):
    fx, fy, w, h = p.faces(BELLY)[side]
    for j in range(5, h - 2, 3):
        for i in range(2, w - 2):
            if p.r.random() < 0.3:
                fire[fy + j, fx + i] = (255, 120, 30, 200)
p.save()
Image.fromarray(np.clip(fire, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/bottle_kiln_glow.png')

# ---- The Empress of Kaolin: white porcelain painted in blue, with gold at her brow, her shoulder and her hilt ----
WHITE, BLUE, GOLD, STEEL, BLUSH = (238, 240, 242), (62, 96, 172), (214, 170, 62), (206, 216, 232), (236, 196, 196)
LOWER, UPPER, HEM, BODY, HEAD, BUN, TIARA = (0, 0, 12, 10, 12), (48, 0, 8, 6, 8), (0, 22, 14, 2, 14), (56, 14, 6, 8, 4), (0, 38, 6, 6, 6), (24, 38, 4, 3, 4), (40, 38, 6, 2, 1)
ARM, GUARD, PLATE, BLADE = (80, 0, 2, 10, 2), (80, 12, 3, 1, 3), (76, 16, 4, 2, 4), (56, 26, 1, 16, 1)
p = Picture('empress', 96, 64)
for part in (LOWER, UPPER, BODY, ARM, HEM, HEAD):
    p.box(part, WHITE, 0.02)
p.shade_down(LOWER, 0.07)
# The skirt: a blue line at the waist and where it widens, and above the hem a border of leaves, as on a plate.
p.band(UPPER, 0, BLUE, 0.85)
p.band(UPPER, 5, BLUE, 0.35)
p.band(LOWER, 0, BLUE, 0.8)
p.band(LOWER, 8, BLUE, 0.85)
for side in ('right', 'front', 'left', 'back'):
    fx, fy, w, h = p.faces(LOWER)[side]
    for i in range(w):
        # Leaves: every other point one higher.
        p.rgb[fy + (6 if i % 2 else 7), fx + i] = BLUE
    # A flower on each side: a ring of blue round a point of gold.
    for dx, dy in ((0, -1), (-1, 0), (1, 0), (0, 1)):
        p.rgb[fy + 3 + dy, fx + w // 2 + dx] = BLUE
        p.rgb[fy + 3 + dy, fx + w // 2 - 1 + dx] = BLUE
    p.rgb[fy + 3, fx + w // 2 - 1:fx + w // 2 + 1] = GOLD
    # And a small one to each side of it.
    for off in (2, w - 3):
        p.rgb[fy + 3, fx + off] = np.array(BLUE) * 0.6 + np.array(WHITE) * 0.4
p.band(HEM, 0, BLUE, 0.9)
p.band(HEM, 1, GOLD, 0.9)
# The bodice: a blue collar, a line down the front, a gold belt.
p.band(BODY, 0, BLUE, 0.85)
p.band(BODY, 7, GOLD, 0.9)
fx, fy, w, h = p.faces(BODY)['front']
p.rgb[fy + 1:fy + 7, fx + w // 2 - 1:fx + w // 2 + 1] = np.array(BLUE) * 0.55 + np.array(WHITE) * 0.45
p.band(ARM, 0, BLUE, 0.8)
p.band(ARM, 8, BLUE, 0.8)
p.band(ARM, 9, GOLD, 0.6)
# The face: two dark eyes, a small mouth, a little colour on the cheeks. Hair painted on in blue.
p.band(HEAD, 0, BLUE, 0.95)
for side in ('right', 'left', 'back'):
    fx, fy, w, h = p.faces(HEAD)[side]
    p.rgb[fy:fy + (4 if side == 'back' else 3), fx:fx + w] = BLUE
fx, fy, w, h = p.faces(HEAD)['top']
p.rgb[fy:fy + h, fx:fx + w] = BLUE
p.dot(HEAD, 'front', 1, 2, (28, 40, 84))
p.dot(HEAD, 'front', 4, 2, (28, 40, 84))
p.dot(HEAD, 'front', 2, 4, (176, 70, 80), 2)
p.dot(HEAD, 'front', 0, 3, BLUSH)
p.dot(HEAD, 'front', 5, 3, BLUSH)
p.box(BUN, BLUE, 0.04)
p.band(BUN, 2, GOLD, 0.9)
p.box(TIARA, GOLD, 0.04)
p.dot(TIARA, 'front', 2, 0, BLUE, 2)
p.box(PLATE, GOLD, 0.04)
p.band(PLATE, 1, BLUE, 0.7)
p.box(GUARD, GOLD, 0.04)
p.box(BLADE, STEEL, 0.02)
p.save()

# ---- The Kiln King: baked longer than anyone, dark and sooty, with a crown of blackened clay. BossRenderers.java has the boxes. ----
# Four more pictures are laid over him: his cracks as they spread while he is baked, in three steps, each with all of the one
# before; the same cracks full of light, with his eyes, his seal and the stones of his crown, once he is crazed; and the heat
# of him when he is overbaked.
KING, KING_DARK, CROWN, SOOT_K = (156, 88, 60), (96, 54, 42), (62, 46, 42), (44, 36, 34)
K_TORSO, K_HEAD, K_BAND, K_TINE, K_ARM, K_LEG, K_PAD = (0, 0, 16, 14, 9), (52, 0, 10, 9, 9), (0, 24, 12, 3, 11), (48, 24, 2, 5, 2), (60, 24, 5, 16, 5), (84, 24, 6, 12, 6), (0, 40, 7, 4, 7)
p = Baked('kiln_king', 128, 64, (K_TORSO, K_HEAD, K_ARM, K_LEG, K_PAD))
for part in (K_TORSO, K_HEAD, K_ARM, K_LEG, K_PAD):
    p.box(part, KING, 0.05)
    p.edges(part, 0.7)
p.shade_down(K_LEG, 0.3)
p.shade_down(K_TORSO, 0.12)
p.band(K_TORSO, 4, KING_DARK, 0.6)
p.band(K_TORSO, 10, KING_DARK, 0.6)
p.band(K_TORSO, 13, SOOT_K, 0.7)
p.band(K_ARM, 12, KING_DARK, 0.7)
p.band(K_ARM, 13, SOOT_K, 0.5)
p.band(K_LEG, 5, KING_DARK, 0.6)
p.band(K_LEG, 11, SOOT_K, 0.6)
p.box(K_PAD, KING_DARK, 0.05)
p.edges(K_PAD, 0.7)
p.band(K_PAD, 3, SOOT_K, 0.7)
king_glow = np.zeros((64, 128, 4))
# His seal on his chest: a ring, as the eye of a kiln, dark while he is whole.
fx, fy, w, h = p.faces(K_TORSO)['front']
SEAL = ['.####.', '#....#', '#.##.#', '#.##.#', '#....#', '.####.']
for j, row in enumerate(SEAL):
    for i, ch in enumerate(row):
        x, y = fx + 5 + i, fy + 5 + j
        p.rgb[y, x] = SOOT_K if ch == '#' else np.array(KING_DARK) * 0.8
        king_glow[y, x] = (255, 150, 40, 255) if ch == '#' else (255, 226, 150, 255) if 2 <= i <= 3 and 2 <= j <= 3 else (255, 110, 30, 140)
# The face: two deep eyes under a heavy brow, a mouth that is a slit, and a beard in lines.
fx, fy, w, h = p.faces(K_HEAD)['front']
p.rgb[fy + 2, fx + 1:fx + w - 1] = np.array(KING_DARK) * 0.9
for ex in (2, 6):
    p.rgb[fy + 3:fy + 5, fx + ex:fx + ex + 2] = (20, 14, 14)
    p.rgb[fy + 4, fx + ex] = EMBER
    king_glow[fy + 3:fy + 5, fx + ex:fx + ex + 2] = (255, 236, 170, 255)
p.rgb[fy + 6, fx + 3:fx + 7] = (24, 16, 16)
king_glow[fy + 6, fx + 3:fx + 7] = (255, 140, 40, 255)
for i in range(1, w - 1, 2):
    p.rgb[fy + 7:fy + 9, fx + i] = np.array(KING_DARK) * 0.85
for side in ('right', 'left', 'back'):
    sx, sy, sw, sh = p.faces(K_HEAD)[side]
    p.rgb[sy + 6:sy + 9, sx:sx + sw] *= 0.8
# The crown: blackened, with a stone like a coal in the middle of each side and paler tips to its points.
p.parts = (K_TORSO, K_HEAD, K_ARM, K_LEG, K_PAD)
p.box(K_BAND, CROWN, 0.05)
p.band(K_BAND, 0, (104, 78, 60), 0.8)
# Seen from above it is a ring: his head shows inside the rim.
fx, fy, w, h = p.faces(K_BAND)['top']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = np.array(KING) * 0.8
p.rgb[fy + 1, fx + 1:fx + w - 1] = np.array(KING) * 0.55
p.rgb[fy + 1:fy + h - 1, fx + 1] = np.array(KING) * 0.6
for side in ('right', 'front', 'left', 'back'):
    sx, sy, sw, sh = p.faces(K_BAND)[side]
    p.rgb[sy + 1, sx + sw // 2 - 1:sx + sw // 2 + 1] = EMBER
    king_glow[sy + 1, sx + sw // 2 - 1:sx + sw // 2 + 1] = (255, 200, 90, 255)
p.box(K_TINE, CROWN, 0.05)
p.band(K_TINE, 0, (150, 112, 80), 0.9)
p.band(K_TINE, 1, (104, 78, 60), 0.6)
Picture.save(p)

# The cracks: crooked lines from rim to rim across every side that can hold one. More on the big sides.
r = rng('kiln_king_cracks')
cracks = []
for part in (K_TORSO, K_HEAD, K_ARM, K_LEG, K_PAD):
    for side, (x, y, fw, fh) in p.faces(part).items():
        if fw < 4 or fh < 4 or side == 'bottom':
            continue
        for _ in range(1 + fw * fh // 60):
            along = r.random() < fw / (fw + fh)
            i, j = (0, int(r.integers(1, fh - 1))) if along else (int(r.integers(1, fw - 1)), 0)
            lean, line = 0, []
            while 0 <= i < fw and 0 <= j < fh:
                line.append((x + i, y + j))
                if r.random() < 0.35:
                    lean = int(r.integers(-1, 2))
                if along:
                    i, j = i + 1, j + (lean if r.random() < 0.6 else 0)
                else:
                    i, j = i + (lean if r.random() < 0.6 else 0), j + 1
            cracks.append(line)
order = r.permutation(len(cracks))
for step in (1, 2, 3):
    dark = np.zeros((64, 128, 4))
    for k in order[:len(cracks) * step // 3]:
        for x, y in cracks[k]:
            dark[y, x] = (26, 16, 14, 235)
    Image.fromarray(dark.astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/kiln_king_cracks_{step}.png')
hot = np.zeros((64, 128, 4))
for part in (K_TORSO, K_HEAD, K_ARM, K_LEG, K_PAD):
    for side, (x, y, fw, fh) in p.faces(part).items():
        for j in range(fh):
            for i in range(fw):
                if king_glow[y + j, x + i, 3] == 0:
                    king_glow[y + j, x + i] = (255, 120, 30, 22)
                rim = i in (0, fw - 1) or j in (0, fh - 1)
                # Hottest low down, where the floor is.
                low = j / max(1, fh - 1) if side in ('right', 'front', 'left', 'back') else 0.5
                hot[y + j, x + i] = (255, 90 + 50 * r.random(), 20, (50 if rim else 90 + 30 * r.random()) + 50 * low)
for line in cracks:
    for x, y in line:
        king_glow[y, x] = (255, 150 + 50 * r.random(), 50, 255)
Image.fromarray(np.clip(king_glow, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/kiln_king_glow.png')
Image.fromarray(np.clip(hot, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/kiln_king_hot.png')

# Glaze that has run onto the floor: one flat sheet, seen from above. Thick and molten, bright where it is deepest, with a ragged edge.
r = rng('glaze_run')
run = np.zeros((48, 160, 4))
bump = r.random((7, 7))
for j in range(40):
    for i in range(40):
        dx, dy = i - 19.5, j - 19.5
        far = np.hypot(dx, dy)
        turn = np.arctan2(dy, dx)
        # The edge wanders in and out as it goes round.
        edge = 15.5 + 3.2 * np.sin(turn * 3 + 1.0) + 1.6 * np.sin(turn * 7 + 2.0) + 1.0 * (r.random() - 0.5)
        if far > edge:
            continue
        deep = 1 - far / edge
        swirl = 0.5 + 0.5 * np.sin(far * 0.9 + turn * 2 + bump[j * 7 // 40, i * 7 // 40] * 3)
        heat = min(1, deep * 1.3 + 0.25 * swirl)
        run[j, 40 + i] = (255, 96 + 140 * heat, 20 + 110 * heat * heat, 255 if far < edge - 1.2 else 170)
        if far > edge - 1.2:
            run[j, 40 + i, :3] = (150, 60, 24)
Image.fromarray(np.clip(run, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/glaze_run.png')

# ---- The animals of the caves ----
GLAZES = {'celadon': (0xA9, 0xC9, 0xA4), 'tenmoku': (0x3A, 0x24, 0x16), 'cobalt': (0x1F, 0x3F, 0x9E), 'ash': (0x8A, 0x94, 0x78), 'crackle': (0xEC, 0xE6, 0xD6), 'lustre': (0xD9, 0xA9, 0x3A)}

# Glaze beetle: a dark animal under a shell of one glaze, with a line down the middle and a streak of light.
CHITIN = (44, 38, 40)
SHELL, HEAD, LEG, FEELER = (0, 0, 6, 3, 7), (0, 10, 4, 2, 3), (0, 15, 3, 1, 1), (8, 15, 1, 1, 2)
for glaze, colour in GLAZES.items():
    p = Picture(f'glaze_beetle_{glaze}', 32, 32)
    c = np.array(colour, float)
    # The darkest glaze would not show against the animal under it.
    if c.max() < 90:
        c = c * 1.5 + 14
    p.box(SHELL, c, 0.04)
    p.shade_down(SHELL, 0.35)
    fx, fy, w, h = p.faces(SHELL)['top']
    for j in range(h):
        for i in range(w):
            if i in (w // 2 - 1, w // 2) and j > 0:
                p.rgb[fy + j, fx + i] *= 0.74
            elif (i == 1 and 1 <= j <= 3) or (i == 4 and j == 2):
                p.rgb[fy + j, fx + i] = p.rgb[fy + j, fx + i] * 0.45 + 255 * 0.55
    if glaze == 'crackle':
        for side in ('top', 'right', 'left', 'back'):
            fx, fy, w, h = p.faces(SHELL)[side]
            for _ in range(5):
                x, y = int(p.r.integers(0, w)), int(p.r.integers(0, h))
                p.rgb[fy + y, fx + x] = (120, 110, 100)
    p.band(SHELL, 2, CHITIN, 0.85)
    p.box(HEAD, CHITIN, 0.1)
    p.dot(HEAD, 'front', 0, 0, (230, 200, 120))
    p.dot(HEAD, 'front', 3, 0, (230, 200, 120))
    p.box(LEG, CHITIN, 0.1)
    p.box(FEELER, (70, 60, 60), 0.1)
    p.save()

# Kiln moth: ash grey and soft, with a ring like a kiln's eye on each wing and a rim as if singed.
ASH_GREY, ASH_DARK, SINGED = (176, 170, 160), (104, 98, 94), (60, 46, 40)
BODY, HEAD, WING, FEELER = (0, 0, 2, 2, 5), (0, 8, 3, 2, 2), (0, 13, 6, 1, 5), (16, 0, 1, 2, 1)
p = Picture('kiln_moth', 32, 32)
p.box(BODY, ASH_DARK, 0.12)
p.box(HEAD, ASH_DARK, 0.1)
p.dot(HEAD, 'front', 0, 0, (20, 16, 16))
p.dot(HEAD, 'front', 2, 0, (20, 16, 16))
p.box(FEELER, ASH_GREY, 0.1)
p.box(WING, ASH_GREY, 0.1)
for side in ('top', 'bottom'):
    fx, fy, w, h = p.faces(WING)[side]
    for j in range(h):
        for i in range(w):
            # The far edge is the outer one on the top side, and the near one underneath.
            out = i == 0 if side == 'top' else i == w - 1
            if out or j == h - 1:
                p.rgb[fy + j, fx + i] = np.array(SINGED, float) * (0.9 + 0.3 * p.r.random())
            elif (i + j) % 3 == 0:
                p.rgb[fy + j, fx + i] *= 0.86
    ex = 2 if side == 'top' else w - 3
    p.rgb[fy + 1:fy + 4, fx + ex - 1:fx + ex + 2] = ASH_DARK
    p.rgb[fy + 2, fx + ex] = (255, 150, 50)
p.save()

# Sherd crab: red-brown, in a cup of pale ware with a blue band. The cup has no top and its rim is broken.
CRAB_C, CRAB_DARK, WARE, WARE_BLUE = (168, 84, 60), (110, 52, 42), (222, 212, 192), (60, 86, 150)
CUP, BODY, CLAW, LEG, EYE = (0, 0, 6, 5, 6), (0, 12, 5, 2, 4), (0, 19, 2, 2, 3), (12, 19, 3, 1, 1), (20, 12, 1, 2, 1)
p = Picture('sherd_crab', 32, 32)
p.box(CUP, WARE, 0.04)
p.shade_down(CUP, 0.2)
p.band(CUP, 3, WARE_BLUE, 0.9)
fx, fy, w, h = p.faces(CUP)['top']
p.a[fy:fy + h, fx:fx + w] = 0
fx, fy, w, h = p.faces(CUP)['bottom']
p.rgb[fy:fy + h, fx:fx + w] *= 0.6
# Bites out of the rim. The four sides lie in one row on the picture, so the breaks run round the cup.
BREAKS = [0, 1, 2, 1, 0, 0, 1, 0, 0, 0, 1, 2, 2, 1, 0, 0, 0, 1, 0, 0, 2, 1, 0, 0]
fx, fy = CUP[0], CUP[1] + CUP[4]
for i, deep in enumerate(BREAKS):
    p.a[fy:fy + deep, fx + i] = 0
    if deep < CUP[3]:
        p.rgb[fy + deep, fx + i] = np.array(WARE, float) * 1.08
p.box(BODY, CRAB_C, 0.08)
fx, fy, w, h = p.faces(BODY)['top']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] *= 0.86
p.box(CLAW, CRAB_C, 0.08)
fx, fy, w, h = p.faces(CLAW)['front']
p.rgb[fy:fy + h, fx:fx + w] = CRAB_DARK
p.dot(CLAW, 'top', 0, 0, (232, 200, 180), 2, 1)
p.box(LEG, CRAB_DARK, 0.1)
p.box(EYE, CRAB_C, 0.05)
for side in ('front', 'right', 'left', 'back', 'top'):
    p.dot(EYE, side, 0, 0, (20, 16, 16))
p.save()

# Lurking jar: the shape and the colour of a plain pot, as they stand about above. Its two halves meet in a line
# that is a little darker than the rest. Inside it is dark, with a tongue.
JAR_C, JAR_DARK, MAW, TONGUE = (150, 82, 64), (118, 62, 50), (30, 14, 16), (150, 44, 48)
LOWER, UPPER, NECK, RIM, TOOTH = (0, 0, 14, 11, 14), (0, 25, 14, 5, 14), (0, 44, 6, 1, 6), (24, 44, 8, 3, 8), (0, 56, 1, 2, 1)
p = Picture('lurking_jar', 64, 64)
for part in (LOWER, UPPER, NECK, RIM):
    p.box(part, JAR_C, 0.05)
    for side in ('right', 'front', 'left', 'back'):
        # Darker down the corners, as a pot's sides are.
        fx, fy, w, h = p.faces(part)[side]
        p.rgb[fy:fy + h, fx] *= 0.86
        p.rgb[fy:fy + h, fx + w - 1] *= 0.86
p.shade_down(LOWER, 0.12)
p.band(LOWER, 10, JAR_DARK, 0.5)
p.band(UPPER, 0, JAR_DARK, 0.35)
p.band(UPPER, 4, JAR_DARK, 0.3)
# The mouth: the top of the lower half and the underside of the upper one.
fx, fy, w, h = p.faces(LOWER)['top']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = MAW
p.rgb[fy + 3:fy + h - 2, fx + 4:fx + w - 4] = TONGUE
p.rgb[fy + 4:fy + h - 3, fx + w // 2 - 1:fx + w // 2 + 1] = np.array(TONGUE) * 0.8
fx, fy, w, h = p.faces(UPPER)['bottom']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = MAW
# The neck is open, and dark inside.
fx, fy, w, h = p.faces(RIM)['top']
p.rgb[fy + 1:fy + h - 1, fx + 1:fx + w - 1] = np.array(JAR_DARK) * 0.6
p.box(TOOTH, (236, 228, 204), 0.03)
p.save()

# ---- Spawn eggs: the animal's own two colours on the shape of an egg. ----
EGG = ['.....####.....', '....######....', '...########...', '..##########..', '..##########..', '.############.', '.############.', '.############.', '.############.', '.############.', '..##########..', '...########...', '....######....']
for name, shell, spots in (('slipworm', WET, (198, 184, 160)), ('potbelly', POT, POT_DARK), ('urnback', URN_C, HIDE), ('clay_pigeon', PALE, TIP), ('marsh_hound', MUD, (232, 200, 90)), ('wild_lump', HEAP, DAMP),
                           ('crackhound', BAKED, EMBER), ('steamer', BAKED, (236, 236, 230)), ('kiln_ox', BAKED, BAKED_DARK), ('gargoyle', BAKED_PALE, BAKED_DARK), ('sherdling', POTS[2], POTS[3]), ('old_crazing', POTS[4], (255, 170, 60)), ('bottle_kiln', (158, 84, 60), (255, 150, 40)), ('empress', (238, 240, 242), (62, 96, 172)), ('kiln_king', (156, 88, 60), (255, 170, 60)),
                           ('glaze_beetle', CHITIN, GLAZES['cobalt']), ('kiln_moth', ASH_GREY, SINGED), ('sherd_crab', WARE, CRAB_C), ('lurking_jar', JAR_C, (236, 228, 204))):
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

# ---- Where the King's fire is out: each of his own as a statue, the grey of ash with a little of its clay left ----
COLD = ('crackhound', 'steamer', 'kiln_ox', 'gargoyle', 'sherdling', 'bottle_kiln', 'old_crazing', 'old_crazing_part')
for name in COLD:
    im = np.asarray(Image.open(f'{OUT}/entity/beast/{name}.png').convert('RGBA')).astype(float)
    lum = im[..., :3] @ np.array((0.3, 0.59, 0.11))
    # Flatter than it was, so that the light is gone out of it, and a shade cooler.
    ash = (lum[..., None] * 0.62 + 52) * np.array((0.97, 0.98, 1.02))
    im[..., :3] = im[..., :3] * 0.14 + ash * 0.86
    Image.fromarray(np.clip(im, 0, 255).astype(np.uint8), 'RGBA').save(f'{OUT}/entity/beast/{name}_cold.png')

if len(sys.argv) > 2:
    names = ['slipworm', 'potbelly', 'potbelly_empty', 'urnback', 'clay_pigeon', 'marsh_hound', 'wild_lump', 'crackhound', 'steamer', 'kiln_ox', 'gargoyle', 'sherdling',
             'crackhound_hot', 'crackhound_cracks', 'kiln_ox_cracks', 'steamer_hot', 'old_crazing', 'old_crazing_glow', 'old_crazing_part', 'old_crazing_part_glow', 'bottle_kiln', 'bottle_kiln_glow',
             'glaze_beetle_celadon', 'glaze_beetle_tenmoku', 'glaze_beetle_cobalt', 'glaze_beetle_ash', 'glaze_beetle_crackle', 'glaze_beetle_lustre', 'kiln_moth', 'sherd_crab', 'lurking_jar', 'empress', 'kiln_king', 'kiln_king_cracks_3', 'kiln_king_glow', 'kiln_king_hot', 'glaze_run']
    rows = (len(names) + 3) // 4
    sheet = Image.new('RGBA', (4 * 264, rows * 264 + 72), (70, 90, 70, 255))
    for i, n in enumerate(names):
        im = Image.open(f'{OUT}/entity/beast/{n}.png')
        k = 256 // max(im.size)
        big = im.resize((im.width * k, im.height * k), Image.NEAREST)
        sheet.paste(big, ((i % 4) * 264 + 4, (i // 4) * 264 + 4), big)
    eggs = [n for n in names + ['glaze_beetle'] if os.path.exists(f'{OUT}/item/{n}_spawn_egg.png')]
    for i, n in enumerate(eggs):
        sheet.paste(Image.open(f'{OUT}/item/{n}_spawn_egg.png').resize((64, 64), Image.NEAREST), (i * 72 + 4, rows * 264 + 4))
    sheet.save(sys.argv[2])
