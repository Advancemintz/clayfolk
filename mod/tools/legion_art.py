#!/usr/bin/env python3
"""Draws what the Legion's part of the mod adds as blocks, and writes their small data files.

    python3 mod/tools/legion_art.py mod/src/main/resources

That is two blocks. Mended shards, broken pot joined with gold, which the Mended build with: it is drawn
from the picture of shards that underclay_textures.py makes, so run that one first. And the mirror of the
Kaolin Court, porcelain glazed until it shows whoever stands before it.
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
