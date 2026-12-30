"""Writes the small files each new block and item needs."""
import json, os, sys

R = sys.argv[1]  # .../src/main/resources
A, D = f'{R}/assets/clayfolk', f'{R}/data/clayfolk'


def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent='\t')
        f.write('\n')


def item_model(name, model):
    put(f'{A}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': model}})


def cube(name):
    put(f'{A}/blockstates/{name}.json', {'variants': {'': {'model': f'clayfolk:block/{name}'}}})
    put(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'clayfolk:block/{name}'}})
    item_model(name, f'clayfolk:block/{name}')


def pillar(name):
    put(f'{A}/blockstates/{name}.json', {'variants': {
        'axis=x': {'model': f'clayfolk:block/{name}_horizontal', 'x': 90, 'y': 90},
        'axis=y': {'model': f'clayfolk:block/{name}'},
        'axis=z': {'model': f'clayfolk:block/{name}_horizontal', 'x': 90}}})
    tex = {'end': f'clayfolk:block/{name}_top', 'side': f'clayfolk:block/{name}'}
    put(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/cube_column', 'textures': tex})
    put(f'{A}/models/block/{name}_horizontal.json', {'parent': 'minecraft:block/cube_column_horizontal', 'textures': tex})
    item_model(name, f'clayfolk:block/{name}')


for n in ('umber', 'streaked_clay', 'seep', 'marl', 'leatherhard', 'bonedry', 'shards', 'grog', 'ironclay', 'kaolin'):
    cube(n)
pillar('coiled_clay')
pillar('taproot')

put(f'{A}/blockstates/clay_turf.json', {'variants': {'': {'model': 'clayfolk:block/clay_turf'}}})
put(f'{A}/models/block/clay_turf.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': {'top': 'clayfolk:block/clay_turf_top', 'side': 'clayfolk:block/clay_turf_side', 'bottom': 'clayfolk:block/marl'}})
item_model('clay_turf', 'clayfolk:block/clay_turf')

