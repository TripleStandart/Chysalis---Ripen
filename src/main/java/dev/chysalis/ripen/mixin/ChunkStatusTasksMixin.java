package dev.chysalis.ripen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.chysalis.ripen.gen.RipenPass;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * The two hooks into vanilla's chunk pipeline. Nothing in the generation itself is replaced: whatever
 * chunk generator, biome source or feature set is active (vanilla or any mod) runs untouched.
 */
@Mixin(ChunkStatusTasks.class)
public abstract class ChunkStatusTasksMixin {

    /** FEATURES step: after all features and structures of the chunk, note where structures stand. */
    @WrapOperation(method = "generateFeatures", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;applyBiomeDecoration(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V"))
    private static void ripen$afterFeatures(ChunkGenerator generator, WorldGenLevel region, ChunkAccess chunk,
                                            StructureManager structures, Operation<Void> original) {
        original.call(generator, region, chunk, structures);
        RipenPass.recordGuards(region, chunk, structures);
    }

    /** LIGHT step: all neighbours have their features now, so the chunk's blocks are final. Ripen it. */
    @Inject(method = "light", at = @At("HEAD"))
    private static void ripen$beforeLight(WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> cache,
                                          ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        RipenPass.ripenGenerated(context.level(), cache, chunk);
    }
}
