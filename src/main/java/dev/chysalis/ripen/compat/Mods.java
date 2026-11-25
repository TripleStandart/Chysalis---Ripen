package dev.chysalis.ripen.compat;

import net.fabricmc.loader.api.FabricLoader;

/** Which optional mods are present. */
public final class Mods {
    private Mods() {}

    /** Propagate seats plants, torches, doors ... on ripened blocks (they are Propagate supports). */
    public static final boolean PROPAGATE = FabricLoader.getInstance().isModLoaded("propagate");
}