put(f'{A}/blockstates/clay_reed.json', {'variants': {'': {'model': 'clayfolk:block/clay_reed'}}})
put(f'{A}/models/block/clay_reed.json', {'parent': 'minecraft:block/cross', 'textures': {'cross': 'clayfolk:block/clay_reed'}})
put(f'{A}/models/item/clay_reed.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'clayfolk:block/clay_reed'}})
item_model('clay_reed', 'clayfolk:item/clay_reed')

# The crack: a block with a hole in its north side, 8 wide, 12 tall and 12 deep.
out, ins = '#rock', '#inside'


def face(tex, uv):
    return {'texture': tex, 'uv': uv}


elements = [
    # Left and right of the hole.
    {'from': [0, 0, 0], 'to': [4, 16, 12], 'faces': {'north': face(out, [12, 0, 16, 16]), 'west': face(out, [0, 0, 12, 16]), 'east': face(ins, [4, 0, 16, 16]), 'up': face(out, [0, 0, 4, 12]), 'down': face(out, [0, 4, 4, 16])}},
    {'from': [12, 0, 0], 'to': [16, 16, 12], 'faces': {'north': face(out, [0, 0, 4, 16]), 'east': face(out, [4, 0, 16, 16]), 'west': face(ins, [0, 0, 12, 16]), 'up': face(out, [12, 0, 16, 12]), 'down': face(out, [12, 4, 16, 16])}},
    # Over it.
    {'from': [4, 12, 0], 'to': [12, 16, 12], 'faces': {'north': face(out, [4, 0, 12, 4]), 'down': face(ins, [4, 4, 12, 16]), 'up': face(out, [4, 0, 12, 12])}},
    # Behind it.
    {'from': [0, 0, 12], 'to': [16, 16, 16], 'faces': {'north': face(ins, [0, 0, 16, 16]), 'south': face(out, [0, 0, 16, 16]), 'west': face(out, [12, 0, 16, 16]), 'east': face(out, [0, 0, 4, 16]), 'up': face(out, [0, 12, 16, 16]), 'down': face(out, [0, 0, 16, 4])}},
    # Its floor, thin, so that the hole is dark all round.
    {'from': [4, 0, 0], 'to': [12, 0.05, 12], 'faces': {'up': face(ins, [4, 0, 12, 12]), 'down': face(out, [4, 4, 12, 16])}},
]
put(f'{A}/models/block/crack.json', {'parent': 'minecraft:block/block', 'textures': {'rock': 'clayfolk:block/crack', 'inside': 'clayfolk:block/crack_inside', 'particle': 'clayfolk:block/crack'}, 'elements': elements})
put(f'{A}/blockstates/crack.json', {'variants': {
    'facing=north': {'model': 'clayfolk:block/crack'}, 'facing=east': {'model': 'clayfolk:block/crack', 'y': 90},
    'facing=south': {'model': 'clayfolk:block/crack', 'y': 180}, 'facing=west': {'model': 'clayfolk:block/crack', 'y': 270}}})
item_model('crack', 'clayfolk:block/crack')

light = {d: {'texture': '#all', 'uv': [0, 0, 16, 16]} for d in ('north', 'south', 'east', 'west', 'up', 'down')}
put(f'{A}/models/block/crack_light.json', {'parent': 'minecraft:block/block', 'textures': {'all': 'clayfolk:block/crack_light', 'particle': 'clayfolk:block/crack_light'},
                                            'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'shade': False, 'light_emission': 15, 'faces': light}]})
put(f'{A}/blockstates/crack_light.json', {'variants': {'': {'model': 'clayfolk:block/crack_light'}}})


# What they drop.
def drops(block, item=None, count=1, silk=False):
    entry = {'type': 'minecraft:item', 'name': f'clayfolk:{item or block}'}
    if count > 1:
        entry['modifier'] = [{'type': 'minecraft:set_count', 'count': count}, {'type': 'minecraft:explosion_decay'}]
    pool = {'entries': [entry], 'rolls': 1}
    if silk:
        pool['entries'] = [{'type': 'minecraft:alternatives', 'children': [{'type': 'minecraft:item', 'condition': 'minecraft:tool/can_silk_touch', 'name': f'clayfolk:{block}'}, entry]}]
    elif count == 1:
        pool['condition'] = {'type': 'minecraft:survives_explosion'}
    put(f'{D}/loot_table/blocks/{block}.json', {'type': 'minecraft:block', 'pools': [pool], 'random_sequence': f'clayfolk:blocks/{block}'})


for n in ('marl', 'leatherhard', 'bonedry', 'shards', 'coiled_clay', 'taproot', 'clay_reed'):
    drops(n)
# Turf comes off as the marl under it, unless it is lifted whole.
put(f'{D}/loot_table/blocks/clay_turf.json', {'type': 'minecraft:block', 'pools': [{'entries': [{'type': 'minecraft:alternatives', 'children': [
    {'type': 'minecraft:item', 'condition': 'minecraft:tool/can_silk_touch', 'name': 'clayfolk:clay_turf'}, {'type': 'minecraft:item', 'name': 'clayfolk:marl'}]}], 'rolls': 1}],
    'random_sequence': 'clayfolk:blocks/clay_turf'})


# Clay with umber in it gives mostly clay.
def clayish(block, umber):
    balls = [{'type': 'minecraft:item', 'name': 'minecraft:clay_ball', 'modifier': [{'type': 'minecraft:set_count', 'count': 4 - umber}, {'type': 'minecraft:explosion_decay'}]}]
    pools = [{'entries': [{'type': 'minecraft:alternatives', 'children': [{'type': 'minecraft:item', 'condition': 'minecraft:tool/can_silk_touch', 'name': f'clayfolk:{block}'}] + balls}], 'rolls': 1}]
    pools.append({'condition': {'type': 'minecraft:inverted', 'term': 'minecraft:tool/can_silk_touch'}, 'entries': [
        {'type': 'minecraft:item', 'name': 'clayfolk:umber_ball', 'modifier': [{'type': 'minecraft:set_count', 'count': umber}, {'type': 'minecraft:explosion_decay'}]}], 'rolls': 1})
    put(f'{D}/loot_table/blocks/{block}.json', {'type': 'minecraft:block', 'pools': pools, 'random_sequence': f'clayfolk:blocks/{block}'})


clayish('streaked_clay', 1)
clayish('seep', 1)

# What digs them. Tags are gathered here and written at the end, so that later parts can add to them.
MC = f'{R}/data/minecraft/tags'
TAGS = {}


def tag(path, *values):
    TAGS.setdefault(path, []).extend(v for v in values if v not in TAGS.get(path, []))


tag(f'{MC}/block/mineable/shovel', 'clayfolk:umber', 'clayfolk:streaked_clay', 'clayfolk:seep', 'clayfolk:marl', 'clayfolk:clay_turf', 'clayfolk:bonedry', 'clayfolk:shards')
tag(f'{MC}/block/mineable/pickaxe', 'clayfolk:baked_umber', 'clayfolk:umber_bricks', 'clayfolk:leatherhard')
tag(f'{MC}/block/mineable/axe', 'clayfolk:coiled_clay', 'clayfolk:taproot')
tag(f'{MC}/block/supports_vegetation', 'clayfolk:clay_turf')
# The game takes a block for solid only if this tag says so. Without it the height of the land reads as the bottom of the
# world wherever no slip stands, rain falls through, and nobody is smothered inside it.
tag(f'{MC}/block/blocks_motion_no_leaves', *(f'clayfolk:{n}' for n in (
    'umber', 'streaked_clay', 'seep', 'crack', 'marl', 'coiled_clay', 'clay_turf', 'leatherhard', 'bonedry', 'shards', 'grog', 'ironclay', 'kaolin', 'taproot')))
tag(f'{MC}/block/dragon_immune', 'clayfolk:crack', 'clayfolk:crack_light')
tag(f'{MC}/block/wither_immune', 'clayfolk:crack', 'clayfolk:crack_light')
# What each loop digs that the one before it does not.
tag(f'{D}/tags/block/needs_umber_loop', 'clayfolk:grog')
tag(f'{D}/tags/block/needs_grog_loop', 'clayfolk:ironclay')
tag(f'{D}/tags/block/needs_ironclay_loop', 'clayfolk:kaolin')


# Recipes, and being told of them.
def recipe(name, obj, has, category='building_blocks'):
    put(f'{D}/recipe/{name}.json', obj)
    put(f'{D}/advancement/recipes/{category}/{name}.json', {
        'parent': 'minecraft:recipes/root',
        'criteria': {'has_it': {'conditions': {'items': [{'items': has}]}, 'trigger': 'minecraft:inventory_changed'},
                     'has_the_recipe': {'conditions': {'recipes': f'clayfolk:{name}'}, 'trigger': 'minecraft:recipe_unlocked'}},
        'requirements': [['has_the_recipe', 'has_it']],
        'rewards': {'recipes': [f'clayfolk:{name}']}})


def shaped(pattern, key, result, count=1, category='building'):
    out = {'id': result}
    if count > 1:
        out['count'] = count
    return {'type': 'minecraft:crafting_shaped', 'category': category, 'key': key, 'pattern': pattern, 'result': out}


def square(of, result, count=1):
    return shaped(['##', '##'], {'#': of}, result, count)


def cut(of, result, count=1):
    out = {'id': result}
    if count > 1:
        out['count'] = count
    return {'type': 'minecraft:stonecutting', 'ingredient': of, 'result': out}


def smelt(of, result, kind='blocks'):
    return {'type': 'minecraft:smelting', 'category': kind, 'cookingtime': 200, 'experience': 0.35, 'ingredient': of, 'result': {'id': result}}


recipe('baked_umber', smelt('clayfolk:umber', 'clayfolk:baked_umber'), 'clayfolk:umber')
recipe('umber_brick', smelt('clayfolk:umber_ball', 'clayfolk:umber_brick', 'misc'), 'clayfolk:umber_ball', 'misc')
# The potion: an awkward potion and a ball of umber.
put(f'{D}/recipe/brewing/shrinking_potion.json', {'type': 'minecraft:brewing', 'input': {'item': 'minecraft:potion', 'potion_contents': {'potions': 'minecraft:awkward'}},
                                                   'output': {'id': 'clayfolk:shrinking_potion'}, 'reagent': {'item': 'clayfolk:umber_ball'}})


# ---- The four clays, and what each gives to build with ----
CLAYS = ('umber', 'grog', 'ironclay', 'kaolin')
VANILLA = sys.argv[2] if len(sys.argv) > 2 else None  # the game's own files, unpacked, to copy the long ones from


def like(kind, theirs, name, full):
    """A block state the game has for bricks, with our names in it."""
    text = open(f'{VANILLA}/assets/minecraft/blockstates/{theirs}.json').read()
    text = text.replace(f'minecraft:block/{theirs}', f'clayfolk:block/{name}').replace('minecraft:block/bricks', f'clayfolk:block/{full}')
    put(f'{A}/blockstates/{name}.json', json.loads(text))


def shapes(full):
    """Stairs, a slab and a wall of a full block. Their names lose the last letter of its name: bricks give brick stairs."""
    stem = full[:-1]
    tex = f'clayfolk:block/{full}'
    all3 = {'bottom': tex, 'side': tex, 'top': tex}
    for model, parent in (('stairs', 'stairs'), ('stairs_inner', 'inner_stairs'), ('stairs_outer', 'outer_stairs'), ('slab', 'slab'), ('slab_top', 'slab_top')):
        put(f'{A}/models/block/{stem}_{model}.json', {'parent': f'minecraft:block/{parent}', 'textures': all3})
    for model, parent in (('wall_post', 'template_wall_post'), ('wall_side', 'template_wall_side'), ('wall_side_tall', 'template_wall_side_tall'), ('wall_inventory', 'wall_inventory')):
        put(f'{A}/models/block/{stem}_{model}.json', {'parent': f'minecraft:block/{parent}', 'textures': {'wall': tex}})
    if VANILLA:
        for kind in ('stairs', 'slab', 'wall'):
            like(kind, f'brick_{kind}', f'{stem}_{kind}', full)
    item_model(f'{stem}_stairs', f'clayfolk:block/{stem}_stairs')
    item_model(f'{stem}_slab', f'clayfolk:block/{stem}_slab')
    item_model(f'{stem}_wall', f'clayfolk:block/{stem}_wall_inventory')
    drops(f'{stem}_stairs')
    drops(f'{stem}_wall')
    put(f'{D}/loot_table/blocks/{stem}_slab.json', {'type': 'minecraft:block', 'pools': [{'entries': [{'type': 'minecraft:item', 'name': f'clayfolk:{stem}_slab', 'modifier': [
        {'type': 'minecraft:set_count', 'count': 2, 'condition': {'type': 'minecraft:match_block', 'blocks': f'clayfolk:{stem}_slab', 'state': {'type': 'double'}}},
        {'type': 'minecraft:explosion_decay'}]}], 'rolls': 1}], 'random_sequence': f'clayfolk:blocks/{stem}_slab'})
    f = f'clayfolk:{full}'
    recipe(f'{stem}_stairs', shaped(['#  ', '## ', '###'], {'#': f}, f'clayfolk:{stem}_stairs', 4), f)
    recipe(f'{stem}_slab', shaped(['###'], {'#': f}, f'clayfolk:{stem}_slab', 6), f)
    recipe(f'{stem}_wall', shaped(['###', '###'], {'#': f}, f'clayfolk:{stem}_wall', 6, 'misc'), f)
    recipe(f'{stem}_stairs_from_cutting', cut(f, f'clayfolk:{stem}_stairs'), f)
    recipe(f'{stem}_slab_from_cutting', cut(f, f'clayfolk:{stem}_slab', 2), f)
    recipe(f'{stem}_wall_from_cutting', cut(f, f'clayfolk:{stem}_wall'), f)
    for kind in ('stairs', 'slab', 'wall'):
        tag(f'{MC}/block/{kind}s' if kind != 'stairs' else f'{MC}/block/stairs', f'clayfolk:{stem}_{kind}')
        tag(f'{MC}/item/{kind}s' if kind != 'stairs' else f'{MC}/item/stairs', f'clayfolk:{stem}_{kind}')
        tag(f'{MC}/block/mineable/pickaxe', f'clayfolk:{stem}_{kind}')


def flat(name):
    put(f'{A}/models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'clayfolk:item/{name}'}})
    item_model(name, f'clayfolk:item/{name}')


for c in CLAYS:
    for n in (f'baked_{c}', f'{c}_bricks', f'{c}_tiles'):
        cube(n)
        drops(n)
        tag(f'{MC}/block/mineable/pickaxe', f'clayfolk:{n}')
        # The game takes a block for solid only if this tag says so: without it rain falls through a roof of it.
        tag(f'{MC}/block/blocks_motion_no_leaves', f'clayfolk:{n}')
    shapes(f'{c}_bricks')
    shapes(f'{c}_tiles')
    for n in (f'{c}_ball', f'{c}_brick', f'raw_{c}_tile', f'{c}_tile'):
        flat(n)
    # Dug up, a block of soft clay comes apart into four balls, as clay does.
    drops(c, f'{c}_ball', 4, True)
    ball = f'clayfolk:{c}_ball'
    recipe(c, square(ball, f'clayfolk:{c}'), ball)
    recipe(f'{c}_bricks', square(f'clayfolk:{c}_brick', f'clayfolk:{c}_bricks'), f'clayfolk:{c}_brick')
    recipe(f'{c}_tiles', square(f'clayfolk:{c}_tile', f'clayfolk:{c}_tiles'), f'clayfolk:{c}_tile')
    # A ball rolled flat.
    recipe(f'raw_{c}_tile', shaped(['##'], {'#': ball}, f'clayfolk:raw_{c}_tile', 2, 'misc'), ball, 'misc')
# Loops: the potter's digging tool of each clay. A loop digs every clay fast, and drops the clay one further in than its own.
tag(f'{D}/tags/block/needs_kaolin_loop')
tag(f'{D}/tags/block/mineable/loop', 'minecraft:clay', 'minecraft:mud', 'clayfolk:umber', 'clayfolk:grog', 'clayfolk:ironclay', 'clayfolk:kaolin', 'clayfolk:streaked_clay', 'clayfolk:seep',
    'clayfolk:marl', 'clayfolk:clay_turf', 'clayfolk:bonedry', 'clayfolk:shards', 'clayfolk:leatherhard', 'clayfolk:coiled_clay')
for i, c in enumerate(CLAYS):
    # Too weak for whatever needs a better loop than this one.
    tag(f'{D}/tags/block/incorrect_for_{c}_loop', *[f'#clayfolk:needs_{better}_loop' for better in CLAYS[i + 1:]])
    tag(f'{D}/tags/item/repairs_{c}_loop', f'clayfolk:{c}_brick')
    put(f'{A}/models/item/{c}_loop.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': f'clayfolk:item/{c}_loop'}})
    item_model(f'{c}_loop', f'clayfolk:item/{c}_loop')
    recipe(f'{c}_loop', shaped([' # ', '# #', ' / '], {'#': f'clayfolk:{c}_brick', '/': 'minecraft:stick'}, f'clayfolk:{c}_loop', 1, 'equipment'), f'clayfolk:{c}_brick', 'tools')
    for kind in ('mining', 'mining_loot', 'durability', 'vanishing'):
        tag(f'{MC}/item/enchantable/{kind}', f'clayfolk:{c}_loop')
# ---- The kiln ----
BAKED = []


def bake(of, result, kind='misc'):
    """One firing of three minutes makes this of that, however many lie in the kiln."""
    BAKED.append(of)
    name = result.split(':')[1]
    put(f'{D}/recipe/baking/{name}.json', {'type': 'clayfolk:baking', 'category': kind, 'cookingtime': 3600, 'experience': 0.35, 'ingredient': of, 'result': {'id': result}})


# A kiln does what a furnace does for clay, and it alone bakes tiles and the clays further in than umber.
bake('minecraft:clay', 'minecraft:terracotta', 'blocks')
bake('minecraft:clay_ball', 'minecraft:brick')
for c in CLAYS:
    bake(f'clayfolk:{c}', f'clayfolk:baked_{c}', 'blocks')
    bake(f'clayfolk:{c}_ball', f'clayfolk:{c}_brick')
    bake(f'clayfolk:raw_{c}_tile', f'clayfolk:{c}_tile')

# The kiln itself: a bottle of brick, wide below, with a fire mouth in front and a hole on top.
K = {'side': 'clayfolk:block/kiln_side', 'top': 'clayfolk:block/kiln_top', 'bottom': 'clayfolk:block/umber_bricks', 'particle': 'clayfolk:block/kiln_side'}


def kiln_model(name, front, glow):
    side = lambda uv: {'texture': '#side', 'uv': uv}
    els = [
        {'from': [0, 0, 0], 'to': [16, 10, 16], 'faces': {'north': {'texture': '#front', 'uv': [0, 6, 16, 16]}, 'south': side([0, 6, 16, 16]), 'east': side([0, 6, 16, 16]), 'west': side([0, 6, 16, 16]),
                                                     'up': {'texture': '#top', 'uv': [0, 0, 16, 16]}, 'down': {'texture': '#bottom', 'uv': [0, 0, 16, 16], 'cullface': 'down'}}},
        {'from': [2, 10, 2], 'to': [14, 14, 14], 'faces': {d: side([2, 2, 14, 6]) for d in ('north', 'south', 'east', 'west')} | {'up': {'texture': '#top', 'uv': [2, 2, 14, 14]}}},
        {'from': [5, 14, 5], 'to': [11, 16, 11], 'faces': {d: side([5, 0, 11, 2]) for d in ('north', 'south', 'east', 'west')} | {'up': {'texture': '#top', 'uv': [5, 5, 11, 11]}}},
    ]
    if glow:
        # The fire in the mouth shines by itself.
        els.append({'from': [5, 0, -0.02], 'to': [11, 6, 0], 'shade': False, 'light_emission': 15, 'faces': {'north': {'texture': '#front', 'uv': [5, 10, 11, 16]}}})
    put(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/block', 'textures': dict(K, front=front), 'elements': els})


kiln_model('kiln', 'clayfolk:block/kiln_front', False)
kiln_model('kiln_on', 'clayfolk:block/kiln_front_on', True)
put(f'{A}/blockstates/kiln.json', {'variants': {f'facing={d},lit={lit}': dict({'model': 'clayfolk:block/kiln' + ('_on' if lit == 'true' else '')}, **({'y': y} if y else {}))
                                                for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)) for lit in ('false', 'true')}})
item_model('kiln', 'clayfolk:block/kiln')
drops('kiln')
tag(f'{MC}/block/mineable/pickaxe', 'clayfolk:kiln')
tag(f'{MC}/block/blocks_motion_no_leaves', 'clayfolk:kiln')
tag(f'{D}/tags/item/kiln_bakes', *BAKED)
recipe('kiln', shaped(['###', '#F#', '###'], {'#': 'clayfolk:umber_brick', 'F': 'minecraft:furnace'}, 'clayfolk:kiln', 1, 'misc'), 'clayfolk:umber_brick', 'decorations')

# ---- Armour of baked tiles ----
PIECES = {'helmet': ('head', ['###', '# #']), 'chestplate': ('chest', ['# #', '###', '###']), 'leggings': ('leg', ['###', '# #', '# #']), 'boots': ('foot', ['# #', '# #'])}
LOOKS = ['', '_cracked', '_crazed']
ARMOURS = ('umber', 'grog', 'ironclay', 'kaolin')
# First clay is not baked into tiles. A piece of it is a piece of ironclay with four balls of first clay worked over it.
FIRST_COSTS = 4
for c in ARMOURS + ('first_clay',):
    for look in LOOKS:
        # What is worn on the body, for each look. Leggings have a sheet of their own, as in the game.
        # The second layer is the glaze. It is drawn only on a piece that has a colour, in that colour.
        worn = [{'texture': f'clayfolk:{c}{look}'}, {'texture': f'clayfolk:{c}{look}_glaze', 'dyeable': {}}]
        put(f'{A}/equipment/{c}{look}.json', {'layers': {'humanoid': worn, 'humanoid_leggings': worn}})
    for piece, (where, pattern) in PIECES.items():
        name = f'{c}_{piece}'
        for look in LOOKS:
            put(f'{A}/models/item/{name}{look}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'clayfolk:item/{name}{look}'}})
            put(f'{A}/models/item/{name}{look}_glazed.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'clayfolk:item/{name}{look}', 'layer1': f'clayfolk:item/{name}{look}_glaze'}})
        model = lambda look: {'type': 'minecraft:model', 'model': f'clayfolk:item/{name}{look}'}
        # The clay keeps its own colour, and the layer over it takes the colour of the glaze.
        glazed = lambda look: {'type': 'minecraft:model', 'model': f'clayfolk:item/{name}{look}_glazed', 'tints': [{'type': 'minecraft:constant', 'value': -1}, {'type': 'minecraft:dye', 'default': -1}]}
        # Cracked from a third worn, crazed from two thirds. ClayArmourItem.look says the same for what is worn.
        by_wear = lambda of: {'type': 'minecraft:range_dispatch', 'property': 'minecraft:damage', 'entries': [{'threshold': 0.333, 'model': of('_cracked')}, {'threshold': 0.666, 'model': of('_crazed')}], 'fallback': of('')}
        # A piece that was dipped or glazed has a colour, as a dyed thing has.
        put(f'{A}/items/{name}.json', {'model': {'type': 'minecraft:condition', 'property': 'minecraft:has_component', 'component': 'minecraft:dyed_color', 'on_true': by_wear(glazed), 'on_false': by_wear(model)}})
        if c == 'first_clay':
            # The piece keeps what the ironclay had on it: its wear, its glaze, what is enchanted on it and its name.
            recipe(name, {'type': 'minecraft:crafting_transmute', 'category': 'equipment', 'input': f'clayfolk:ironclay_{piece}', 'material': 'clayfolk:first_clay_ball', 'material_count': FIRST_COSTS,
                          'result': {'id': f'clayfolk:{name}'}}, 'clayfolk:first_clay_ball', 'combat')
        else:
            recipe(name, shaped(pattern, {'#': f'clayfolk:{c}_tile'}, f'clayfolk:{name}', 1, 'equipment'), f'clayfolk:{c}_tile', 'combat')
        tag(f'{MC}/item/{where}_armor', f'clayfolk:{name}')
    tag(f'{D}/tags/item/repairs_{c}_armor', f'clayfolk:{c}_ball')
# What armour of first clay mends itself on: clay and mud, raw clay of every tier, and slip, which is water.
tag(f'{D}/tags/block/mends_first_clay', 'minecraft:clay', 'minecraft:mud', 'minecraft:muddy_mangrove_roots', 'minecraft:water', 'clayfolk:umber', 'clayfolk:grog', 'clayfolk:ironclay', 'clayfolk:kaolin',
    'clayfolk:first_clay', 'clayfolk:streaked_clay', 'clayfolk:coiled_clay', 'clayfolk:clay_turf', 'clayfolk:seep')
put(f'{D}/recipe/mend_clay_armour.json', {'type': 'clayfolk:mending'})
put(f'{D}/recipe/dip_clay_armour.json', {'type': 'clayfolk:dipping'})

# ---- The soft animals ----
BEASTS = {'slipworm': ('Slipworm', 0, 2), 'potbelly': ('Potbelly', 1, 3), 'urnback': ('Urnback', 2, 5), 'clay_pigeon': ('Clay Pigeon', 0, 1), 'marsh_hound': ('Marsh Hound', 0, 2), 'wild_lump': ('Wild Lump', 1, 3)}
# A saddle goes only on those this tag names.
tag(f'{MC}/entity_type/can_equip_saddle', 'clayfolk:urnback')
for name, (said, least, most) in BEASTS.items():
    # They are clay, and clay is what is left of them.
    put(f'{D}/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:clay_ball', 'modifier': [
        {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': least, 'max': most}},
        {'type': 'minecraft:enchanted_count_increase', 'enchantment': 'minecraft:looting', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}}]}]}],
        'random_sequence': f'clayfolk:entities/{name}'})
    flat(f'{name}_spawn_egg')

