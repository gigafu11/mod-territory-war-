package com.killcounter.client;

import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillTeam;
import com.killcounter.network.SyncPacket;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

/**
 * Стратегическая карта Territory War (клавиша M).
 * Показывает рельеф вокруг тебя, чанки команд, границы, базы, идущий захват,
 * себя и своих союзников. Север сверху.
 */
public class TerritoryMapScreen extends Screen {

    /** Радиус обзора в чанках: видно (2*R+1) x (2*R+1) чанков. */
    private static final int R = 10;
    private static final int N = R * 2 + 1;
    /** Пикселей текстуры на чанк (2 блока на пиксель). */
    private static final int PX = 8;
    private static final int TEX = N * PX;
    private static final int PANEL_W = 124;
    private static final long REFRESH_MS = 1000L;

    private static final int NEUTRAL_RGB = 0x808890;
    private static final int YELLOW = 0xFFFFE27A;

    private DynamicTexture texture;
    private ResourceLocation textureId;
    private long lastBuild;
    private int lastCx = Integer.MIN_VALUE;
    private int lastCz = Integer.MIN_VALUE;

    public TerritoryMapScreen() {
        super(Component.literal("Territory War"));
    }

    @Override
    protected void init() {
        if (texture == null) {
            texture = new DynamicTexture(TEX, TEX, false);
            textureId = Minecraft.getInstance().getTextureManager().register("killcounter_map", texture);
            lastCx = Integer.MIN_VALUE;
        }
    }

