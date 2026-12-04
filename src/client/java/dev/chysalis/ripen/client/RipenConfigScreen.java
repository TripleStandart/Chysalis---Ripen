package dev.chysalis.ripen.client;

import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Mod Menu screen. Two pages: "Gameplay" (global, e.g. natural blocks drop full blocks) and "New worlds"
 * (world-generation defaults; each world keeps the settings it was created with, see the Ripen tab of
 * the Create World screen).
 */
public class RipenConfigScreen extends Screen {
    private final Screen parent;
    private int page; // 0 gameplay, 1 new worlds

    public RipenConfigScreen(Screen parent) {
        super(Component.translatable("ripen.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        RipenConfig cfg = RipenConfig.defaults();
        int x = width / 2, y = 52;
        Button gameplay = Button.builder(Component.translatable("ripen.config.page.gameplay"), b -> {
            page = 0;
            rebuildWidgets();
        }).bounds(x - 154, 24, 150, 20).build();
        Button worlds = Button.builder(Component.translatable("ripen.config.page.worlds"), b -> {
            page = 1;
            rebuildWidgets();
        }).bounds(x + 4, 24, 150, 20).build();
        gameplay.active = page != 0;
        worlds.active = page != 1;
        addRenderableWidget(gameplay);
        addRenderableWidget(worlds);
        List<Button> buttons = page == 0 ? SettingsButtons.gameplay(cfg, cfg::save) : SettingsButtons.worldGen(cfg, cfg::save);
        int i = 0;
        boolean two = buttons.size() > 5; // two columns when there are many
        for (Button b : buttons) {
            if (two) b.setPosition(x + (i % 2 == 0 ? -SettingsButtons.W - 4 : 4), y + (i / 2) * 24);
            else b.setPosition(x - SettingsButtons.W / 2, y + i * 24);
            addRenderableWidget(b);
            i++;
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(x - 100, height - 28, 200, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        String hint = Component.translatable(page == 0 ? "ripen.config.gameplay.hint" : "ripen.config.worlds.hint").getString();
        g.text(font, hint, width / 2 - font.width(hint) / 2, height - 44, 0xFFAAAAAA, true);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
