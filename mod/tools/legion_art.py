#!/usr/bin/env python3
"""Draws what the Legion's part of the mod adds as blocks, and writes their small data files.

    python3 mod/tools/legion_art.py mod/src/main/resources

Mended shards, broken pot joined with gold, which the Mended build with: it is drawn from the picture of
shards that underclay_textures.py makes, so run that one first. The mirror of the Kaolin Court, porcelain
glazed until it shows whoever stands before it. And what the Great Kiln is built of: its brick, its floor
whole and cracked, its door, the seat of a cone empty and with each of the four in it, and its embers,
alight and out.
"""
import json
import os
import random
import sys

from PIL import Image

root = sys.argv[1]
tex = os.path.join(root, 'assets/clayfolk/textures/block')


def write(path, data):
    path = os.path.join(root, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        f.write(json.dumps(data, indent='\t') + '\n')


def mended():
    """Pale shards, close fitted, with seams of gold where they were joined."""
    src = Image.open(os.path.join(tex, 'shards.png')).convert('RGB')
    out = Image.new('RGBA', (16, 16))
    r = random.Random(41)
    for y in range(16):
        for x in range(16):
            p = src.getpixel((x, y))
            grey = sum(p) / 3
            # Washed and fitted: paler, and with less between the pieces.
            v = 0.55 + 0.45 * grey / 150
            out.putpixel((x, y), (min(255, int(214 * v)), min(255, int(196 * v)), min(255, int(172 * v)), 255))
    gold, bright, dark = (232, 178, 48), (255, 226, 122), (160, 110, 30)
    # Three seams that wander from edge to edge and meet. They leave and enter at the same places, so blocks join.
    for (x, y, dx, dy, n) in ((0, 5, 1, 0, 16), (9, 0, 0, 1, 16), (4, 15, 1, -1, 7)):
        for i in range(n):
            px, py = x % 16, y % 16
            out.putpixel((px, py), bright if r.random() < 0.3 else gold)
            # A shadow under each seam, so it lies in a groove.
            below = (px, (py + 1) % 16) if dx else ((px + 1) % 16, py)
            if out.getpixel(below)[:3] not in (gold, bright):
                q = out.getpixel(below)
                out.putpixel(below, tuple(int(c * 0.82) for c in q[:3]) + (255,))
            x += dx
            y += dy
            middle = 3 < i < n - 3
            if dx and not dy and middle and r.random() < 0.35:
                y += r.choice((-1, 1))
            if dy and not dx and middle and r.random() < 0.35:
                x += r.choice((-1, 1))
        _ = dark
    out.save(os.path.join(tex, 'mended_shards.png'))


mended()
write('assets/clayfolk/blockstates/mended_shards.json', {'variants': {'': {'model': 'clayfolk:block/mended_shards'}}})
write('assets/clayfolk/models/block/mended_shards.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'clayfolk:block/mended_shards'}})
write('assets/clayfolk/items/mended_shards.json', {'model': {'type': 'minecraft:model', 'model': 'clayfolk:block/mended_shards'}})
write('data/clayfolk/loot_table/blocks/mended_shards.json', {
    'type': 'minecraft:block',
    'pools': [{'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:mended_shards'}], 'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'}}],
    'random_sequence': 'clayfolk:blocks/mended_shards'})


def mirror():
    """Pale and cold, with streaks of light that run up to the right, and a thin white edge."""
    out = Image.new('RGBA', (16, 16))
    r = random.Random(77)
    for y in range(16):
        for x in range(16):
            # Where the light lies: two bands across the corner.
            d = (x + (15 - y)) % 16
            v = 1.0 if d in (5, 6) else 0.93 if d in (4, 7, 12) else 0.8 + 0.04 * r.random()
            c = (int(198 * v + 40 * (v - 0.8)), int(214 * v + 40 * (v - 0.8)), int(228 * v + 30 * (v - 0.8)))
            if x in (0, 15) or y in (0, 15):
                c = (236, 233, 226)
            out.putpixel((x, y), tuple(min(255, k) for k in c) + (255,))
    out.save(os.path.join(tex, 'court_mirror.png'))


def cube(name):
    write('assets/clayfolk/blockstates/%s.json' % name, {'variants': {'': {'model': 'clayfolk:block/%s' % name}}})
    write('assets/clayfolk/models/block/%s.json' % name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'clayfolk:block/%s' % name}})
    write('assets/clayfolk/items/%s.json' % name, {'model': {'type': 'minecraft:model', 'model': 'clayfolk:block/%s' % name}})
    write('data/clayfolk/loot_table/blocks/%s.json' % name, {
        'type': 'minecraft:block',
        'pools': [{'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:%s' % name}], 'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'}}],
        'random_sequence': 'clayfolk:blocks/%s' % name})


mirror()
cube('court_mirror')


