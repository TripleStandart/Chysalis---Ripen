package dev.chysalis.ripen.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A tree grown from a sapling (or bone meal) gets round trunks like generated ones. */
@Mixin(TreeGrower.class)
public abstract class TreeGrowerMixin {
    @Inject(method = "growTree", at = @At("RETURN"), require = 0)
    private void ripen$shapeGrown(ServerLevel level, ChunkGenerator generator, BlockPos pos, BlockState state, RandomSource random,
                                  CallbackInfoReturnable<Boolean> cir) {
        if (!Boolean.TRUE.equals(cir.getReturnValue())) return;
        try {
            dev.chysalis.ripen.gen.TreePass.shapeGrown(level, pos);
        } catch (Throwable t) {
            dev.chysalis.ripen.Ripen.LOG.warn("Ripen: could not shape the grown tree at {}", pos, t);
        }
    }
}
