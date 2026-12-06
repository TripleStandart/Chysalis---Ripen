#!/usr/bin/env python3
"""Generates Ripen's blockstates, tags and lang files from the material list.

Run from the repository root:  python3 tools/gen_resources.py
Keep MATERIALS in step with RipenBlocks.VANILLA.
"""
import json, os

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources')

# materials with a ceiling (cave roof) block; keep in step with RipenBlocks.CEILING_MATERIALS
CEILING = ['stone', 'deepslate', 'andesite', 'diorite', 'granite', 'tuff', 'calcite', 'dripstone_block', 'sandstone',
           'red_sandstone', 'netherrack', 'blackstone', 'basalt', 'end_stone', 'dirt', 'packed_ice']

# logs with a round trunk block; keep in step with RipenBlocks.TRUNK_LOGS
TRUNK_LOGS = ['oak_log', 'spruce_log', 'birch_log', 'jungle_log', 'acacia_log', 'dark_oak_log', 'mangrove_log',
              'cherry_log', 'pale_oak_log']

# logs with a chiseled wood block; keep in step with RipenBlocks.WOOD_LOGS
WOOD_LOGS = ['oak_log', 'spruce_log', 'birch_log', 'jungle_log', 'acacia_log', 'dark_oak_log', 'mangrove_log',
             'cherry_log', 'pale_oak_log', 'crimson_stem', 'warped_stem']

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
    'packed_ice': ('pickaxe', []), 'blackstone': ('pickaxe', ['base_stone_nether']),
    'basalt': ('pickaxe', ['base_stone_nether']), 'smooth_basalt': ('pickaxe', []),
    'crimson_nylium': ('pickaxe', ['nylium']), 'warped_nylium': ('pickaxe', ['nylium']),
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
        # catalogue terrain block (shape in 4 corner properties); the model wrapper draws it
        write(f'assets/ripen/blockstates/terrain/{mat}.json', {'variants': {'': {'model': f'minecraft:block/{mat}'}}})
        for t in [f'mineable/{tool}'] + extra:
            tags.setdefault(t, []).append(rid)
            tags.setdefault(t, []).append('ripen:terrain/' + mat)
            if mat in CEILING:
                tags.setdefault(t, []).append('ripen:ceiling/' + mat)
        if mat in CEILING:
            write(f'assets/ripen/blockstates/ceiling/{mat}.json', {'variants': {'': {'model': f'minecraft:block/{mat}'}}})
    for t, ids in sorted(tags.items()):
        write(f'data/minecraft/tags/block/{t}.json', {'replace': False, 'values': [opt(i) for i in ids]})
    write('data/ripen/tags/block/ripened.json', {'replace': False, 'values': [opt('ripen:' + m) for m in MATERIALS]})
    write('data/ripen/tags/block/terrain.json', {'replace': False, 'values': [opt('ripen:terrain/' + m) for m in MATERIALS]})
    # round trunks (Ripen 0.5.1): drawn by Ripen, tagged like their log (leaves, cocoa, axes, fuel)
    trunk_tags = {}
    for log in TRUNK_LOGS:
        write(f'assets/ripen/blockstates/trunk/{log}.json', {'variants': {'': {'model': f'minecraft:block/{log}'}}})
        wood = log[:-4]
        for t in ['logs', 'logs_that_burn', 'mineable/axe', f'{wood}_logs', 'overworld_natural_logs']:
            trunk_tags.setdefault(t, []).append('ripen:trunk/' + log)
    for t, ids in sorted(trunk_tags.items()):
        path = f'data/minecraft/tags/block/{t}.json'
        full = os.path.join(ROOT, path)
        old = json.load(open(full))['values'] if os.path.exists(full) else []
        write(path, {'replace': False, 'values': old + [opt(i) for i in ids if opt(i) not in old]})
    # chiseled tree wood (Ripen 0.5.3); mod logs get their log's tags at run time (mixin), vanilla ones here too
    wood_tags = {}
    for log in WOOD_LOGS:
        write(f'assets/ripen/blockstates/wood/{log}.json', {'variants': {'': {'model': f'minecraft:block/{log}'}}})
        wood = log.rsplit('_', 1)[0]
        tags = ['logs', 'mineable/axe', f'{wood}_logs' if log.endswith('_log') else f'{wood}_stems']
        if log.endswith('_log'):
            tags += ['logs_that_burn', 'overworld_natural_logs']
        for t in tags:
            wood_tags.setdefault(t, []).append('ripen:wood/' + log)
    for t, ids in sorted(wood_tags.items()):
        path = f'data/minecraft/tags/block/{t}.json'
        full = os.path.join(ROOT, path)
        old = json.load(open(full))['values'] if os.path.exists(full) else []
        write(path, {'replace': False, 'values': old + [opt(i) for i in ids if opt(i) not in old]})
    write('data/ripen/tags/block/wood.json', {'replace': False, 'values': [opt('ripen:wood/' + l) for l in WOOD_LOGS]})
    write('data/ripen/tags/block/trunk.json', {'replace': False, 'values': [opt('ripen:trunk/' + l) for l in TRUNK_LOGS]})
    write('data/ripen/tags/block/ceiling.json', {'replace': False, 'values': [opt('ripen:ceiling/' + m) for m in CEILING]})

    # Steering tags (data packs and other mods can add to them)
    write('data/ripen/tags/block/see_through.json', {'replace': False, 'values': [
        '#minecraft:leaves', opt('minecraft:bamboo'), opt('minecraft:cobweb'), opt('minecraft:mangrove_roots'),
        # small things with collision that are not ground (Ripen 0.5.0): dripstone, carpets, dripleaves, pickles
        opt('minecraft:pointed_dripstone'), opt('#minecraft:wool_carpets'), opt('minecraft:moss_carpet'),
        opt('minecraft:pale_moss_carpet'), opt('minecraft:big_dripleaf'), opt('minecraft:sea_pickle'),
        opt('minecraft:amethyst_cluster'), opt('minecraft:large_amethyst_bud'), opt('minecraft:medium_amethyst_bud'),
        opt('minecraft:small_amethyst_bud'), opt('minecraft:azalea'), opt('minecraft:flowering_azalea')]})
    clear = ['short_grass', 'fern', 'dead_bush', 'short_dry_grass', 'tall_dry_grass', 'leaf_litter', 'bush',
             'pink_petals', 'wildflowers', 'moss_carpet', 'pale_moss_carpet']
    write('data/ripen/tags/block/clear_on_slope.json', {'replace': False,
                                                        'values': [opt('#minecraft:replaceable'), opt('#minecraft:small_flowers')]
                                                                  + [opt('minecraft:' + c) for c in clear]})
    write('data/ripen/tags/block/rests_on_slope.json', {'replace': False, 'values': [
        opt('#ripen:clear_on_slope'), opt('#minecraft:small_flowers'), opt('minecraft:brown_mushroom'),
        opt('minecraft:red_mushroom'), opt('minecraft:firefly_bush')]})
    write('data/ripen/tags/block/rests_underwater.json', {'replace': False, 'values': [
        opt('minecraft:kelp'), opt('minecraft:kelp_plant'), opt('minecraft:seagrass'), opt('minecraft:tall_seagrass'),
        opt('minecraft:sea_pickle'), opt('#minecraft:corals')]})
    write('data/ripen/tags/block/rocky.json', {'replace': False, 'values': [
        '#minecraft:base_stone_overworld', '#minecraft:terracotta', opt('minecraft:sandstone'),
        opt('minecraft:red_sandstone'), opt('minecraft:calcite'), opt('minecraft:dripstone_block'),
        opt('minecraft:end_stone'), opt('#minecraft:base_stone_nether')]})
    # things standing on the ground: the column counts at the ground below them (Ripen 0.4.6)
    write('data/ripen/tags/block/stands_on_ground.json', {'replace': False, 'values': [
        opt('#minecraft:logs'), opt('minecraft:brown_mushroom_block'), opt('minecraft:red_mushroom_block'),
        opt('minecraft:mushroom_stem'), opt('minecraft:pumpkin'), opt('minecraft:carved_pumpkin'), opt('minecraft:melon'),
        opt('minecraft:hay_block'), opt('minecraft:bee_nest'), opt('#c:mushroom_blocks'), opt('minecraft:cactus'),
        opt('minecraft:cactus_flower'), opt('minecraft:dried_kelp_block')]})
    write('data/ripen/tags/block/never.json', {'replace': False, 'values': [
        opt('#minecraft:logs'), opt('#minecraft:leaves'), opt('minecraft:pumpkin'), opt('minecraft:melon'),
        opt('minecraft:hay_block'), opt('minecraft:mushroom_stem'), opt('minecraft:brown_mushroom_block'),
        opt('minecraft:red_mushroom_block'), opt('minecraft:bedrock'), opt('minecraft:obsidian'),
        opt('minecraft:spawner'), opt('#minecraft:wool'), opt('#minecraft:planks'), opt('minecraft:bookshelf'),
        opt('#c:storage_blocks'), opt('#c:ores'), opt('minecraft:glass'), opt('#c:glass_blocks')]})
    write('data/ripen/tags/worldgen/structure/ripens_around.json', {'replace': False, 'values': []})
    write('data/ripen/tags/worldgen/structure/ripens_under.json', {'replace': False, 'values': []})

    # Other mods
    write('data/propagate/tags/block/supports.json', {'replace': False, 'values': [opt('#ripen:ripened'), opt('#ripen:terrain')]})
    write('data/chysalis/tags/block/not_chiselable.json', {'replace': False, 'values': [opt('#ripen:ripened')]})

    en = {
        'ripen.message.loosened': 'Loosened into bits - chisel away',
        'ripen.tab': 'Ripen',
        'ripen.config.title': 'Ripen',
        'ripen.config.page.gameplay': 'Gameplay',
        'ripen.config.page.worlds': 'New worlds',
        'ripen.config.gameplay.hint': 'Applies to every world (server: config/ripen.json). The look is per player.',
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
        'ripen.value.overworld': 'Overworld', 'ripen.value.all': 'All', 'ripen.value.none': 'None',
        'ripen.setting.plant_offsets': 'Plants on slopes: %s',
        'ripen.setting.plant_offsets.tip': 'On: plants, dripstone, corals and other small things on shaped ground are drawn sitting on the slope instead of floating at the top of the block (only the drawing moves). Things Propagate moves are left to Propagate.',
        'ripen.setting.edge_blend': 'Material borders: %s',
        'ripen.setting.edge_blend.tip': 'Rough: where two ground materials meet (stone and sand, grass and gravel), the border is drawn as a ragged line of quarter-block cells of both. Off: straight block edges. Only the look changes; every block still drops as one material.',
        'ripen.value.rough': 'Rough',
        'ripen.setting.trees': 'Tree wood: %s',
        'ripen.setting.trees.tip': 'Chiseled: the logs of natural trees become slim chiseled wood: square trunks that get thinner towards the top, slim branches and twigs into the crown (also for trees grown from saplings and for mod trees). Mining gives normal logs; a chisel keeps the shape. Vanilla: logs stay as they are.',
        'ripen.value.chiseled': 'Chiseled', 'ripen.value.vanilla': 'Vanilla', 'ripen.value.round': 'Round',
        'ripen.setting.tree_leaves': 'Tree crowns: %s',
        'ripen.setting.tree_leaves.tip': 'Round: crowns of natural trees are rounded off (lone corner leaves go, dents fill in). Works with or without chiseled wood. Vanilla: leaves stay as generated.',
        'ripen.setting.leaf_shapes': 'Leaf look: %s',
        'ripen.setting.leaf_shapes.tip': 'Round: leaves at the edge of a crown are drawn as rounded quarter-block cells, and a chisel keeps that shape. They stay normal leaves (decay, drops, shears, tree fellers). Vanilla: plain cubes.',
        'ripen.setting.underwater': 'Under water: %s',
        'ripen.setting.underwater.tip': 'On: sea, lake and river beds and their shores are shaped too; shaped blocks below the water line hold water (lava lakes likewise).',
        'ripen.setting.caves': 'Caves: %s',
        'ripen.setting.caves.tip': 'On: cave floors are rounded off, cave roofs get rough rounded shapes. Ores stay full blocks.',
        'ripen.setting.render_style': 'Terrain look: %s',
        'ripen.setting.render_style.tip': 'How generated terrain is drawn (your client only; your own chiseled blocks always keep every bit). Smooth: curved surface. Smooth (fine): rounder, more polygons. Fast: corners joined by 1-2 triangles, fewest polygons. Terraced: quarter-block steps. Chunky: half-block steps (potato PCs). Bits: every bit, like your own chiseled blocks (most polygons).',
        'ripen.value.smooth': 'Smooth', 'ripen.value.smooth_fine': 'Smooth (fine)', 'ripen.value.terraced': 'Terraced',
        'ripen.value.bits': 'Bits', 'ripen.value.fast': 'Fast', 'ripen.value.chunky': 'Chunky',
        'ripen.setting.grass_sides': 'Grass sides: %s',
        'ripen.setting.grass_sides.tip': 'Natural: grass scattered over the sides of grass blocks, thinning out down walls (dirt at the bottom of high walls, mostly green on small steps): no stripes on terraced hills. Vanilla: the usual green band on every block.',
        'ripen.value.natural': 'Natural', 'ripen.value.vanilla': 'Vanilla',
        'ripen.setting.storage': 'Storage: %s',
        'ripen.setting.storage.tip': 'Shapes (recommended): every generated block is one of 625 catalogue shapes stored in the block itself, as cheap as plain blocks. Precise: exact curves, one block entity per block (much slower to save, load and draw).',
        'ripen.value.shapes': 'Shapes (fast)', 'ripen.value.precise': 'Precise (slow)',
        'ripen.setting.cliff': 'Walls from: %s',
        'ripen.setting.cliff.tip': 'Height differences of at least this many blocks stay sharp walls (cliffs, mountain walls rising out of the ground). Smaller steps are smoothed.',
        'ripen.value.cliff3': '3 blocks', 'ripen.value.cliff4': '4 blocks', 'ripen.value.cliff6': '6 blocks',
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
        'ripen.value.overworld': 'Oberwelt', 'ripen.value.all': 'Alle', 'ripen.value.none': 'Keine',
        'ripen.setting.plant_offsets': 'Pflanzen am Hang: %s',
        'ripen.setting.plant_offsets.tip': 'An: Pflanzen, Tropfstein, Korallen und andere kleine Dinge auf geformtem Boden sitzen sichtbar auf dem Hang statt oben am Block zu schweben (nur die Darstellung). Was Propagate verschiebt, bleibt Propagate \u00fcberlassen.',
        'ripen.setting.edge_blend': 'Materialgrenzen: %s',
        'ripen.setting.edge_blend.tip': 'Rau: Wo zwei Bodenmaterialien aufeinandertreffen (Stein und Sand, Gras und Kies), wird die Grenze als unregelm\u00e4\u00dfige Linie aus Viertelblock-Zellen beider gezeichnet. Aus: gerade Blockkanten. Nur die Optik \u00e4ndert sich; jeder Block bleibt ein Material.',
        'ripen.value.rough': 'Rau',
        'ripen.setting.trees': 'Baumholz: %s',
        'ripen.setting.trees.tip': 'Gemei\u00dfelt: Die St\u00e4mme nat\u00fcrlicher B\u00e4ume werden zu schlankem gemei\u00dfeltem Holz: eckige St\u00e4mme, die nach oben d\u00fcnner werden, schlanke \u00c4ste und Zweige in die Krone (auch bei B\u00e4umen aus Setzlingen und Mod-B\u00e4umen). Abbauen gibt normale St\u00e4mme, ein Mei\u00dfel beh\u00e4lt die Form. Vanilla: St\u00e4mme bleiben, wie sie sind.',
        'ripen.value.chiseled': 'Gemei\u00dfelt', 'ripen.value.vanilla': 'Vanilla', 'ripen.value.round': 'Rund',
        'ripen.setting.tree_leaves': 'Baumkronen: %s',
        'ripen.setting.tree_leaves.tip': 'Rund: Kronen nat\u00fcrlicher B\u00e4ume werden abgerundet (einzelne Eckbl\u00e4tter verschwinden, L\u00fccken f\u00fcllen sich). Geht mit und ohne gemei\u00dfeltes Holz. Vanilla: Laub bleibt wie generiert.',
        'ripen.setting.leaf_shapes': 'Laub-Look: %s',
        'ripen.setting.leaf_shapes.tip': 'Rund: Laub am Rand einer Krone wird als abgerundete Viertelblock-Zellen gezeichnet, ein Mei\u00dfel beh\u00e4lt diese Form. Es bleibt normales Laub (Verfall, Drops, Schere, Baumf\u00e4ller). Vanilla: einfache W\u00fcrfel.',
        'ripen.setting.underwater': 'Unter Wasser: %s',
        'ripen.setting.underwater.tip': 'An: Meeres-, See- und Flussgr\u00fcnde und ihre Ufer werden ebenfalls geformt; geformte Bl\u00f6cke unter der Wasserlinie halten Wasser (Lavaseen ebenso).',
        'ripen.setting.caves': 'H\u00f6hlen: %s',
        'ripen.setting.caves.tip': 'An: H\u00f6hlenb\u00f6den werden abgerundet, H\u00f6hlendecken bekommen raue, runde Formen. Erze bleiben volle Bl\u00f6cke.',
        'ripen.setting.render_style': 'Gel\u00e4nde-Look: %s',
        'ripen.value.smooth': 'Glatt', 'ripen.value.smooth_fine': 'Glatt (fein)', 'ripen.value.terraced': 'Terrassen',
        'ripen.value.bits': 'Bits', 'ripen.value.fast': 'Schnell', 'ripen.value.chunky': 'Grob',
        'ripen.setting.grass_sides': 'Grasseiten: %s',
        'ripen.setting.grass_sides.tip': 'Nat\u00fcrlich: Gras verteilt sich \u00fcber die Seiten von Grasbl\u00f6cken und wird an W\u00e4nden nach unten weniger (unten an hohen W\u00e4nden Erde, an kleinen Stufen fast gr\u00fcn): keine Streifen an Terrassenh\u00e4ngen. Vanilla: der \u00fcbliche gr\u00fcne Streifen an jedem Block.',
        'ripen.value.natural': 'Nat\u00fcrlich', 'ripen.value.vanilla': 'Vanilla',
        'ripen.setting.storage': 'Speicherung: %s',
        'ripen.setting.storage.tip': 'Formen (empfohlen): jeder generierte Block ist eine von 625 Katalog-Formen im Block selbst, so g\u00fcnstig wie normale Bl\u00f6cke. Genau: exakte Kurven, ein Block-Entity pro Block (viel langsamer beim Speichern, Laden und Zeichnen).',
        'ripen.value.shapes': 'Formen (schnell)', 'ripen.value.precise': 'Genau (langsam)',
        'ripen.setting.cliff': 'W\u00e4nde ab: %s',
        'ripen.value.cliff3': '3 Bl\u00f6cken', 'ripen.value.cliff4': '4 Bl\u00f6cken', 'ripen.value.cliff6': '6 Bl\u00f6cken',
    })
    write('assets/ripen/lang/en_us.json', en)
    write('assets/ripen/lang/de_de.json', de)
    print(f'{len(MATERIALS)} materials, {len(tags)} vanilla tags')


if __name__ == '__main__':
    main()
