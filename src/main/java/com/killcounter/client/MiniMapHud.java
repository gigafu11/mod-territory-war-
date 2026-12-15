package com.killcounter.client;

import com.killcounter.KillCounterMod;
import com.killcounter.client.ClientMarkers.Marker;
import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillTeam;
import com.killcounter.data.MarkerType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Миникарта (в jar 4.0.0 её не было): север сверху, центр на игроке.
 * Заливка чанков — из ClientTerritory.owner (те же данные, что у большой карты),
 * метки — из ClientMarkers через общий MarkerRenderer.
 */
public final class MiniMapHud {
    private static final int SIZE = 112;
    private static final int MARGIN = 6;
    private static final double PX_PER_BLOCK = 0.5;   // 112 px = 224 блока

    private MiniMapHud() {}

    static void render(ForgeGui gui, GuiGraphics g, float pt, int sw, int sh) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.options.renderDebug) return;
        if (mc.level.dimension() != Level.OVERWORLD || mc.screen instanceof TerritoryMapScreen) return;

        int x0 = sw - SIZE - MARGIN, y0 = sh - SIZE - MARGIN - 24; // справа снизу, над хотбаром-зоной
        int half = SIZE / 2, cx = x0 + half, cy = y0 + half;
        double px = mc.player.getX(), pz = mc.player.getZ();
        long now = System.currentTimeMillis();

        g.fill(x0, y0, x0 + SIZE, y0 + SIZE, 0xB0101418);
        g.enableScissor(x0, y0, x0 + SIZE, y0 + SIZE);

        int span = (int) Math.ceil(half / PX_PER_BLOCK / 16.0) + 1;
        int pcx = Math.floorDiv((int) Math.floor(px), 16), pcz = Math.floorDiv((int) Math.floor(pz), 16);
        for (int dx = -span; dx <= span; dx++) {
            for (int dz = -span; dz <= span; dz++) {
                KillTeam t = KillTeam.byId(ClientTerritory.owner(ChunkKey.of(pcx + dx, pcz + dz)));
                if (t == null) continue;
                int sx = cx + (int) Math.round(((pcx + dx) * 16 - px) * PX_PER_BLOCK);
                int sy = cy + (int) Math.round(((pcz + dz) * 16 - pz) * PX_PER_BLOCK);
                int s = (int) Math.round(16 * PX_PER_BLOCK);
                g.fill(sx, sy, sx + s, sy + s, 0x70000000 | (t.color & 0xFFFFFF));
            }
        }

        double edge = half - 6;
        for (int pass = 0; pass < 2; pass++) {
            for (Marker m : ClientMarkers.all()) {
                boolean alert = m.type() == MarkerType.BASE_ATTACKED || m.type() == MarkerType.COMBAT;
                if (alert != (pass == 1)) continue;
                double dx = (m.x() - px) * PX_PER_BLOCK, dz = (m.z() - pz) * PX_PER_BLOCK;
                boolean out = Math.abs(dx) > edge || Math.abs(dz) > edge;
                if (out) {
                    // за краем рисуем только базы и тревоги — прижатыми к рамке
                    if (m.type() == MarkerType.POINT || m.type() == MarkerType.CONTESTED) continue;
                    double k = edge / Math.max(Math.abs(dx), Math.abs(dz));
                    dx *= k; dz *= k;
                }
                MarkerRenderer.draw(g, m, cx + (int) dx, cy + (int) dz, 1, now, false);
            }
        }

        // игрок и направление взгляда
        double yaw = Math.toRadians(mc.player.getYRot());
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFFFFF);
        g.fill(cx + (int) Math.round(-Math.sin(yaw) * 5), cy + (int) Math.round(Math.cos(yaw) * 5),
                cx + (int) Math.round(-Math.sin(yaw) * 5) + 1, cy + (int) Math.round(Math.cos(yaw) * 5) + 1, 0xFFFFFFFF);
        g.disableScissor();

        g.renderOutline(x0 - 1, y0 - 1, SIZE + 2, SIZE + 2, 0xFF000000);
        g.drawString(mc.font, "N", cx - 2, y0 + 2, 0xFFFFFFFF, true);
    }

    @Mod.EventBusSubscriber(modid = KillCounterMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void onRegisterOverlays(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("team_minimap", MiniMapHud::render);
        }
    }

    @Mod.EventBusSubscriber(modid = KillCounterMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBus {
        @SubscribeEvent
        public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
            ClientMarkers.clear();
        }
    }
}
