package dev.chysalis.ripen.mixin;

import dev.chysalis.ripen.block.WoodBlock;
import net.minecraft.core.Direction;
import net.minecraft.core.TypedInstance;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chiseled tree wood counts as its log for every block tag check ({@code #logs}, {@code #<wood>_logs}, mods' own
 * tags): leaves don't decay next to it, cocoa holds on, tree feller mods fell it. Needed for mod logs, whose tags
 * Ripen can't know when it is built (vanilla wood is also tagged by data). Optional: if it doesn't apply, Ripen leaves
 * mod logs whose wood doesn't count as a log alone ({@code TreePass}).
 */
@Mixin(TypedInstance.class)
public interface BlockStateTagsMixin {
    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void ripen$woodIsItsLog(TagKey<?> tag, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || !((Object) this instanceof BlockBehaviour.BlockStateBase st)) return;
        if (st.getBlock() instanceof WoodBlock w) {
            @SuppressWarnings("unchecked")
            TagKey<net.minecraft.world.level.block.Block> t = (TagKey<net.minecraft.world.level.block.Block>) tag;
            if (w.logState(Direction.Axis.Y).is(t)) cir.setReturnValue(true);
        }
    }
}
