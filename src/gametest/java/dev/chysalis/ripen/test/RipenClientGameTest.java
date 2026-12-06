package dev.chysalis.ripen.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * Screenshots: (1) a hand-built test hill of several materials ripened with /ripen area, close up;
 * (2) naturally generated terrain around spawn, which went through the real world-gen hook.
 */
public class RipenClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        // the Ripen tab of the Create World screen
        context.runOnClient(mc -> net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, () -> {}));
        context.waitTicks(20);
        context.runOnClient(mc -> {
            for (var child : java.util.List.copyOf(mc.gui.screen().children()))
                if (child instanceof net.minecraft.client.gui.components.tabs.TabNavigationBar bar)
                    bar.selectTab(bar.getTabs().size() - 1, false); // the Ripen tab is last
        });
        context.waitTicks(10);
        context.takeScreenshot("ripen_create_world_tab");
        context.runOnClient(mc -> mc.gui.setScreen(null));
        context.waitTicks(5);

        try (TestSingleplayerContext sp = context.worldBuilder().create()) {
            TestServerContext s = sp.getServer();
            s.runCommand("gamemode creative @a");
            s.runCommand("time set 6000");
            s.runCommand("weather clear");

            // natural terrain first (spawn area was generated with Ripen's world-gen pass)
            s.runCommand("tp @p ~ ~12 ~ 30 35");
            context.waitTicks(240);
            context.takeScreenshot("ripen_natural_spawn");

            // test hill high in the sky so nothing natural is in the way
            s.runCommand("fill 0 200 0 24 200 24 minecraft:dirt");
            s.runCommand("fill 0 201 0 24 220 24 minecraft:air");
            s.runCommand("fill 0 201 0 24 201 24 minecraft:grass_block");
            s.runCommand("fill 4 202 4 20 202 20 minecraft:grass_block");
            s.runCommand("fill 8 203 8 16 203 16 minecraft:sand");
            s.runCommand("fill 11 204 11 13 204 13 minecraft:stone");
            s.runCommand("setblock 6 202 12 minecraft:air"); // a notch for inner corners
            s.runCommand("ripen area 2");
            s.runCommand("tp @p -5 207 -5 -45 30");
            context.waitTicks(100);
            context.takeScreenshot("ripen_test_hill");
            s.runCommand("tp @p 2.5 204 2.5 -45 40");
            context.waitTicks(60);
            context.takeScreenshot("ripen_test_hill_corner");

            // natural grass sides: 1-block terraces (left) and a 7-high wall of grass blocks (right), vanilla blocks,
            // north of the area "/ripen area" reshaped (it covered chunks -2..2 around spawn)
            int z0 = -64;
            s.runCommand("tp @p 8 210 " + (z0 - 8) + " 0 20");
            context.waitTicks(60);
            s.runCommand("fill -2 200 " + (z0 - 2) + " 18 220 " + (z0 + 18) + " minecraft:air");
            s.runCommand("fill -2 200 " + (z0 - 2) + " 18 200 " + (z0 + 18) + " minecraft:dirt");
            for (int k = 0; k < 6; k++) {
                s.runCommand("fill 0 201 " + (z0 + 2 * k) + " 7 " + (201 + k) + " " + (z0 + 16) + " minecraft:dirt");
                s.runCommand("fill 0 " + (201 + k) + " " + (z0 + 2 * k) + " 7 " + (201 + k) + " " + (z0 + 16) + " minecraft:grass_block");
            }
            s.runCommand("fill 10 201 " + (z0 + 4) + " 16 207 " + (z0 + 16) + " minecraft:grass_block");
            s.runCommand("fill 7 204 " + (z0 - 8) + " 9 204 " + (z0 - 6) + " minecraft:glass"); // stand here (no flying)
            s.runCommand("tp @p 8.5 205 " + (z0 - 7) + " 0 15");
            context.waitTicks(160);
            context.takeScreenshot("ripen_grass_sides");

            // a pond (0.5.0): a sand bed with a mound and seagrass under two blocks of water, shaped and water-logged
            s.runCommand("effect give @p minecraft:night_vision 999 0 true");
            int px = 48;
            s.runCommand("tp @p " + (px + 8) + " 210 8");
            context.waitTicks(60);
            s.runCommand("fill " + px + " 196 0 " + (px + 16) + " 215 16 minecraft:air");
            s.runCommand("fill " + px + " 197 0 " + (px + 16) + " 199 16 minecraft:sand");
            s.runCommand("fill " + px + " 200 0 " + (px + 16) + " 201 16 minecraft:glass");
            s.runCommand("fill " + (px + 1) + " 200 1 " + (px + 15) + " 201 15 minecraft:water");
            s.runCommand("fill " + (px + 5) + " 200 5 " + (px + 10) + " 200 10 minecraft:sand");
            s.runCommand("fill " + (px + 7) + " 201 7 " + (px + 8) + " 201 8 minecraft:sand");
            s.runCommand("setblock " + (px + 4) + " 200 7 minecraft:seagrass");
            s.runCommand("setblock " + (px + 11) + " 200 9 minecraft:seagrass");
            s.runCommand("execute at @p run ripen area 1"); // the server console sits at the origin
            s.runCommand("fill " + (px - 3) + " 203 -3 " + (px - 1) + " 203 -1 minecraft:glass");
            s.runCommand("tp @p " + (px - 1.5) + " 204 " + (-1.5) + " -45 30");
            context.waitTicks(100);
            context.takeScreenshot("ripen_pond");
            s.runCommand("tp @p " + (px + 2.5) + " 200.3 2.5 -45 12"); // under water, towards the mound
            context.waitTicks(60);
            context.takeScreenshot("ripen_pond_underwater");

            // a cave (0.5.0): a room inside solid stone with a stepped floor, rounded floor edges and rough roof
            int cx = 96;
            s.runCommand("tp @p " + (cx + 8) + " 215 8");
            context.waitTicks(60);
            s.runCommand("fill " + cx + " 190 0 " + (cx + 16) + " 212 16 minecraft:stone");
            s.runCommand("fill " + cx + " 213 0 " + (cx + 16) + " 220 16 minecraft:air");
            s.runCommand("fill " + (cx + 2) + " 196 2 " + (cx + 14) + " 202 14 minecraft:air");
            s.runCommand("fill " + (cx + 2) + " 196 2 " + (cx + 7) + " 196 14 minecraft:stone");
            s.runCommand("fill " + (cx + 2) + " 197 2 " + (cx + 4) + " 197 14 minecraft:andesite");
            s.runCommand("fill " + (cx + 9) + " 202 2 " + (cx + 14) + " 202 7 minecraft:stone");
            s.runCommand("execute at @p run ripen area 1"); // the server console sits at the origin
            s.runCommand("tp @p " + (cx + 13.5) + " 197 " + 13.5 + " 135 5");
            context.waitTicks(100);
            context.takeScreenshot("ripen_cave");

            // tree gallery (0.5.3): one of each vanilla tree type, chiseled wood + round crowns + rounded leaves
            int tx = 160;
            String[] types = {"oak", "fancy_oak", "birch", "spruce", "pine", "jungle_tree", "acacia", "dark_oak", "cherry", "pale_oak", "mangrove"};
            int len = types.length * 10 + 10;
            s.runCommand("tp @p " + (tx + 8) + " 230 8");
            context.waitTicks(40);
            for (int x = tx; x < tx + len; x += 16) {
                int x1 = Math.min(tx + len, x + 15);
                s.runCommand("fill " + x + " 196 -20 " + x1 + " 240 20 minecraft:air");
                s.runCommand("fill " + x + " 197 -20 " + x1 + " 199 20 minecraft:dirt");
                s.runCommand("fill " + x + " 200 -20 " + x1 + " 200 20 minecraft:grass_block");
            }
            for (int i = 0; i < types.length; i++) {
                int gx = tx + 8 + i * 10;
                s.runCommand("tp @p " + gx + " 230 6");
                context.waitTicks(10);
                s.runCommand("place feature minecraft:" + types[i] + " " + gx + " 201 6");
            }
            for (int x = tx + 8; x < tx + len + 16; x += 32) {
                s.runCommand("tp @p " + x + " 230 6");
                context.waitTicks(30);
                s.runCommand("execute at @p run ripen area 1");
            }
            int mid = tx + len / 2;
            s.runCommand("fill " + (mid - 1) + " 211 -57 " + (mid + 1) + " 211 -55 minecraft:glass");
            s.runCommand("tp @p " + (mid + 0.5) + " 212 " + (-55.5) + " 0 6");
            context.waitTicks(120);
            context.takeScreenshot("ripen_tree_gallery");
            for (int half = 0; half < 2; half++) {
                int hx = tx + 8 + (half == 0 ? 2 : 8) * 10;
                s.runCommand("fill " + (hx - 1) + " 204 -21 " + (hx + 1) + " 204 -19 minecraft:glass");
                s.runCommand("tp @p " + (hx + 0.5) + " 205 " + (-19.5) + " 0 4");
                context.waitTicks(80);
                context.takeScreenshot("ripen_trees_" + (half == 0 ? "left" : "right"));
            }
            // close look at a crown and a trunk
            s.runCommand("fill " + (tx + 6) + " 204 1 " + (tx + 8) + " 204 3 minecraft:glass");
            s.runCommand("tp @p " + (tx + 7.5) + " 205 2.5 0 15");
            context.waitTicks(60);
            context.takeScreenshot("ripen_tree_close");
            s.runCommand("fill " + (tx + 30) + " 205 0 " + (tx + 34) + " 205 2 minecraft:glass");
            s.runCommand("tp @p " + (tx + 32.5) + " 206 1.5 0 30");
            context.waitTicks(60);
            context.takeScreenshot("ripen_tree_spruce_close");
        }
    }
}
