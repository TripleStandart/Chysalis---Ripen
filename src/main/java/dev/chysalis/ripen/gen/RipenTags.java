package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.Ripen;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Data-pack tags that steer ripening (all can be extended by other mods and packs). */
public final class RipenTags {
    private RipenTags() {}

    /** Every ripened block (generated). */
    public static final TagKey<Block> RIPENED = block("ripened");
    /** Looked through while searching a column's ground, like air (leaves, vines ...). */
    public static final TagKey<Block> SEE_THROUGH = block("see_through");
    /** Small plants removed from ripening blocks when nothing can seat them on the slope. */
    public static final TagKey<Block> CLEAR_ON_SLOPE = block("clear_on_slope");
    /** Plants that stay on a ripened block when Propagate is installed (it lowers them onto the slope). */
    public static final TagKey<Block> RESTS_ON_SLOPE = block("rests_on_slope");
    /** Rock: steps on it stay sharp more often in the chiseled algorithm. */
    public static final TagKey<Block> ROCKY = block("rocky");
    /** Materials that never ripen even if registered (e.g. to switch one off with a data pack). */
    public static final TagKey<Block> NEVER = block("never");
    /** Things standing on the ground (logs, mushroom blocks, pumpkins): the column counts at the ground below them. */
    public static final TagKey<Block> STANDS_ON_GROUND = block("stands_on_ground");
    /** Water plants that stay on a shaped bed (kelp, seagrass, corals, sea pickles). */
    public static final TagKey<Block> RESTS_UNDERWATER = block("rests_underwater");

    /**
     * Structures built for ripened ground: the ground right under their pieces stays full (doors, beds,
     * Unfurl pieces keep a flat floor), but there is no extra margin, so slopes run up to their walls.
     */
    public static final TagKey<Structure> RIPENS_AROUND = TagKey.create(Registries.STRUCTURE, Ripen.id("ripens_around"));
    /** Structures that place everything themselves (or reshape the ground on purpose): no guard at all. */
    public static final TagKey<Structure> RIPENS_UNDER = TagKey.create(Registries.STRUCTURE, Ripen.id("ripens_under"));

    private static TagKey<Block> block(String path) {
        return TagKey.create(Registries.BLOCK, Ripen.id(path));
    }
}