# ---- The baked animals and the sherdling ----
# Baked things only ever become shards.
BAKED = {'crackhound': ('Crackhound', 0, 1), 'steamer': ('Steamer', 0, 2), 'kiln_ox': ('Kiln Ox', 2, 4), 'gargoyle': ('Gargoyle', 0, 2)}
for name, (said, least, most) in BAKED.items():
    put(f'{D}/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:shards', 'modifier': [
        {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': least, 'max': most}},
        {'type': 'minecraft:enchanted_count_increase', 'enchantment': 'minecraft:looting', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}}]}]}],
        'random_sequence': f'clayfolk:entities/{name}'})
    flat(f'{name}_spawn_egg')
# A sherdling that water has taken in leaves shards, or grog.
put(f'{D}/loot_table/entities/sherdling.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [
    {'type': 'minecraft:item', 'name': 'clayfolk:shards'},
    {'type': 'minecraft:item', 'name': 'clayfolk:grog_ball', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}}]}]}],
    'random_sequence': 'clayfolk:entities/sherdling'})
flat('sherdling_spawn_egg')

# ---- The Empress of Kaolin ----
# She leaves the white cone, always, and what she was made of. If she yields she leaves nothing: she is still there.
put(f'{D}/loot_table/entities/empress.json', {'type': 'minecraft:entity', 'pools': [
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:white_cone'}]},
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:kaolin_ball', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 8, 'max': 16}}]}]}],
    'random_sequence': 'clayfolk:entities/empress'})
flat('empress_spawn_egg')

# ---- The animals of the caves ----
# The beetle leaves its shell and the moth its ash: two glazes need them. The crab leaves grog, and the jar what a jar is.
GROTTO = {'glaze_beetle': ('Glaze Beetle', 'clayfolk:beetle_shell', 1, 1), 'kiln_moth': ('Kiln Moth', 'clayfolk:kiln_moth_ash', 1, 2), 'sherd_crab': ('Sherd Crab', 'clayfolk:grog_ball', 0, 2),
          'lurking_jar': ('Lurking Jar', 'clayfolk:shards', 1, 3)}
for name, (said, leaves, least, most) in GROTTO.items():
    put(f'{D}/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': leaves, 'modifier': [
        {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': least, 'max': most}},
        {'type': 'minecraft:enchanted_count_increase', 'enchantment': 'minecraft:looting', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}}]}]}],
        'random_sequence': f'clayfolk:entities/{name}'})
    flat(f'{name}_spawn_egg')

