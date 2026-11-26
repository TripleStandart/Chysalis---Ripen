package dev.chysalis.ripen.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Corners;
import dev.chysalis.ripen.gen.RipenPass;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * <ul>
 *   <li>{@code /ripen inspect} - what the looked-at block is</li>
 *   <li>{@code /ripen status} - settings in use</li>
 *   <li>{@code /ripen area <radius>} - ripen loaded chunks around you (old terrain, or after changing
 *       settings; gamemaster)</li>
 *   <li>{@code /ripen restore <radius>} - turn ripened blocks around you back into full blocks
 *       (gamemaster; run it over your builds before removing the mod)</li>
 * </ul>
 */
public final class RipenCommands {
    private RipenCommands() {}

    private static boolean gm(CommandSourceStack src) {
        return src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("ripen")
                        .then(Commands.literal("inspect").executes(ctx -> inspect(ctx.getSource())))
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(Commands.literal("stats").executes(ctx -> {
                            say(ctx.getSource(), "Ripen world generation " + dev.chysalis.ripen.gen.Timing.summary());
                            return 1;
                        }))
                        .then(Commands.literal("area").requires(RipenCommands::gm)
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 8))
                                        .executes(ctx -> area(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius"), false))))
                        .then(Commands.literal("restore").requires(RipenCommands::gm)
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 16))
                                        .executes(ctx -> area(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius"), true))))));
    }

    private static void say(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }

    private static int status(CommandSourceStack src) {
        RipenConfig c = RipenConfig.get();
        String algo = dev.chysalis.ripen.gen.RipenPass.chiseled(c) ? "Chiseled" : RipenConfig.OFF.equals(c.algorithm) ? "Off" : "Carved and Smooth";
        say(src, "Ripen: " + algo + ", " + (c.enabled ? "on" : "off") + ", dimensions " + (c.dimensions.isEmpty() ? "all" : c.dimensions)
                + ", slopes over " + c.slope_length + " block(s), cliff edges " + (c.round_cliff_edges ? "rounded" : "kept")
                + ", plants " + c.plants + ", structures " + (c.protect_structures ? "protected (+" + c.structure_margin + ")" : "not protected")
                + ", " + RipenBlocks.count() + " materials");
        return 1;
    }

    private static int inspect(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        HitResult hit = player.pick(8.0, 1.0f, false);
        if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) {
            src.sendFailure(Component.literal("Look at a block."));
            return 0;
        }
        BlockPos pos = bhr.getBlockPos();
        BlockState st = player.level().getBlockState(pos);
        if (st.getBlock() instanceof RipenedBlock r) {
            Corners c = RipenedBlock.corners(st);
            say(src, String.format("Ripened %s: %s, downhill %s, corners NW %d NE %d SW %d SE %d (of 16)",
                    BuiltInRegistries.BLOCK.getKey(r.material()), st.getValue(RipenedBlock.SHAPE).getSerializedName(),
                    st.getValue(RipenedBlock.FACING).getSerializedName(), c.nw(), c.ne(), c.sw(), c.se()));
        } else if (st.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock t) {
            int[] c = dev.chysalis.ripen.block.TerrainBlock.corners(st);
            say(src, String.format("Terrain %s, catalogue shape %d of 625, corners NW %d NE %d SW %d SE %d (of 16), no block entity",
                    BuiltInRegistries.BLOCK.getKey(t.material()), dev.chysalis.ripen.block.TerrainBlock.index(st), c[0], c[1], c[2], c[3]));
        } else {
            say(src, BuiltInRegistries.BLOCK.getKey(st.getBlock()) + (RipenBlocks.forMaterial(st.getBlock()) != null
                    ? ": ripens where it forms a step edge" : ": does not ripen"));
        }
        return 1;
    }

    private static int area(CommandSourceStack src, int radius, boolean restore) {
        ServerLevel level = src.getLevel();
        BlockPos at = BlockPos.containing(src.getPosition());
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        int blocks = 0, chunks = 0;
        for (int dz = -radius; dz <= radius; dz++)
            for (int dx = -radius; dx <= radius; dx++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
                if (chunk == null) continue;
                chunks++;
                blocks += restore ? RipenPass.restore(level, chunk) : RipenPass.ripenLoaded(level, chunk);
            }
        say(src, (restore ? "Ripen: restored " : "Ripen: changed ") + blocks + " block(s) in " + chunks + " loaded chunk(s).");
        return 1;
    }
}
