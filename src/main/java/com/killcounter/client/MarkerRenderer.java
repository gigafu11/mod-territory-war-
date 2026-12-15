package com.killcounter.client;

import com.killcounter.client.ClientMarkers.Marker;
import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillTeam;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.DoubleToIntFunction;

/**
 * Единый рисовальщик меток для большой карты и миникарты.
 * Иконки BASE/POINT/CONTESTED берутся из ваших массивов TerritoryMapScreen (CASTLE, PIN, HOURGLASS),
 * остальные типы — их модификации (серая + красный крест, красная рамка, скрещённые клинки).
 * Символы: '#' цвет фракции, 'w' белый, 'o' тёмный.
 */
public final class MarkerRenderer {
    private static final int RED = 0xFFFF3A3A, GREY = 0xFF7C828C, ORANGE = 0xFFFF8A30, DARK = 0xFF101418;

    /** Проекция мира в экран: sx(worldX), sy(worldZ) и проверка «точка внутри карты». */
    public record Projector(DoubleToIntFunction sx, DoubleToIntFunction sy, BiPredicate<Integer, Integer> inside) {}

    private MarkerRenderer() {}

    public static void drawOnLargeMap(GuiGraphics g, Projector pr) {
        long now = System.currentTimeMillis();
        List<Marker> list = ClientMarkers.all();
        for (int pass = 0; pass < 2; pass++) {              // тревожные — поверх остальных
            for (Marker m : list) {
                boolean alert = m.type() == com.killcounter.data.MarkerType.BASE_ATTACKED
                        || m.type() == com.killcounter.data.MarkerType.COMBAT;
                if (alert != (pass == 1)) continue;
                int sx = pr.sx().applyAsInt(m.x()), sy = pr.sy().applyAsInt(m.z());
                if (pr.inside().test(sx, sy)) draw(g, m, sx, sy, 2, now, true);
            }
        }
    }

    public static void draw(GuiGraphics g, Marker m, int cx, int cy, int px, long now, boolean big) {
        KillTeam t = KillTeam.byId(m.team());
        int rgb = t == null ? 0xFFFFFFFF : 0xFF000000 | (t.color & 0xFFFFFF);
        boolean blink = (now / 350) % 2 == 0;
        switch (m.type()) {
            case BASE -> pixelIcon(g, TerritoryMapScreen.CASTLE, cx, cy, px, rgb);
            case POINT -> pixelIcon(g, TerritoryMapScreen.PIN, cx, cy, px, rgb);
            case BASE_LOST -> {
                pixelIcon(g, TerritoryMapScreen.CASTLE, cx, cy, px, GREY);
                cross(g, cx, cy, 3 * px, RED);
            }
            case BASE_ATTACKED -> {
                int hw = 4 * px + 2, hh = 3 * px + 2;
                g.renderOutline(cx - hw, cy - hh, hw * 2, hh * 2, blink ? RED : 0x66FF3A3A);
                pixelIcon(g, TerritoryMapScreen.CASTLE, cx, cy, px, blink ? RED : rgb);
                bar(g, cx, cy + hh + 2, 8 * px, m.value(), rgb);
            }
            case CONTESTED -> contested(g, m, t, rgb, cx, cy, px, big);
            case COMBAT -> {
                int a = m.value() <= 4 ? 0x80 : 0xFF;      // гаснет в последние секунды
                cross(g, cx, cy, 3 * px, (a << 24) | (blink ? 0xFF8A30 : 0xFFD34E));
            }
        }
    }

    private static void contested(GuiGraphics g, Marker m, KillTeam att, int rgb, int cx, int cy, int px, boolean big) {
        KillTeam own = KillTeam.byId(ClientTerritory.owner(ChunkKey.of(m.x() >> 4, m.z() >> 4)));
        int size = big ? 16 : 10;
        boolean flag = att != null && FlagTextures.drawCapture(g, cx - size / 2, cy - size / 2, size, own, att, m.value());
        int below;
        if (flag) {
            below = cy + size / 2 + 2;
        } else {
            pixelIcon(g, TerritoryMapScreen.HOURGLASS, cx, cy, px, rgb);
            below = cy + 3 * px + 2;
        }
        bar(g, cx, below, size, m.value(), rgb);
        if (big) {
            Minecraft mc = Minecraft.getInstance();
            g.drawCenteredString(mc.font, m.value() + "%", cx, below + 3, rgb);
        }
    }

    private static void bar(GuiGraphics g, int cx, int y, int w, int pct, int rgb) {
        int x0 = cx - w / 2;
        g.fill(x0 - 1, y - 1, x0 + w + 1, y + 3, 0xAA000000);
        g.fill(x0, y, x0 + w * Math.max(0, Math.min(100, pct)) / 100, y + 2, rgb);
    }

    private static void cross(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int i = -r; i <= r; i++) {
            g.fill(cx + i, cy + i, cx + i + 2, cy + i + 2, argb);
            g.fill(cx + i, cy - i, cx + i + 2, cy - i + 2, argb);
        }
    }

    static void pixelIcon(GuiGraphics g, String[] rows, int cx, int cy, int px, int rgb) {
        int w = 0;
        for (String r : rows) w = Math.max(w, r.length());
        int h = rows.length, x0 = cx - w * px / 2, y0 = cy - h * px / 2;
        g.fill(x0 - 1, y0 - 1, x0 + w * px + 1, y0 + h * px + 1, 0x70000000);
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                int col = switch (rows[r].charAt(c)) {
                    case '#' -> rgb;
                    case 'w' -> 0xFFFFFFFF;
                    case 'o' -> DARK;
                    default -> 0;
                };
                if (col != 0) g.fill(x0 + c * px, y0 + r * px, x0 + (c + 1) * px, y0 + (r + 1) * px, col);
            }
        }
    }
}