# ---- Old Crazing ----
# It leaves the shard cone, always, and a heap of what it was made of.
put(f'{D}/loot_table/entities/old_crazing.json', {'type': 'minecraft:entity', 'pools': [
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:shard_cone'}]},
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:shards', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 8, 'max': 16}}]}]},
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:grog_ball', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 6, 'max': 12}}]}]}],
    'random_sequence': 'clayfolk:entities/old_crazing'})
flat('old_crazing_spawn_egg')

# ---- The Bottle Kiln ----
# It leaves the ember cone, always, and the bricks it was built of.
put(f'{D}/loot_table/entities/bottle_kiln.json', {'type': 'minecraft:entity', 'pools': [
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:ember_cone'}]},
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:brick', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 12, 'max': 24}}]}]}],
    'random_sequence': 'clayfolk:entities/bottle_kiln'})
flat('bottle_kiln_spawn_egg')

# What is hot enough to bake a soft block that lies against it.
tag(f'{D}/tags/block/bakes_clay', '#minecraft:fire', 'minecraft:magma_block')
tag(f'{D}/tags/block/bakes_clay_when_lit', '#minecraft:campfires', 'clayfolk:kiln')

# The land.
put(f'{D}/dimension/underclay.json', {'type': 'clayfolk:underclay', 'generator': {'type': 'clayfolk:underclay', 'biome_source': {'type': 'clayfolk:underclay'}}})
put(f'{D}/dimension_type/underclay.json', {
    'ambient_light': 0.0,
    'attributes': {
        'minecraft:audio/ambient_sounds': {'mood': {'block_search_extent': 8, 'offset': 2.0, 'sound': 'minecraft:ambient.cave', 'tick_delay': 6000}},
        'minecraft:gameplay/bed_rule': {'can_set_spawn': 'always', 'can_sleep': 'when_dark', 'error_message': {'translate': 'block.minecraft.bed.no_sleep'}},
        'minecraft:gameplay/respawn_anchor_works': False,
        'minecraft:gameplay/nether_portal_spawns_piglin': False,
        'minecraft:gameplay/can_start_raid': False,
        'minecraft:gameplay/can_pillager_patrol_spawn': False,
        'minecraft:visual/ambient_light_color': '#0a0b0d',
        'minecraft:visual/cloud_color': '#ccdde1ea',
        'minecraft:visual/cloud_height': 236.33,
        'minecraft:visual/fog_color': '#c6ccd8',
        'minecraft:visual/has_sky_occluder': True,
        'minecraft:visual/sky_color': '#a4adc0'},
    'coordinate_scale': 1.0, 'default_clock': 'minecraft:overworld', 'has_ceiling': False, 'has_ender_dragon_fight': False, 'has_skylight': True,
    'height': 320, 'infiniburn': '#minecraft:infiniburn_overworld', 'logical_height': 320, 'min_y': 0, 'monster_spawn_block_light_limit': 0,
    'monster_spawn_light_level': {'type': 'minecraft:uniform', 'max_inclusive': 7, 'min_inclusive': 0}, 'timelines': '#minecraft:in_overworld'})


def biome(name, temperature, downfall, rain, water, sky=None, fog=None, water_fog='#788090'):
    attributes = {'minecraft:visual/water_fog_color': water_fog, 'minecraft:visual/water_fog_end_distance': {'argument': 0.3, 'modifier': 'multiply'}}
    if sky:
        attributes['minecraft:visual/sky_color'] = sky
    if fog:
        attributes['minecraft:visual/fog_color'] = fog
    put(f'{D}/worldgen/biome/{name}.json', {'attributes': attributes, 'carvers': [], 'downfall': downfall, 'effects': {'water_color': water}, 'features': [], 'has_precipitation': rain, 'temperature': temperature})


# Slip is clay in water, and has the colour of the clay above. The wet lands have a haze of the same; where the land
# dries the haze pales and warms, and over the baked lands it is the colour of fired clay.
SLIP = '#a0a6b3'
biome('slipmarsh', 0.8, 0.9, True, SLIP, fog='#bcc3d0')
biome('coil_downs', 0.7, 0.7, True, SLIP)
biome('leatherhard_steppe', 1.2, 0.2, False, SLIP, sky='#b4b4bc', fog='#d0cecc')
biome('bonedry_flats', 2.0, 0.0, False, SLIP, sky='#c8c2b8', fog='#e4ddd0')
biome('shardwastes', 2.0, 0.0, False, '#a8866a', sky='#c09468', fog='#d9b48a', water_fog='#8a7d66')
biome('kilnlands', 2.0, 0.0, False, '#a8755a', sky='#c2814e', fog='#d99a62', water_fog='#8a7d66')
biome('kaolin_heights', 0.0, 0.4, True, '#cfd6dc', sky='#c4c8cc', fog='#e2e4e4', water_fog='#aab4bc')
biome('great_kiln', 2.0, 0.0, False, '#a8755a', sky='#a8552e', fog='#c26a38', water_fog='#8a7d66')
biome('glaze_grottos', 0.8, 0.4, False, SLIP)

for c in ('wet', 'shard', 'ember', 'white'):
    flat(f'{c}_cone')

# ---- Glazes ----
# The same six, in the same order, as under/Glaze.java.
GLAZES = {'celadon': ('Celadon', 'Water heals'), 'tenmoku': ('Tenmoku', 'Fire does nothing, and it burns'), 'cobalt': ('Cobalt', 'A shout that stuns'),
          'ash': ('Ash', 'Beasts take no notice'), 'crackle': ('Crackle', 'Blasts do less, and some goes back'), 'lustre': ('Lustre', 'More loot')}
for g in GLAZES:
    flat(f'{g}_glaze_jar')

# Raw glaze in a pool: a block that is not quite full, of three colours, and shines a little by itself.
for colour in ('green', 'brown', 'blue'):
    tex = f'clayfolk:block/raw_glaze_{colour}'
    faces = {d: {'texture': '#all', 'uv': [0, 2, 16, 16]} for d in ('north', 'south', 'east', 'west')}
    faces['up'] = {'texture': '#all', 'uv': [0, 0, 16, 16]}
    faces['down'] = {'texture': '#all', 'uv': [0, 0, 16, 16], 'cullface': 'down'}
    put(f'{A}/models/block/raw_glaze_{colour}.json', {'parent': 'minecraft:block/block', 'textures': {'all': tex, 'particle': tex},
                                                      'elements': [{'from': [0, 0, 0], 'to': [16, 14, 16], 'light_emission': 9, 'faces': faces}]})
# Each block lies turned one of four ways, so that a pool is not one picture over and over.
put(f'{A}/blockstates/raw_glaze.json', {'variants': {f'colour={c}': [{'model': f'clayfolk:block/raw_glaze_{c}', 'y': turn} if turn else {'model': f'clayfolk:block/raw_glaze_{c}'} for turn in (0, 90, 180, 270)]
                                                     for c in ('green', 'brown', 'blue')}})
for n in ('raw_glaze_bottle', 'kiln_moth_ash', 'beetle_shell'):
    flat(n)


def mixed(of, result, count=1):
    return {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': of, 'result': {'id': result, 'count': count} if count > 1 else {'id': result}}


# A bottle of raw glaze and one more thing make a jar. One heart of the sea is enough for four bottles.
RAW = 'clayfolk:raw_glaze_bottle'
for g, with_ in (('celadon', [RAW, RAW, RAW, RAW, 'minecraft:heart_of_the_sea']), ('tenmoku', [RAW, 'minecraft:blaze_rod']), ('cobalt', [RAW, 'minecraft:echo_shard']), ('ash', [RAW, 'clayfolk:kiln_moth_ash']),
                 ('crackle', [RAW, 'clayfolk:shards', 'minecraft:gunpowder']), ('lustre', [RAW, 'clayfolk:beetle_shell', 'minecraft:gold_ingot'])):
    recipe(f'{g}_glaze_jar', mixed(with_, f'clayfolk:{g}_glaze_jar', with_.count(RAW)), RAW, 'misc')

# ---- The King's hall ----
# A vent in the floor. Lit, its top shines by itself.
V = {'side': 'clayfolk:block/floor_vent_side', 'bottom': 'clayfolk:block/floor_vent_side', 'particle': 'clayfolk:block/floor_vent_side'}
put(f'{A}/models/block/floor_vent.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': dict(V, top='clayfolk:block/floor_vent_top')})
sides = {d: {'texture': '#side', 'uv': [0, 0, 16, 16], 'cullface': d} for d in ('north', 'south', 'east', 'west')}
sides['down'] = {'texture': '#bottom', 'uv': [0, 0, 16, 16], 'cullface': 'down'}
put(f'{A}/models/block/floor_vent_on.json', {'parent': 'minecraft:block/block', 'textures': dict(V, top='clayfolk:block/floor_vent_top_on'), 'elements': [
    {'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': sides},
    {'from': [0, 16, 0], 'to': [16, 16, 16], 'shade': False, 'light_emission': 15, 'faces': {'up': {'texture': '#top', 'uv': [0, 0, 16, 16], 'cullface': 'up'}}}]})
put(f'{A}/blockstates/floor_vent.json', {'variants': {'lit=false': {'model': 'clayfolk:block/floor_vent'}, 'lit=true': {'model': 'clayfolk:block/floor_vent_on'}}})
item_model('floor_vent', 'clayfolk:block/floor_vent')
tag(f'{D}/tags/block/bakes_clay_when_lit', 'clayfolk:floor_vent')
for t in ('blocks_motion_no_leaves', 'dragon_immune', 'wither_immune'):
    tag(f'{MC}/block/{t}', 'clayfolk:floor_vent')

# The Kiln King leaves his crown, always. It is worn as a helmet.
put(f'{D}/loot_table/entities/kiln_king.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'clayfolk:kiln_crown'}]}], 'random_sequence': 'clayfolk:entities/kiln_king'})
flat('kiln_king_spawn_egg')
flat('kiln_crown')
put(f'{A}/equipment/kiln_crown.json', {'layers': {'humanoid': [{'texture': 'clayfolk:kiln_crown'}]}})
tag(f'{MC}/item/head_armor', 'clayfolk:kiln_crown')

# ---- First clay ----
# A soft block and a ball, and nothing baked. Its picture moves, and it shines by itself, so that its lights show in the dark.
FC = 'clayfolk:block/first_clay'
put(f'{A}/blockstates/first_clay.json', {'variants': {'': {'model': FC}}})
put(f'{A}/models/block/first_clay.json', {'parent': 'minecraft:block/block', 'textures': {'all': FC, 'particle': FC}, 'elements': [
    {'from': [0, 0, 0], 'to': [16, 16, 16], 'light_emission': 15, 'faces': {d: {'texture': '#all', 'uv': [0, 0, 16, 16], 'cullface': d} for d in ('north', 'south', 'east', 'west', 'up', 'down')}}]})
item_model('first_clay', FC)
flat('first_clay_ball')
# Only a loop of kaolin gets its four balls out. Nothing else leaves anything of it.
drops('first_clay', 'first_clay_ball', 4, True)
recipe('first_clay', square('clayfolk:first_clay_ball', 'clayfolk:first_clay'), 'clayfolk:first_clay_ball')
tag(f'{D}/tags/block/needs_kaolin_loop', 'clayfolk:first_clay')
tag(f'{D}/tags/block/mineable/loop', 'clayfolk:first_clay')
tag(f'{MC}/block/blocks_motion_no_leaves', 'clayfolk:first_clay')

# Words.
# The Wire and the Sponge.
put(f'{A}/models/item/wire.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': 'clayfolk:item/wire'}})
item_model('wire', 'clayfolk:item/wire')
recipe('wire', shaped(['/#/'], {'#': 'minecraft:iron_ingot', '/': 'minecraft:stick'}, 'clayfolk:wire', 1, 'equipment'), 'minecraft:iron_ingot', 'combat')
tag(f'{MC}/item/swords', 'clayfolk:wire')
for name in ('potters_sponge', 'potters_sponge_wet'):
    put(f'{A}/models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'clayfolk:item/{name}'}})
put(f'{A}/items/potters_sponge.json', {'model': {'type': 'minecraft:condition', 'property': 'minecraft:has_component', 'component': 'clayfolk:soaked',
                                                 'on_true': {'type': 'minecraft:model', 'model': 'clayfolk:item/potters_sponge_wet'}, 'on_false': {'type': 'minecraft:model', 'model': 'clayfolk:item/potters_sponge'}}})
recipe('potters_sponge', shaped(['##', '##'], {'#': '#minecraft:wool'}, 'clayfolk:potters_sponge', 1, 'equipment'), '#minecraft:wool', 'tools')

words = {
    'item.clayfolk.wet_cone': 'Wet Cone', 'item.clayfolk.shard_cone': 'Shard Cone', 'item.clayfolk.ember_cone': 'Ember Cone', 'item.clayfolk.white_cone': 'White Cone',
    'tooltip.clayfolk.cone': 'One of four that seal the Great Kiln',

    'block.clayfolk.umber': 'Umber', 'block.clayfolk.baked_umber': 'Baked Umber', 'block.clayfolk.umber_bricks': 'Umber Bricks', 'block.clayfolk.streaked_clay': 'Streaked Clay',
    'block.clayfolk.seep': 'Seep', 'block.clayfolk.crack': 'Crack', 'block.clayfolk.crack_light': 'Light from Above', 'block.clayfolk.marl': 'Marl', 'block.clayfolk.coiled_clay': 'Coiled Clay',
    'block.clayfolk.clay_reed': 'Clay Reed', 'block.clayfolk.clay_turf': 'Clay Turf', 'block.clayfolk.leatherhard': 'Leatherhard Clay', 'block.clayfolk.bonedry': 'Bone Dry Clay',
    'block.clayfolk.shards': 'Shards', 'block.clayfolk.grog': 'Grog', 'block.clayfolk.ironclay': 'Ironclay', 'block.clayfolk.kaolin': 'Kaolin', 'block.clayfolk.taproot': 'Taproot',
    'block.clayfolk.kiln': 'Kiln', 'container.clayfolk.kiln': 'Kiln',
    'item.clayfolk.umber_ball': 'Umber Ball', 'item.clayfolk.umber_brick': 'Umber Brick',
    'message.clayfolk.door.shut': 'The crack is shut.', 'message.clayfolk.door.down': 'The Underclay',
    'gamerule.clayfolk.underclay': 'Cracks lead to the Underclay',
    'gamerule.clayfolk.underclay.description': 'Without this nobody gets down through a crack. Whoever is below can still come up, and nothing that is there goes away.',
    'gamerule.clayfolk.new_seeps': 'Seeps',
    'gamerule.clayfolk.new_seeps.description': 'How many of the places are open where clay and clay people come up from below. With none, wandering clay people turn up anywhere, as they used to. A seep that somebody has found stays.',
    'gamerule.clayfolk.new_seeps.none': 'None', 'gamerule.clayfolk.new_seeps.few': 'Few', 'gamerule.clayfolk.new_seeps.usual': 'Usual',
    'biome.clayfolk.slipmarsh': 'Slipmarsh', 'biome.clayfolk.coil_downs': 'Coil Downs', 'biome.clayfolk.leatherhard_steppe': 'Leatherhard Steppe', 'biome.clayfolk.bonedry_flats': 'Bonedry Flats',
    'biome.clayfolk.shardwastes': 'Shardwastes', 'biome.clayfolk.kilnlands': 'Kilnlands', 'biome.clayfolk.kaolin_heights': 'Kaolin Heights', 'biome.clayfolk.great_kiln': 'The Great Kiln',
    'biome.clayfolk.glaze_grottos': 'Glaze Grottos',
}
SAID = {'umber': 'Umber', 'grog': 'Grog', 'ironclay': 'Ironclay', 'kaolin': 'Kaolin'}
# Baked kaolin is porcelain.
HARD = dict(SAID, kaolin='Porcelain')
for c in CLAYS:
    words[f'block.clayfolk.baked_{c}'] = 'Porcelain' if c == 'kaolin' else f'Baked {SAID[c]}'
    for kind, said in (('bricks', 'Bricks'), ('brick_stairs', 'Brick Stairs'), ('brick_slab', 'Brick Slab'), ('brick_wall', 'Brick Wall'),
                       ('tiles', 'Tiles'), ('tile_stairs', 'Tile Stairs'), ('tile_slab', 'Tile Slab'), ('tile_wall', 'Tile Wall')):
        words[f'block.clayfolk.{c}_{kind}'] = f'{HARD[c]} {said}'
    words[f'item.clayfolk.{c}_ball'] = f'{SAID[c]} Ball'
    words[f'item.clayfolk.{c}_brick'] = f'{HARD[c]} Brick'
    words[f'item.clayfolk.raw_{c}_tile'] = f'Raw {SAID[c]} Tile'
    words[f'item.clayfolk.{c}_tile'] = f'{HARD[c]} Tile'
    words[f'item.clayfolk.{c}_loop'] = f'{HARD[c]} Loop'
for c in ARMOURS:
    for piece in PIECES:
        words[f'item.clayfolk.{c}_{piece}'] = f'{HARD[c]} {piece.capitalize()}'
for piece in PIECES:
    words[f'item.clayfolk.first_clay_{piece}'] = f'First Clay {piece.capitalize()}'
words['item.clayfolk.first_clay_armour.mends_itself'] = 'Mends itself while you stand on clay or mud'
for name, (said, _, _) in BEASTS.items():
    words[f'entity.clayfolk.{name}'] = said
    words[f'item.clayfolk.{name}_spawn_egg'] = f'{said} Spawn Egg'
for name, (said, _, _) in dict(BAKED, sherdling=('Sherdling', 0, 0)).items():
    words[f'entity.clayfolk.{name}'] = said
    words[f'item.clayfolk.{name}_spawn_egg'] = f'{said} Spawn Egg'
words['entity.clayfolk.steam'] = 'Steam'
for name, (said, _, _, _) in GROTTO.items():
    words[f'entity.clayfolk.{name}'] = said
    words[f'item.clayfolk.{name}_spawn_egg'] = f'{said} Spawn Egg'
words['entity.clayfolk.old_crazing'] = 'Old Crazing'
words['entity.clayfolk.old_crazing_part'] = 'Old Crazing'
words['item.clayfolk.old_crazing_spawn_egg'] = 'Old Crazing Spawn Egg'
words['entity.clayfolk.bottle_kiln'] = 'The Bottle Kiln'
words['item.clayfolk.bottle_kiln_spawn_egg'] = 'Bottle Kiln Spawn Egg'
words['entity.clayfolk.empress'] = 'The Empress of Kaolin'
words['entity.clayfolk.empress_likeness'] = 'The Empress of Kaolin'
words['item.clayfolk.empress_spawn_egg'] = 'Empress of Kaolin Spawn Egg'
words['item.clayfolk.wire'] = 'Wire'
words['item.clayfolk.wire.clay'] = 'Twice the harm to anything of clay'
words['item.clayfolk.potters_sponge'] = "Potter's Sponge"
words['item.clayfolk.potters_sponge.dry'] = 'Dry'
words['item.clayfolk.potters_sponge.wet'] = 'Wet: %s squeezes'
words['item.clayfolk.potters_sponge.does'] = 'Takes up water. Squeezed out, it wets what is before you'
words['entity.clayfolk.empress.bout_1'] = '%s: first bout'
words['entity.clayfolk.empress.bout_2'] = '%s: second bout'
words['entity.clayfolk.empress.bout_3'] = '%s: last bout'
words['item.clayfolk.grog_armour.eases'] = '-12.5% Harm from Blasts and Falls'
words['item.clayfolk.clay_armour.mends'] = 'Mends with %s in a crafting grid'
words['item.clayfolk.kaolin_armour.shards'] = 'Shards fly at whoever strikes you'
for g, (said, does) in GLAZES.items():
    words[f'item.clayfolk.{g}_glaze_jar'] = f'Jar of {said} Glaze'
    words[f'item.clayfolk.glaze_jar.{g}'] = does
words['block.clayfolk.raw_glaze'] = 'Raw Glaze'
words['item.clayfolk.raw_glaze_bottle'] = 'Bottle of Raw Glaze'
words['item.clayfolk.kiln_moth_ash'] = 'Kiln Moth Ash'
words['item.clayfolk.beetle_shell'] = 'Beetle Shell'
words['item.clayfolk.glaze_jar.use'] = 'Dip something baked in it, then fire it in a kiln'
# What a glaze does on armour, a piece at a time. under/Glazed.java has the numbers.
WORN = {'celadon': 'Heals in water and rain', 'tenmoku': 'Fire harms less, and whoever strikes you burns', 'cobalt': 'Harmed, it shouts, and those about you stand stunned',
        'ash': 'The beasts below see you less', 'crackle': 'Blasts harm less, and some goes back', 'lustre': 'What you kill may leave its loot twice'}
for g, (said, does) in GLAZES.items():
    words[f'item.clayfolk.glaze.{g}'] = f'{said} Glaze'
    words[f'item.clayfolk.glazed.{g}'] = WORN[g]
words['item.clayfolk.glazed.dipped'] = 'Dipped in %s. Fire it in a kiln'
words['item.clayfolk.glazed.pieces'] = 'More with each piece of the same glaze'
words['block.clayfolk.first_clay'] = 'First Clay'
words['block.clayfolk.floor_vent'] = 'Floor Vent'
words['entity.clayfolk.kiln_king'] = 'The Kiln King'
words['entity.clayfolk.kiln_king.part_1'] = '%s: baked'
words['entity.clayfolk.kiln_king.part_2'] = '%s: crazed'
words['entity.clayfolk.kiln_king.part_3'] = '%s: overbaked'
words['entity.clayfolk.glaze_run'] = 'Molten Glaze'
words['item.clayfolk.kiln_king_spawn_egg'] = 'Kiln King Spawn Egg'
words['item.clayfolk.kiln_crown'] = "The Kiln King's Crown"
words['item.clayfolk.first_clay_ball'] = 'First Clay Ball'
# Whom somebody in ash glaze is hard to see for: the animals of the land below, soft, baked and of the caves.
tag(f'{D}/tags/entity_type/ash_glaze_fools', *(f'clayfolk:{n}' for n in list(BEASTS) + list(BAKED) + ['sherdling'] + list(GROTTO)))

for path, values in TAGS.items():
    put(path + '.json', {'values': values})

lang_path = f'{A}/lang/en_us.json'
text = open(lang_path).read()
have = json.loads(text)
new = {k: v for k, v in words.items() if k not in have}
if new:
    end = text.rstrip().rstrip('}').rstrip()
    lines = ',\n'.join(f'\t{json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}' for k, v in new.items())
    open(lang_path, 'w').write(end + ',\n' + lines + '\n}\n')
print(len(new), 'new words')