def great():
    """What the Great Kiln is built of. Everything is dark and red, fired too long."""
    r = random.Random(230)

    def new(fill):
        img = Image.new('RGBA', (16, 16))
        for y in range(16):
            for x in range(16):
                img.putpixel((x, y), fill(x, y))
        return img

    def shade(c, v):
        return tuple(max(0, min(255, int(k * v))) for k in c) + (255,)

    # Brick: long courses, dark mortar, and here and there a brick burnt almost black.
    burnt = {(cx, cy) for cx in range(3) for cy in range(4) if r.random() < 0.18}

    def brick(x, y):
        row = y // 4
        off = 4 if row % 2 else 0
        if y % 4 == 3 or (x + off) % 8 == 7:
            return shade((44, 24, 22), 0.9 + 0.2 * r.random())
        cell = (((x + off) // 8) % 3, row)
        base = (62, 30, 28) if cell in burnt else (124, 52, 40)
        return shade(base, 0.86 + 0.24 * r.random() + (0.08 if y % 4 == 0 else 0))
    new(brick).save(os.path.join(tex, 'great_kiln_brick.png'))

    # The floor: one baked sheet, darker, with the marks of the fire running across it.
    def floor(x, y):
        v = 0.8 + 0.25 * r.random()
        if (x * 3 + y * 5) % 16 in (0, 1) and r.random() < 0.7:
            v *= 0.7
        return shade((92, 58, 46), v)
    whole = new(floor)
    whole.save(os.path.join(tex, 'great_kiln_floor.png'))

    # The same, cracked: black lines from edge to edge that meet.
    cracked = whole.copy()
    for (x, y, dx, dy, n) in ((0, 6, 1, 0, 16), (10, 0, 0, 1, 16), (3, 15, 1, -1, 8), (15, 2, -1, 1, 6)):
        for i in range(n):
            cracked.putpixel((x % 16, y % 16), (22, 14, 12, 255))
            x += dx
            y += dy
            if 2 < i < n - 3 and r.random() < 0.4:
                if dx and not dy:
                    y += r.choice((-1, 1))
                elif dy and not dx:
                    x += r.choice((-1, 1))
    cracked.save(os.path.join(tex, 'cracked_kiln_floor.png'))

    # The door: a slab of fired clay, paler than the wall, with a ring pressed into it and a dark rim.
    def door(x, y):
        d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
        v = 0.9 + 0.2 * r.random()
        if x in (0, 15) or y in (0, 15):
            return shade((70, 36, 28), v)
        if 4.3 <= d < 5.4:
            return shade((98, 50, 34), v)
        return shade((168, 92, 58), v)
    new(door).save(os.path.join(tex, 'great_kiln_door.png'))

    # A seat: brick with a dark hollow in it. A cone stands in the hollow, in its colour, or nothing does.
    cones = {'empty': None, 'wet': (96, 132, 150), 'shard': (196, 186, 164), 'ember': (236, 120, 40), 'white': (240, 240, 236)}
    plain = Image.open(os.path.join(tex, 'great_kiln_brick.png'))
    for name, colour in cones.items():
        img = plain.copy()
        for y in range(3, 14):
            for x in range(4, 12):
                img.putpixel((x, y), shade((26, 14, 14), 0.9 + 0.3 * r.random()))
        if colour:
            # A cone: a point at the top, wider towards its foot.
            for y in range(5, 13):
                half = (y - 4) * 3 // 8
                for x in range(8 - 1 - half, 8 + 1 + half):
                    lit = 1.12 if x < 8 else 0.86
                    img.putpixel((x, y), shade(colour, lit * (0.94 + 0.1 * r.random())))
        img.save(os.path.join(tex, 'cone_seat_%s.png' % name))

    # Embers: coals, bright in the cracks between them. Out, they are grey ash with the same cracks gone dark.
    spots = [(r.randrange(16), r.randrange(16)) for _ in range(9)]

    def near(x, y):
        best = sorted(min(abs(x - sx), 16 - abs(x - sx)) + min(abs(y - sy), 16 - abs(y - sy)) for sx, sy in spots)
        return best[1] - best[0]

    def embers(x, y):
        edge = near(x, y)
        if edge <= 0:
            return shade((255, 214, 96), 0.92 + 0.1 * r.random())
        if edge == 1:
            return shade((236, 108, 32), 0.9 + 0.15 * r.random())
        return shade((112, 30, 18), 0.8 + 0.3 * r.random())

    def ash(x, y):
        edge = near(x, y)
        return shade((34, 30, 30) if edge <= 0 else (70, 64, 62) if edge == 1 else (98, 92, 88), 0.85 + 0.25 * r.random())
    new(embers).save(os.path.join(tex, 'great_kiln_embers.png'))
    new(ash).save(os.path.join(tex, 'great_kiln_embers_out.png'))


def state(name, variants):
    """A block with more than one look: one model of a whole cube for each."""
    write('assets/clayfolk/blockstates/%s.json' % name, {'variants': {k: {'model': 'clayfolk:block/%s' % m} for k, m in variants.items()}})
    for m in set(variants.values()):
        write('assets/clayfolk/models/block/%s.json' % m, {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'clayfolk:block/%s' % m}})
    first = next(iter(variants.values()))
    write('assets/clayfolk/items/%s.json' % name, {'model': {'type': 'minecraft:model', 'model': 'clayfolk:block/%s' % first}})


def bare(name):
    """A whole cube that leaves nothing when it breaks."""
    cube(name)
    os.remove(os.path.join(root, 'data/clayfolk/loot_table/blocks/%s.json' % name))


great()
for n in ('great_kiln_brick', 'great_kiln_floor', 'cracked_kiln_floor', 'great_kiln_door'):
    bare(n)
state('cone_seat', {'cone=0': 'cone_seat_empty', 'cone=1': 'cone_seat_wet', 'cone=2': 'cone_seat_shard', 'cone=3': 'cone_seat_ember', 'cone=4': 'cone_seat_white'})
state('great_kiln_embers', {'lit=true': 'great_kiln_embers', 'lit=false': 'great_kiln_embers_out'})
