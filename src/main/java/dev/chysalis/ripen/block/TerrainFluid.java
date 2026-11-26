package dev.chysalis.ripen.block;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** What fills the empty part of a {@link TerrainBlock}: nothing, water or lava (fluid-logging). */
public enum TerrainFluid implements StringRepresentable {
    NONE("none"), WATER("water"), LAVA("lava");

    private final String name;

    TerrainFluid(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** The source fluid (EMPTY for NONE). */
    public Fluid fluid() {
        return switch (this) {
            case WATER -> Fluids.WATER;
            case LAVA -> Fluids.LAVA;
            default -> Fluids.EMPTY;
        };
    }

    /** WATER for water (flowing too), LAVA for lava, else NONE. */
    public static TerrainFluid of(Fluid f) {
        if (f == Fluids.WATER || f == Fluids.FLOWING_WATER) return WATER;
        if (f == Fluids.LAVA || f == Fluids.FLOWING_LAVA) return LAVA;
        return NONE;
    }

    /** The plain block of this fluid (air for NONE). */
    public net.minecraft.world.level.block.state.BlockState block() {
        return switch (this) {
            case WATER -> net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
            case LAVA -> net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState();
            default -> net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        };
    }
}
