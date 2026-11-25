package dev.chysalis.ripen.client;

import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** The "Ripen" tab of the Create World screen: world-generation settings of the new world. */
public final class RipenWorldTab implements Tab {
    private final GridLayout layout = new GridLayout().rowSpacing(4).columnSpacing(8);
    /** Settings for the world being created (a copy of the defaults until the world is created). */
    public final RipenConfig settings = RipenConfig.defaults().copy();

    public RipenWorldTab() {
        int i = 0;
        for (Button b : SettingsButtons.worldGen(settings, () -> {})) {
            layout.addChild(b, i / 2, i % 2);
            i++;
        }
    }

    @Override
    public Component getTabTitle() {
        return Component.translatable("ripen.tab");
    }

    @Override
    public Component getTabExtraNarration() {
        return Component.empty();
    }

    @Override
    public void visitChildren(Consumer<AbstractWidget> consumer) {
        layout.visitWidgets(consumer);
    }

    @Override
    public void doLayout(ScreenRectangle rect) {
        layout.arrangeElements();
        FrameLayout.alignInRectangle(layout, rect, 0.5f, 0.16666667f);
    }

    @Override
    public Layout getLayout() {
        return layout;
    }
}
