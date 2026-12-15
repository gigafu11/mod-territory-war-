package com.killcounter.client;

import com.killcounter.KillCounterMod;
import com.killcounter.data.KillTeam;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Флаги из ресурсов: assets/killcounter/textures/flags/<KillTeam.key>.png (64x64) и neutral.png.
 * Замена текстуры = подмена PNG (или ресурспак), код трогать не нужно.
 * Если PNG нет — draw()/drawCapture() возвращают false, и работает старая отрисовка TeamFlags.
 */
public final class FlagTextures {
    public static final int TEX = 64;
    public static final int POLE_W = 4;     // колонка древка в текстуре (x 0..3), одинакова у всех флагов
    public static final int CLOTH_TOP = 6;  // верх полотнища (y), нужен для анимации подъёма

    private static final ResourceLocation NEUTRAL = rl("neutral");
    private static final Map<ResourceLocation, Boolean> PRESENT = new HashMap<>();

    private FlagTextures() {}

    private static ResourceLocation rl(String name) {
        return new ResourceLocation(KillCounterMod.MODID, "textures/flags/" + name + ".png");
    }

    public static ResourceLocation location(KillTeam t) {
        return t == null ? NEUTRAL : rl(t.key);
    }

    public static boolean exists(ResourceLocation r) {
        return PRESENT.computeIfAbsent(r, k -> Minecraft.getInstance().getResourceManager().getResource(k).isPresent());
    }

    public static boolean available(KillTeam t) {
        return exists(location(t));
    }

    static void invalidate() {
        PRESENT.clear();
    }

    /** Статичный флаг владельца. Размер = высота места под флаг в TeamFlags (текстура квадратная). */
    public static boolean draw(GuiGraphics g, int x, int y, KillTeam team, int scale) {
        ResourceLocation r = location(team);
        if (!exists(r)) return false;
        int s = TeamFlags.footprintH(scale);
        if (s <= 0) return false;
        RenderSystem.enableBlend();
        g.blit(r, x, y, s, s, 0, 0, TEX, TEX, TEX, TEX);
        return true;
    }

    /**
     * Флаг точки во время захвата. 0..50%: флаг владельца опускается, 50..100%: флаг атакующего поднимается.
     * Если точка нейтральная (owner == null) — атакующий поднимается сразу на 0..100%.
     * Рисуется в квадрат size x size.
     */
    public static boolean drawCapture(GuiGraphics g, int x, int y, int size, KillTeam owner, KillTeam attacker, int percent) {
        ResourceLocation att = location(attacker);
        if (!exists(att)) return false;
        ResourceLocation own = exists(location(owner)) ? location(owner) : NEUTRAL;
        float p = Math.max(0, Math.min(100, percent)) / 100f;
        float lower, rise;
        if (owner == null) { lower = 1f; rise = p; }
        else { lower = Math.min(1f, p * 2f); rise = Math.max(0f, (p - 0.5f) * 2f); }

        float travel = size * (TEX - CLOTH_TOP) / (float) TEX;
        int pole = Math.max(1, Math.round(size * POLE_W / (float) TEX));

        RenderSystem.enableBlend();
        g.enableScissor(x + pole, y, x + size, y + size);
        if (owner != null || exists(NEUTRAL)) {
            g.blit(own, x, y + Math.round(lower * travel), size, size, 0, 0, TEX, TEX, TEX, TEX);
        }
        g.blit(att, x, y + Math.round((1f - rise) * travel), size, size, 0, 0, TEX, TEX, TEX, TEX);
        g.disableScissor();
        // древко неподвижно (в текстурах одинаковое)
        g.blit(rise > 0 || lower >= 1f ? att : own, x, y, pole, size, 0, 0, POLE_W, TEX, TEX, TEX);
        return true;
    }

    @Mod.EventBusSubscriber(modid = KillCounterMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void onReload(RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((ResourceManagerReloadListener) rm -> invalidate());
        }
    }
}