    @Override
    public void removed() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(textureId);
            texture = null;
            textureId = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (MapKeys.TOGGLE.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        ClientLevel level = mc.level;
        if (me == null || level == null || texture == null) return;

        int cs = Math.max(5, Math.min(14, Math.min((height - 56) / N, (width - PANEL_W - 24) / N)));
        int size = N * cs;
        int totalW = size + 8 + PANEL_W;
        int x0 = (width - totalW) / 2;
        int y0 = (height - size) / 2 + 6;

        int pcx = me.blockPosition().getX() >> 4;
        int pcz = me.blockPosition().getZ() >> 4;
        long now = System.currentTimeMillis();
        if (pcx != lastCx || pcz != lastCz || now - lastBuild > REFRESH_MS) {
            rebuild(level, pcx, pcz);
            lastCx = pcx;
            lastCz = pcz;
            lastBuild = now;
        }

        boolean overworld = level.dimension().equals(Level.OVERWORLD);

        // Рамка и заголовок.
        g.fill(x0 - 4, y0 - 18, x0 + totalW + 4, y0 + size + 4, 0xE6101018);
        g.fill(x0 - 4, y0 - 18, x0 + totalW + 4, y0 - 17, 0xFFFFC83C);
        g.drawString(font, "TERRITORY WAR", x0, y0 - 13, 0xFFFFE9A8, true);
        String north = "север сверху";
        g.drawString(font, north, x0 + size - font.width(north), y0 - 13, 0xFF8A8F98, true);

        // Рельеф.
        g.blit(textureId, x0, y0, size, size, 0f, 0f, TEX, TEX, TEX, TEX);

        // Сетка чанков.
        for (int i = 1; i < N; i++) {
            g.fill(x0 + i * cs, y0, x0 + i * cs + 1, y0 + size, 0x18FFFFFF);
            g.fill(x0, y0 + i * cs, x0 + size, y0 + i * cs + 1, 0x18FFFFFF);
        }

        if (overworld) {
            drawTerritories(g, x0, y0, cs, pcx, pcz);
            drawBases(g, x0, y0, cs, pcx, pcz);
        } else {
            String notice = "Территории работают только в Overworld";
            g.fill(x0, y0 + size / 2 - 8, x0 + size, y0 + size / 2 + 8, 0xCC000000);
            g.drawString(font, notice, x0 + (size - font.width(notice)) / 2, y0 + size / 2 - 4, 0xFFFFE27A, true);
        }

        drawPlayers(g, level, me, x0, y0, cs, pcx, pcz);
        drawPanel(g, x0 + size + 8, y0, size, me);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTerritories(GuiGraphics g, int x0, int y0, int cs, int pcx, int pcz) {
        int bw = cs >= 9 ? 2 : 1;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int cx = pcx - R + i;
                int cz = pcz - R + j;
                long key = ChunkKey.of(cx, cz);
                int rx = x0 + i * cs;
                int rz = y0 + j * cs;

                int owner = ClientTerritory.owner(key);
                KillTeam t = KillTeam.byId(owner);
                if (t == null) {
                    // Нейтральная территория — серым.
                    g.fill(rx, rz, rx + cs, rz + cs, (0x55 << 24) | NEUTRAL_RGB);
                } else {
                    g.fill(rx, rz, rx + cs, rz + cs, (0x70 << 24) | t.color);
                    // Граница команды: рисуем сторону, у которой сосед принадлежит другим.
                    int line = 0xFF000000 | t.color;
                    if (ClientTerritory.owner(ChunkKey.of(cx, cz - 1)) != owner) {
                        g.fill(rx, rz, rx + cs, rz + bw, line);
                    }
                    if (ClientTerritory.owner(ChunkKey.of(cx, cz + 1)) != owner) {
                        g.fill(rx, rz + cs - bw, rx + cs, rz + cs, line);
                    }
                    if (ClientTerritory.owner(ChunkKey.of(cx - 1, cz)) != owner) {
                        g.fill(rx, rz, rx + bw, rz + cs, line);
                    }
                    if (ClientTerritory.owner(ChunkKey.of(cx + 1, cz)) != owner) {
                        g.fill(rx + cs - bw, rz, rx + cs, rz + cs, line);
                    }
                }

                // Идущий захват: заливка снизу вверх и жёлтая рамка.
                int[] pr = ClientTerritory.progress.get(key);
                if (pr != null) {
                    KillTeam pt = KillTeam.byId(pr[0]);
                    if (pt != null) {
                        int hh = Math.max(1, cs * pr[1] / 100);
                        g.fill(rx, rz + cs - hh, rx + cs, rz + cs, (0xB0 << 24) | pt.color);
                    }
                    g.fill(rx, rz, rx + cs, rz + 1, YELLOW);
                    g.fill(rx, rz + cs - 1, rx + cs, rz + cs, YELLOW);
                    g.fill(rx, rz, rx + 1, rz + cs, YELLOW);
                    g.fill(rx + cs - 1, rz, rx + cs, rz + cs, YELLOW);
                }
            }
        }
    }

    private void drawBases(GuiGraphics g, int x0, int y0, int cs, int pcx, int pcz) {
        for (Map.Entry<Long, Integer> e : ClientTerritory.bases.entrySet()) {
            long key = e.getKey();
            int i = ChunkKey.x(key) - (pcx - R);
            int j = ChunkKey.z(key) - (pcz - R);
            if (i < 0 || i >= N || j < 0 || j >= N) continue;

            KillTeam bt = KillTeam.byId(e.getValue());
            // База активна, пока чанк принадлежит её команде; иначе она нейтральная (серая).
            boolean active = bt != null && ClientTerritory.owner(key) == e.getValue();
            int rgb = active ? bt.color : 0x9AA0A8;

            int cx = x0 + i * cs + cs / 2;
            int cy = y0 + j * cs + cs / 2;
            marker(g, cx, cy, Math.max(2, cs / 4), rgb);
            g.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
        }
    }

    private void drawPlayers(GuiGraphics g, ClientLevel level, LocalPlayer me, int x0, int y0, int cs,
                             int pcx, int pcz) {
        double centerX = pcx * 16 + 8.0;
        double centerZ = pcz * 16 + 8.0;
        int size = N * cs;
        int mid = R * cs + cs / 2;

        // Союзники.
        int myTeam = teamOf(me.getUUID());
        KillTeam mt = KillTeam.byId(myTeam);
        if (mt != null) {
            for (AbstractClientPlayer p : level.players()) {
                if (p == me) continue;
                if (teamOf(p.getUUID()) != myTeam) continue;
                int sx = x0 + mid + (int) Math.round((p.getX() - centerX) * cs / 16.0);
                int sy = y0 + mid + (int) Math.round((p.getZ() - centerZ) * cs / 16.0);
                if (sx < x0 + 2 || sx > x0 + size - 3 || sy < y0 + 2 || sy > y0 + size - 3) continue;
                marker(g, sx, sy, 2, mt.color);
            }
        }

        // Ты.
        int mx = x0 + mid + (int) Math.round((me.getX() - centerX) * cs / 16.0);
        int my = y0 + mid + (int) Math.round((me.getZ() - centerZ) * cs / 16.0);
        marker(g, mx, my, 2, 0xFFFFFF);
        double rad = Math.toRadians(me.getYRot());
        int tx = mx + (int) Math.round(-Math.sin(rad) * 6);
        int ty = my + (int) Math.round(Math.cos(rad) * 6);
        g.fill(tx - 1, ty - 1, tx + 1, ty + 1, YELLOW);
    }

    private void drawPanel(GuiGraphics g, int px, int y0, int size, LocalPlayer me) {
        g.fill(px, y0, px + PANEL_W, y0 + size, 0xCC14141E);
        int tx = px + 7;
        int ty = y0 + 7;

        g.drawString(font, "Чанки", tx, ty, 0xFFFFE9A8, true);
        ty += 12;
        ty = scoreRow(g, tx, ty, KillTeam.GUARD);
        ty = scoreRow(g, tx, ty, KillTeam.LEGION);

        int guard = ClientTerritory.count(KillTeam.GUARD.ordinal());
        int legion = ClientTerritory.count(KillTeam.LEGION.ordinal());
        ty += 3;
        if (guard == legion) {
            g.drawString(font, "Пока ничья", tx, ty, 0xFFB8BCC6, true);
        } else {
            KillTeam lead = guard > legion ? KillTeam.GUARD : KillTeam.LEGION;
            g.drawString(font, "Лидирует: " + lead.title, tx, ty, 0xFF000000 | lead.color, true);
        }
        ty += 16;

        g.fill(px + 6, ty - 5, px + PANEL_W - 6, ty - 4, 0x33FFFFFF);
        g.drawString(font, "Обозначения", tx, ty, 0xFFFFE9A8, true);
        ty += 12;

        legendRow(g, tx, ty, 0xFF000000 | KillTeam.GUARD.color, KillTeam.GUARD.title);
        ty += 11;
        legendRow(g, tx, ty, 0xFF000000 | KillTeam.LEGION.color, KillTeam.LEGION.title);
        ty += 11;
        legendRow(g, tx, ty, 0xFF000000 | NEUTRAL_RGB, "Нейтральные");
        ty += 11;

        // Захват.
        g.fill(tx, ty, tx + 8, ty + 8, YELLOW);
        g.fill(tx + 1, ty + 1, tx + 7, ty + 7, 0xFF202028);
        g.fill(tx + 1, ty + 4, tx + 7, ty + 7, 0xFFB0B0B0);
        g.drawString(font, "Захват", tx + 12, ty, 0xFFE6E8EC, true);
        ty += 11;

        // База.
        g.fill(tx, ty, tx + 8, ty + 8, 0xFF000000);
        g.fill(tx + 1, ty + 1, tx + 7, ty + 7, 0xFFC8CCD4);
        g.fill(tx + 3, ty + 3, tx + 5, ty + 5, 0xFFFFFFFF);
        g.drawString(font, "База", tx + 12, ty, 0xFFE6E8EC, true);
        ty += 11;

        legendRow(g, tx, ty, 0xFFFFFFFF, "Ты");
        ty += 11;
        KillTeam mt = KillTeam.byId(teamOf(me.getUUID()));
        legendRow(g, tx, ty, mt != null ? 0xFF000000 | mt.color : 0xFF808890, "Союзник");
        ty += 16;

        g.drawString(font, "Захват: 2 минуты", tx, ty, 0xFF8A8F98, true);
        ty += 10;
        g.drawString(font, "Только соседние", tx, ty, 0xFF8A8F98, true);
        ty += 10;
        g.drawString(font, "с вашей землёй", tx, ty, 0xFF8A8F98, true);

        g.drawString(font, "M — закрыть", tx, y0 + size - 14, 0xFF8A8F98, true);
    }

    private int scoreRow(GuiGraphics g, int x, int y, KillTeam t) {
        legendRow(g, x, y, 0xFF000000 | t.color, t.title + ": " + ClientTerritory.count(t.ordinal()));
        return y + 11;
    }

    private void legendRow(GuiGraphics g, int x, int y, int argb, String text) {
        g.fill(x, y, x + 8, y + 8, 0xFF000000);
        g.fill(x + 1, y + 1, x + 7, y + 7, argb);
        g.drawString(font, text, x + 12, y, 0xFFE6E8EC, true);
    }

    private static void marker(GuiGraphics g, int cx, int cy, int half, int rgb) {
        g.fill(cx - half - 1, cy - half - 1, cx + half + 2, cy + half + 2, 0xFF000000);
        g.fill(cx - half, cy - half, cx + half + 1, cy + half + 1, 0xFF000000 | rgb);
    }

    private static int teamOf(UUID id) {
        for (SyncPacket.Entry e : ClientKillData.entries) {
            if (e.id().equals(id)) return e.team();
        }
        return -1;
    }

    /** Перерисовывает рельеф: цвет верхнего блока каждые 2 блока, с лёгкой подсветкой склонов. */
    private void rebuild(ClientLevel level, int pcx, int pcz) {
        NativeImage img = texture.getPixels();
        if (img == null) return;

        ChunkAccess[][] chunks = new ChunkAccess[N][N];
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                chunks[i][j] = level.getChunkSource().getChunk(pcx - R + i, pcz - R + j, ChunkStatus.FULL, false);
            }
        }

        int step = 16 / PX;
        int baseX = (pcx - R) * 16;
        int baseZ = (pcz - R) * 16;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] prevY = new int[TEX];
        Arrays.fill(prevY, Integer.MIN_VALUE);

        for (int py = 0; py < TEX; py++) {
            for (int px = 0; px < TEX; px++) {
                int wx = baseX + px * step;
                int wz = baseZ + py * step;
                ChunkAccess ca = chunks[px / PX][py / PX];

                int abgr = 0xFF1C140F; // тёмный цвет для незагруженных участков
                int topY = Integer.MIN_VALUE;

                if (ca != null) {
                    int y = ca.getHeight(Heightmap.Types.WORLD_SURFACE, wx & 15, wz & 15);
                    pos.set(wx, y, wz);
                    BlockState state = ca.getBlockState(pos);
                    if (state.isAir()) {
                        y--;
                        pos.set(wx, y, wz);
                        state = ca.getBlockState(pos);
                    }
                    if (y >= ca.getMinBuildHeight() && !state.isAir()) {
                        MapColor color = state.getMapColor(ca, pos);
                        int rgb = color.col;
                        if (rgb != 0) {
                            double shade = 1.0;
                            if (prevY[px] != Integer.MIN_VALUE) {
                                int d = y - prevY[px];
                                shade = d > 0 ? 1.15 : (d < 0 ? 0.8 : 1.0);
                            }
                            int r = Math.min(255, (int) (((rgb >> 16) & 255) * shade));
                            int gr = Math.min(255, (int) (((rgb >> 8) & 255) * shade));
                            int b = Math.min(255, (int) ((rgb & 255) * shade));
                            abgr = 0xFF000000 | (b << 16) | (gr << 8) | r;
                        }
                        topY = y;
                    }
                }

                prevY[px] = topY;
                img.setPixelRGBA(px, py, abgr);
            }
        }
        texture.upload();
    }
}
