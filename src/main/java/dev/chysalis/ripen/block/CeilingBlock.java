package dev.chysalis.ripen.block;

import net.minecraft.world.level.block.Block;

/**
 * Catalogue terrain hanging from above: cave roofs. The same 625 corner shapes as {@link TerrainBlock}, measured
 * downwards from the top of the block (corner 16 = the whole block, 4 = a quarter block hanging down). Rock only,
 * never fluid-logged.
 */
public class CeilingBlock extends TerrainBlock {
    public CeilingBlock(Block material, Properties properties) {
        super(material, properties);
    }

    @Override
    public boolean hanging() {
        return true;
    }
}
