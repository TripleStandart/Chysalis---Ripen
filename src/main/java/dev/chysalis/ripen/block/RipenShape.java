package dev.chysalis.ripen.block;

import dev.chysalis.ripen.core.Shape;
import net.minecraft.util.StringRepresentable;

/** Block state property values, one per {@link Shape} (same order). */
public enum RipenShape implements StringRepresentable {
    SLOPE, CORNER_IN, CORNER_OUT, GENTLE_LOW, GENTLE_HIGH, SHALLOW_1, SHALLOW_2, SHALLOW_3, SHALLOW_4;

    private static final RipenShape[] VALUES = values();

    public Shape core() {
        return Shape.VALUES[ordinal()];
    }

    public static RipenShape of(Shape s) {
        return VALUES[s.ordinal()];
    }

    @Override
    public String getSerializedName() {
        return core().id();
    }
}
