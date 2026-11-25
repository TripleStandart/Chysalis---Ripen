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
    write('data/ripen/tags/block/rocky.json', {'replace': False, 'values': [
        '#minecraft:base_stone_overworld', '#minecraft:terracotta', opt('minecraft:sandstone'),
        opt('minecraft:red_sandstone'), opt('minecraft:calcite'), opt('minecraft:dripstone_block'),
        opt('minecraft:end_stone'), opt('#minecraft:base_stone_nether')]})
    write('data/ripen/tags/block/never.json', {'replace': False, 'values': []})
    write('data/ripen/tags/worldgen/structure/ripens_around.json', {'replace': False, 'values': []})
    write('data/ripen/tags/worldgen/structure/ripens_under.json', {'replace': False, 'values': []})

    # Other mods
    write('data/propagate/tags/block/supports.json', {'replace': False, 'values': [opt('#ripen:ripened')]})
    write('data/chysalis/tags/block/not_chiselable.json', {'replace': False, 'values': [opt('#ripen:ripened')]})

    en = {
        'ripen.message.loosened': 'Loosened into bits - chisel away',
        'ripen.tab': 'Ripen',
        'ripen.config.title': 'Ripen',
        'ripen.config.page.gameplay': 'Gameplay',
        'ripen.config.page.worlds': 'New worlds',
        'ripen.config.gameplay.hint': 'Applies to every world (server: config/ripen.json).',
        'ripen.config.worlds.hint': 'Defaults for new worlds. Each world keeps the settings it was created with.',
        'ripen.setting.algorithm': 'Terrain: %s',
        'ripen.setting.algorithm.tip': 'Chiseled: the top of the ground becomes chiseled blocks shaped at bit level (smooth slopes, sharp cliffs). Carved and Smooth: the first version, whole-block slopes. Off: vanilla terrain.',
        'ripen.setting.blocky': 'Blocky patches: %s',
        'ripen.setting.blocky.tip': 'How many gentle steps stay blocky instead of becoming smooth slopes, for variety.',
        'ripen.setting.rock': 'Rock edges: %s',
        'ripen.setting.rock.tip': 'How often steps on stone, terracotta and sandstone keep sharp edges (terraced, rocky look). Cliffs and mountain walls always stay sharp.',
        'ripen.setting.plants': 'Plants on slopes: %s',
        'ripen.setting.plants.tip': 'Auto: with Propagate plants stay and sit on the slope; without it short grass is removed and other plants keep their block full.',
        'ripen.setting.structures': 'Protect structures: %s',
        'ripen.setting.structures.tip': 'Keep the ground under and around villages, temples and other structures full.',
        'ripen.setting.dimensions': 'Dimensions: %s',
        'ripen.setting.dimensions.tip': 'Where new terrain is shaped.',
        'ripen.setting.natural_drops': 'Natural blocks drop full blocks: %s',
        'ripen.setting.natural_drops.tip': 'Mining a chiseled block placed by world generation (and not changed since) gives its normal drop, e.g. cobblestone from stone. Your own chiseled blocks and structure blocks keep their normal drops.',
        'ripen.value.chiseled': 'Chiseled', 'ripen.value.chiseled_missing': 'Chiseled (needs Chysalis 0.5)',
        'ripen.value.carved_smooth': 'Carved and Smooth', 'ripen.value.off': 'Off', 'ripen.value.on': 'On',
        'ripen.value.few': 'Few', 'ripen.value.some': 'Some', 'ripen.value.many': 'Many',
        'ripen.value.soft': 'Soft', 'ripen.value.normal': 'Normal', 'ripen.value.sharp': 'Sharp',
        'ripen.value.auto': 'Auto', 'ripen.value.remove': 'Remove small plants', 'ripen.value.keep_full': 'Keep blocks full',
        'ripen.value.overworld': 'Overworld', 'ripen.value.all': 'All',
    }
    de = dict(en)
    de.update({
        'ripen.message.loosened': 'Zu Bits gelockert - jetzt mei\u00dfeln',
        'ripen.config.page.gameplay': 'Spiel', 'ripen.config.page.worlds': 'Neue Welten',
        'ripen.config.gameplay.hint': 'Gilt f\u00fcr alle Welten (Server: config/ripen.json).',
        'ripen.config.worlds.hint': 'Vorgaben f\u00fcr neue Welten. Jede Welt beh\u00e4lt ihre Einstellungen.',
        'ripen.setting.algorithm': 'Gel\u00e4nde: %s', 'ripen.setting.blocky': 'Kantige Stellen: %s',
        'ripen.setting.rock': 'Felskanten: %s', 'ripen.setting.plants': 'Pflanzen am Hang: %s',
        'ripen.setting.structures': 'Bauwerke sch\u00fctzen: %s', 'ripen.setting.dimensions': 'Dimensionen: %s',
        'ripen.setting.natural_drops': 'Nat\u00fcrliche Bl\u00f6cke geben volle Bl\u00f6cke: %s',
        'ripen.value.chiseled': 'Gemei\u00dfelt', 'ripen.value.chiseled_missing': 'Gemei\u00dfelt (braucht Chysalis 0.5)',
        'ripen.value.carved_smooth': 'Carved and Smooth', 'ripen.value.off': 'Aus', 'ripen.value.on': 'An',
        'ripen.value.few': 'Wenige', 'ripen.value.some': 'Einige', 'ripen.value.many': 'Viele',
        'ripen.value.soft': 'Weich', 'ripen.value.normal': 'Normal', 'ripen.value.sharp': 'Scharf',
        'ripen.value.auto': 'Automatisch', 'ripen.value.remove': 'Kleine Pflanzen entfernen', 'ripen.value.keep_full': 'Bl\u00f6cke voll lassen',
        'ripen.value.overworld': 'Oberwelt', 'ripen.value.all': 'Alle',
    })
    write('assets/ripen/lang/en_us.json', en)
    write('assets/ripen/lang/de_de.json', de)
    print(f'{len(MATERIALS)} materials, {len(tags)} vanilla tags')


if __name__ == '__main__':
    main()
