package dev.chysalis.ripen.compat;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.core.Surface;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Chysalis recipe blocks (Chysalis >= 0.5.0): natural chiseled blocks that store a few numbers and are
 * rebuilt into bits by Ripen's grid source on server and clients.
 *
 * <p>Reached through method handles so Ripen builds without the 0.5.0 jar and still runs (with the
 * "Carved and Smooth" algorithm only) on older Chysalis versions.
 */
public final class Recipes {
    /** Grid source id of Ripen's terrain blocks. */
    public static final Identifier TERRAIN = Ripen.id("terrain");
    /** params[0]: format; params[1]: kind; params[2..17]: corner controls. */
    public static final int FORMAT = 1, KIND_CUT = 1, KIND_FILL = 2;

    public static final boolean AVAILABLE;
    private static MethodHandle placeChunk, placeLevel, source, params, materials;

    static {
        boolean ok = false;
        if (ChysalisCompat.AVAILABLE) {
            try {
                ClassLoader cl = Recipes.class.getClassLoader();
                Class<?> api = Class.forName("dev.chysalis.api.ChysalisApi", true, cl);
                Class<?> gridSource = Class.forName("dev.chysalis.api.GridSource", true, cl);
                MethodHandles.Lookup l = MethodHandles.publicLookup();
                placeChunk = l.findStatic(api, "placeRecipe", MethodType.methodType(void.class, ChunkAccess.class, BlockPos.class, Identifier.class, List.class, int[].class));
                placeLevel = l.findStatic(api, "placeRecipe", MethodType.methodType(void.class, Level.class, BlockPos.class, Identifier.class, List.class, int[].class));
                source = l.findStatic(api, "recipeSource", MethodType.methodType(Identifier.class, BlockGetter.class, BlockPos.class));
                params = l.findStatic(api, "recipeParams", MethodType.methodType(int[].class, BlockGetter.class, BlockPos.class));
                materials = l.findStatic(api, "recipeMaterials", MethodType.methodType(List.class, BlockGetter.class, BlockPos.class));
                MethodHandle register = l.findStatic(api, "registerGridSource", MethodType.methodType(void.class, Identifier.class, gridSource));
                Object src = Proxy.newProxyInstance(cl, new Class<?>[]{gridSource}, (proxy, m, args) -> switch (m.getName()) {
                    case "build" -> buildTerrain(castList(args[0]), (int[]) args[1]);
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "ripen:terrain grid source";
                    default -> null;
                });
                register.invoke(TERRAIN, src);
                ok = true;
            } catch (Throwable t) {
                Ripen.LOG.info("Ripen: Chysalis without recipe blocks (needs 0.5.0+); only \"Carved and Smooth\" can run ({})", t.toString());
            }
        }
        AVAILABLE = ok;
    }

    private Recipes() {}

    public static void init() {
        // class load registers the grid source
    }

    @SuppressWarnings("unchecked")
    private static List<BlockState> castList(Object o) {
        return (List<BlockState>) o;
    }

    /** Ripen's grid source: material 0 filled up to the surface given by the 16 corner controls. */
    static Object buildTerrain(List<BlockState> mats, int[] p) {
        if (mats.isEmpty() || p.length < 18 || p[0] != FORMAT) return null;
        int[] c = new int[16];
        System.arraycopy(p, 2, c, 0, 16);
        boolean[] solid = Surface.solid(Surface.heights(c));
        return ChysalisCompat.grid(mats.get(0), solid);
    }

    public static int[] terrainParams(int kind, int[] controls) {
        int[] p = new int[18];
        p[0] = FORMAT;
        p[1] = kind;
        System.arraycopy(controls, 0, p, 2, 16);
        return p;
    }

    /** World generation: place into a ProtoChunk. */
    public static void place(ChunkAccess chunk, BlockPos pos, BlockState material, int kind, int[] controls) {
        try {
            placeChunk.invoke(chunk, pos, TERRAIN, List.of(material), terrainParams(kind, controls));
        } catch (Throwable t) {
            throw new IllegalStateException("Chysalis placeRecipe failed", t);
        }
    }

    /** Live level (server). */
    public static void place(Level level, BlockPos pos, BlockState material, int kind, int[] controls) {
        try {
            placeLevel.invoke(level, pos, TERRAIN, List.of(material), terrainParams(kind, controls));
        } catch (Throwable t) {
            throw new IllegalStateException("Chysalis placeRecipe failed", t);
        }
    }

    /** True if the block at pos is an unedited Ripen recipe block (placed by world generation). */
    public static boolean isNatural(BlockGetter level, BlockPos pos) {
        if (!AVAILABLE) return false;
        try {
            Identifier id = (Identifier) source.invoke(level, pos);
            return id != null && Ripen.MOD_ID.equals(id.getNamespace());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Kind of an unedited Ripen terrain block, or 0. */
    public static int kind(BlockGetter level, BlockPos pos) {
        if (!AVAILABLE) return 0;
        try {
            if (!TERRAIN.equals(source.invoke(level, pos))) return 0;
            int[] p = (int[]) params.invoke(level, pos);
            return p != null && p.length > 1 ? p[1] : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<BlockState> materials(BlockGetter level, BlockPos pos) {
        if (!AVAILABLE) return null;
        try {
            return (List<BlockState>) materials.invoke(level, pos);
        } catch (Throwable t) {
            return null;
        }
    }
}
