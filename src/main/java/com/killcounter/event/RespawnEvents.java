package com.killcounter.event;

import com.killcounter.KillCounterMod;
import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillData;
import com.killcounter.data.KillTeam;
import com.killcounter.data.TerritoryData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/**
 * Респавн по команде:
 * 1) база стоит -> на базе;
 * 2) база захвачена -> случайный безопасный захваченный чанк (не в захвате, нет врагов в SAFE_RADIUS,
 *    приоритет у самых удалённых от врага);
 * 3) безопасных нет -> запасная точка: у бывшей базы, иначе край карты.
 * Использует TerritoryData (allBases/owners/progress/owner) и TeamMarkers.lastBase — без своих копий данных.
 */
@Mod.EventBusSubscriber(modid = KillCounterMod.MODID)
public final class RespawnEvents {
    public static final double SAFE_RADIUS = 30.0;
    private static final int TRIES_PER_CHUNK = 12;
    private static final int BORDER_LIMIT = 20000; // огромный бордер = «края карты» нет

    private RespawnEvents() {}

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.isEndConquered()) return;
        MinecraftServer server = p.getServer();
        if (server == null) return;
        KillData kd = KillData.get(server);
        int team = TerritoryEvents.teamOf(kd, p);
        if (team < 0) return;

        ServerLevel level = server.overworld();
        TerritoryData td = TerritoryData.get(server);
        Vec3 here = p.position();

        // 1. Стоящая база
        Long base = nearestAliveBase(td, team, here);
        if (base != null) {
            if (chunkOf(here) == base) return; // уже на базе (ваша точка возрождения внутри неё)
            Vec3 s = spotInChunk(level, base, List.of(), false);
            if (s != null) { tp(p, level, s); return; }
        }

        List<Vec3> enemies = enemies(server, kd, p, team);

        // 2. Безопасные захваченные чанки
        record Cand(long key, double dist) {}
        List<Cand> cands = new ArrayList<>();
        Map<Long, TerritoryData.Progress> prog = td.progress();
        for (Map.Entry<Long, Integer> en : td.owners().entrySet()) {
            if (en.getValue() != team) continue;
            long key = en.getKey();
            if (prog.containsKey(key)) continue;
            double d = nearestEnemy(enemies, ChunkKey.x(key) * 16 + 8, ChunkKey.z(key) * 16 + 8);
            if (d < SAFE_RADIUS) continue;
            cands.add(new Cand(key, d));
        }
        if (!cands.isEmpty()) {
            cands.sort((a, b) -> Double.compare(b.dist, a.dist));
            int top = Math.max(3, cands.size() / 4); // самые дальние от врага, среди них — случайный
            List<Cand> pool = new ArrayList<>(cands.subList(0, Math.min(top, cands.size())));
            Collections.shuffle(pool);
            for (Cand c : pool) {
                Vec3 s = spotInChunk(level, c.key, enemies, true);
                if (s != null) { tp(p, level, s); return; }
            }
        }

        // 3. Запасная точка
        Vec3 fb = null;
        Long old = TeamMarkers.lastBase(team);
        if (old != null) fb = spotInChunk(level, old, enemies, false);
        if (fb == null) fb = borderSpot(level, team);
        if (fb != null) {
            tp(p, level, fb);
            p.displayClientMessage(Component.literal("Безопасных секторов нет — запасная точка возрождения"), true);
        }
    }

    // ---- поиск ----

    private static Long nearestAliveBase(TerritoryData td, int team, Vec3 from) {
        Long best = null;
        double bd = Double.MAX_VALUE;
        for (Map.Entry<Long, Integer> b : td.allBases().entrySet()) {
            long key = b.getKey();
            if (b.getValue() != team || td.owner(key) != team) continue;
            double d = Math.hypot(ChunkKey.x(key) * 16 + 8 - from.x, ChunkKey.z(key) * 16 + 8 - from.z);
            if (d < bd) { bd = d; best = key; }
        }
        return best;
    }

    private static long chunkOf(Vec3 v) {
        return ChunkKey.of(((int) Math.floor(v.x)) >> 4, ((int) Math.floor(v.z)) >> 4);
    }

    private static List<Vec3> enemies(MinecraftServer server, KillData kd, ServerPlayer self, int team) {
        List<Vec3> out = new ArrayList<>();
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (o == self || !o.isAlive() || o.isSpectator() || o.level().dimension() != Level.OVERWORLD) continue;
            int t = TerritoryEvents.teamOf(kd, o);
            if (t >= 0 && t != team) out.add(o.position());
        }
        return out;
    }

    private static double nearestEnemy(List<Vec3> enemies, double x, double z) {
        double best = Double.MAX_VALUE;
        for (Vec3 e : enemies) best = Math.min(best, Math.hypot(e.x - x, e.z - z));
        return best;
    }

    /** Случайная безопасная точка внутри чанка; при requireSafe — ещё и вне SAFE_RADIUS от врагов. */
    private static Vec3 spotInChunk(ServerLevel level, long key, List<Vec3> enemies, boolean requireSafe) {
        RandomSource rnd = level.getRandom();
        int bx = ChunkKey.x(key) * 16, bz = ChunkKey.z(key) * 16;
        for (int i = 0; i < TRIES_PER_CHUNK; i++) {
            Vec3 s = standable(level, bx + rnd.nextInt(16), bz + rnd.nextInt(16));
            if (s == null) continue;
            if (requireSafe && nearestEnemy(enemies, s.x, s.z) < SAFE_RADIUS) continue;
            return s;
        }
        return null;
    }

    private static Vec3 standable(ServerLevel level, int x, int z) {
        if (!level.getWorldBorder().isWithinBounds(x, z)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() + 1) return null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y - 1, z);
        BlockState floor = level.getBlockState(pos);
        if (!floor.blocksMotion() || !floor.getFluidState().isEmpty()
                || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS)
                || floor.is(BlockTags.FIRE) || floor.is(BlockTags.CAMPFIRES)) return null;
        for (int dy = 0; dy < 2; dy++) {
            pos.setY(y + dy);
            BlockState s = level.getBlockState(pos);
            if (!s.getCollisionShape(level, pos).isEmpty() || !s.getFluidState().isEmpty() || s.is(BlockTags.FIRE)) return null;
        }
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    private static Vec3 borderSpot(ServerLevel level, int team) {
        WorldBorder wb = level.getWorldBorder();
        double cx, cz;
        if (wb.getSize() > BORDER_LIMIT) {
            BlockPos sp = level.getSharedSpawnPos();
            cx = sp.getX(); cz = sp.getZ();
        } else {
            // Рубеж — «восточный» союз, Эгида — «западный»
            cx = team == KillTeam.PACT.ordinal() ? wb.getMaxX() - 8 : wb.getMinX() + 8;
            cz = wb.getCenterZ();
        }
        RandomSource rnd = level.getRandom();
        for (int i = 0; i < 40; i++) {
            Vec3 s = standable(level, (int) cx + rnd.nextInt(49) - 24, (int) cz + rnd.nextInt(49) - 24);
            if (s != null) return s;
        }
        return null;
    }

    private static void tp(ServerPlayer p, ServerLevel level, Vec3 s) {
        p.teleportTo(level, s.x, s.y, s.z, p.getYRot(), 0f);
    }
}
