#!/usr/bin/env python3
"""Generates Ripen's blockstates, tags and lang files from the material list.

Run from the repository root:  python3 tools/gen_resources.py
Keep MATERIALS in step with RipenBlocks.VANILLA.
"""
import json, os

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources')

TERRACOTTA = ['terracotta'] + [c + '_terracotta' for c in (
    'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black').split()]

# material -> (tool tag, extra vanilla tags)
MATERIALS = {
    'grass_block': ('shovel', ['dirt']), 'dirt': ('shovel', ['dirt']), 'coarse_dirt': ('shovel', ['dirt']),
    'rooted_dirt': ('shovel', ['dirt']), 'podzol': ('shovel', ['dirt']), 'mycelium': ('shovel', ['dirt']),
    'mud': ('shovel', ['dirt']), 'moss_block': ('hoe', ['dirt']), 'pale_moss_block': ('hoe', []),
    'sand': ('shovel', ['sand']), 'red_sand': ('shovel', ['sand']), 'gravel': ('shovel', []),
    'clay': ('shovel', []), 'snow_block': ('shovel', []),
    'stone': ('pickaxe', ['base_stone_overworld']), 'deepslate': ('pickaxe', ['base_stone_overworld']),
    'andesite': ('pickaxe', ['base_stone_overworld']), 'diorite': ('pickaxe', ['base_stone_overworld']),
    'granite': ('pickaxe', ['base_stone_overworld']), 'tuff': ('pickaxe', ['base_stone_overworld']),
    'calcite': ('pickaxe', []), 'dripstone_block': ('pickaxe', []),
    'sandstone': ('pickaxe', []), 'red_sandstone': ('pickaxe', []),
    'netherrack': ('pickaxe', ['base_stone_nether']), 'soul_soil': ('shovel', []), 'end_stone': ('pickaxe', []),
}
for t in TERRACOTTA:
    MATERIALS[t] = ('pickaxe', ['terracotta'])


def write(path, obj):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def opt(i):
    """Optional tag entry: a material switched off in the config doesn't break the whole tag."""
    return {'id': i, 'required': False}


def main():
    tags = {}
    for mat, (tool, extra) in MATERIALS.items():
        rid = 'ripen:' + mat
        write(f'assets/ripen/blockstates/{mat}.json', {'variants': {'': {'model': f'minecraft:block/{mat}'}}})
        for t in [f'mineable/{tool}'] + extra:
            tags.setdefault(t, []).append(rid)
    for t, ids in sorted(tags.items()):
        write(f'data/minecraft/tags/block/{t}.json', {'replace': False, 'values': [opt(i) for i in ids]})
    write('data/ripen/tags/block/ripened.json', {'replace': False, 'values': [opt('ripen:' + m) for m in MATERIALS]})

    # Steering tags (data packs and other mods can add to them)
    write('data/ripen/tags/block/see_through.json', {'replace': False, 'values': [
        '#minecraft:leaves', opt('minecraft:bamboo'), opt('minecraft:cobweb'), opt('minecraft:mangrove_roots')]})
    clear = ['short_grass', 'fern', 'dead_bush', 'short_dry_grass', 'tall_dry_grass', 'leaf_litter', 'bush',
             'pink_petals', 'wildflowers']
    write('data/ripen/tags/block/clear_on_slope.json', {'replace': False,
                                                        'values': [opt('minecraft:' + c) for c in clear]})
    write('data/ripen/tags/block/rests_on_slope.json', {'replace': False, 'values': [
        opt('#ripen:clear_on_slope'), opt('#minecraft:small_flowers'), opt('minecraft:brown_mushroom'),
        opt('minecraft:red_mushroom'), opt('minecraft:firefly_bush')]})
    write('data/ripen/tags/block/never.json', {'replace': False, 'values': []})
    write('data/ripen/tags/worldgen/structure/ripens_around.json', {'replace': False, 'values': []})
    write('data/ripen/tags/worldgen/structure/ripens_under.json', {'replace': False, 'values': []})

    # Other mods
    write('data/propagate/tags/block/supports.json', {'replace': False, 'values': [opt('#ripen:ripened')]})
    write('data/chysalis/tags/block/not_chiselable.json', {'replace': False, 'values': [opt('#ripen:ripened')]})

    write('assets/ripen/lang/en_us.json', {
        'ripen.message.loosened': 'Loosened into bits - chisel away',
    })
    write('assets/ripen/lang/de_de.json', {
        'ripen.message.loosened': 'Zu Bits gelockert - jetzt meißeln',
    })
    print(f'{len(MATERIALS)} materials, {len(tags)} vanilla tags')


if __name__ == '__main__':
    main()
