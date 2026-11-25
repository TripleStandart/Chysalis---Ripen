package dev.chysalis.ripen.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.chysalis.ripen.client.RipenWorldTab;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the "Ripen" tab after Game / World / More, and hands its settings to the new world. */
@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin {
    @Unique
    private RipenWorldTab ripen$tab;

    @WrapOperation(method = "init", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/tabs/MenuTabBar$Builder;build()Lnet/minecraft/client/gui/components/tabs/MenuTabBar;"))
    private MenuTabBar ripen$addTab(MenuTabBar.Builder builder, Operation<MenuTabBar> original) {
        if (ripen$tab == null) ripen$tab = new RipenWorldTab(); // keep choices when the screen re-inits
        builder.addTab(ripen$tab);
        return original.call(builder);
    }

    @Inject(method = "onCreate", at = @At("HEAD"))
    private void ripen$onCreate(CallbackInfo ci) {
        if (ripen$tab != null) RipenConfig.pendingNewWorld = ripen$tab.settings.copy();
    }
}
