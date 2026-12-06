package dev.chysalis.ripen.mixin;

import dev.chysalis.ripen.block.WoodBlock;
import net.minecraft.core.Direction;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chiseled tree wood counts as its log for every block tag check ({@code #logs}, {@code #<wood>_logs}, mods' own
 * tags): leaves don't decay next to it, cocoa holds on, tree feller mods fell it. Needed for mod logs, whose tags
 * Ripen can't know when it is built.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateTagsMixin {
    @Shadow
    public abstract Block getBlock();

    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("RETURN"), cancellable = true)
    private void ripen$woodIsItsLog(TagKey<Block> tag, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && getBlock() instanceof WoodBlock w && w.logState(Direction.Axis.Y).is(tag))
            cir.setReturnValue(true);
    }
}
