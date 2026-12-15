package com.killcounter.event;

import com.killcounter.KillCounterMod;
import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillData;
import com.killcounter.data.KillTeam;
import com.killcounter.data.MarkerType;
import com.killcounter.data.TerritoryData;
import com.killcounter.network.MarkerPacket;
import com.killcounter.network.Network;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.*;

/**
 * Серверная часть меток + оповещения «База атакована» / «База потеряна».
 * Данные берутся из TerritoryData (allBases / owners / progress), своих копий не хранит,
 * кроме коротких снимков для определения переходов состояний.
 * Скан раз в секунду (или раньше по событию, но не чаще раза в 10 тиков); пакет уходит игроку только при изменении.
 */
@Mod.EventBusSubscriber(modid = KillCounterMod.MODID)
public final class TeamMarkers {
    private static final int SCAN_TICKS = 20;
    private static final int MIN_EVENT_GAP = 10;
    private static final int MAX_POINTS = 120;        // фронтовых чанков на команду
    private static final int MAX_COMBAT = 40;
    private static final int COMBAT_TTL = 400;        // 20 секунд
    private static final double COMBAT_MERGE = 24.0;
    private static final long ALERT_COOLDOWN = 600;   // 30 секунд на одну базу

    private record Mk(MarkerType type, int team, int x, int z, int value) {}
    private record Combat(int team, int x, int z, long until) {}

    private static final List<Combat> COMBAT = new ArrayList<>();
    private static Set<Long> alive = new HashSet<>();
    private static Set<Long> attacked = new HashSet<>();
    private static final Map<Long, Long> LAST_ALERT = new HashMap<>();
    private static final Map<Integer, Long> LAST_BASE = new HashMap<>();
    private static final Map<UUID, Integer> PLAYER_HASH = new HashMap<>();
    private static boolean first = true;
    private static boolean dirty;
    private static long lastScan;

    private TeamMarkers() {}

    /** Последняя известная живая база команды (чанк) — для запасного респавна. */
    public static Long lastBase(int team) {
        return LAST_BASE.get(team);
    }

    public static void requestScan() {
        dirty = true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long tick = server.getTickCount();
        boolean periodic = tick % SCAN_TICKS == 0;
        if (!periodic && !(dirty && tick - lastScan >= MIN_EVENT_GAP)) return;
        dirty = false;
        lastScan = tick;
        scan(server, tick);
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer victim)) return;
        Entity src = e.getSource().getEntity();
        if (!(src instanceof ServerPlayer attacker) || attacker == victim) return;
        if (victim.level().dimension() != Level.OVERWORLD) return;
        KillData kd = KillData.get(victim.getServer());
        int vt = TerritoryEvents.teamOf(kd, victim);
        int at = TerritoryEvents.teamOf(kd, attacker);
        if (vt < 0 || at < 0 || vt == at) return;
        long until = victim.getServer().getTickCount() + COMBAT_TTL;
        addCombat(vt, victim.getBlockX(), victim.getBlockZ(), until);
        addCombat(at, victim.getBlockX(), victim.getBlockZ(), until);
        dirty = true;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        PLAYER_HASH.remove(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        COMBAT.clear(); alive = new HashSet<>(); attacked = new HashSet<>();
        LAST_ALERT.clear(); LAST_BASE.clear(); PLAYER_HASH.clear();
        first = true; dirty = false; lastScan = 0;
    }

    private static void addCombat(int team, int x, int z, long until) {
        for (int i = 0; i < COMBAT.size(); i++) {
            Combat c = COMBAT.get(i);
            if (c.team == team && Math.hypot(c.x - x, c.z - z) < COMBAT_MERGE) {
                COMBAT.set(i, new Combat(team, x, z, until));
                return;
            }
        }
        if (COMBAT.size() < MAX_COMBAT) COMBAT.add(new Combat(team, x, z, until));
    }

    private static void scan(MinecraftServer server, long tick) {
        TerritoryData td = TerritoryData.get(server);
        KillData kd = KillData.get(server);
        int n = KillTeam.values().length;
        Map<Long, Integer> bases = td.allBases();
        Map<Long, TerritoryData.Progress> prog = td.progress();

        List<List<Mk>> per = new ArrayList<>();
        for (int i = 0; i < n; i++) per.add(new ArrayList<>());

        // 1. Базы: стоит / атакована / потеряна
        Set<Long> aliveNow = new HashSet<>();
        Set<Long> attackedNow = new HashSet<>();
        for (Map.Entry<Long, Integer> b : bases.entrySet()) {
            long key = b.getKey();
            int team = b.getValue();
            if (team < 0 || team >= n) continue;
            boolean standing = td.owner(key) == team;
            TerritoryData.Progress pr = prog.get(key);
            boolean hit = standing && pr != null && pr.team != team;
            int x = ChunkKey.x(key) * 16 + 8, z = ChunkKey.z(key) * 16 + 8;

            if (standing) {
                aliveNow.add(key);
                LAST_BASE.put(team, key);
                if (hit) {
                    attackedNow.add(key);
                    per.get(team).add(new Mk(MarkerType.BASE_ATTACKED, team, x, z, TerritoryEvents.percent(pr)));
                } else {
                    per.get(team).add(new Mk(MarkerType.BASE, team, x, z, 0));
                }
            } else {
                per.get(team).add(new Mk(MarkerType.BASE_LOST, team, x, z, 0));
            }

            if (!first) {
                if (alive.contains(key) && !standing) {
                    alert(server, kd, team, "База потеряна!", x, z, 0xFF5555);
                }
                if (hit && !attacked.contains(key)) {
                    Long last = LAST_ALERT.get(key);
                    if (last == null || tick - last >= ALERT_COOLDOWN) {
                        LAST_ALERT.put(key, tick);
                        alert(server, kd, team, "База атакована!", x, z, 0xFFAA00);
                    }
                }
            }
        }
        alive = aliveNow;
        attacked = attackedNow;
        first = false;

        // 2. Фронтовые чанки команды (граница территории) — «захваченные точки»
        //    Остальные чанки уже рисуются заливкой по ClientTerritory.owners.
        int[] counts = new int[n];
        for (Map.Entry<Long, Integer> en : td.owners().entrySet()) {
            int t = en.getValue();
            long key = en.getKey();
            if (t < 0 || t >= n || counts[t] >= MAX_POINTS) continue;
            if (bases.containsKey(key) || prog.containsKey(key)) continue;
            int cx = ChunkKey.x(key), cz = ChunkKey.z(key);
            if (td.owner(ChunkKey.of(cx + 1, cz)) == t && td.owner(ChunkKey.of(cx - 1, cz)) == t
                    && td.owner(ChunkKey.of(cx, cz + 1)) == t && td.owner(ChunkKey.of(cx, cz - 1)) == t) continue;
            per.get(t).add(new Mk(MarkerType.POINT, t, cx * 16 + 8, cz * 16 + 8, 0));
            counts[t]++;
        }

        // 3. Захват: видят атакующий и (если это не база, уже показанная как BASE_ATTACKED) владелец
        for (Map.Entry<Long, TerritoryData.Progress> en : prog.entrySet()) {
            long key = en.getKey();
            TerritoryData.Progress pr = en.getValue();
            if (pr.team < 0 || pr.team >= n) continue;
            int x = ChunkKey.x(key) * 16 + 8, z = ChunkKey.z(key) * 16 + 8;
            Mk m = new Mk(MarkerType.CONTESTED, pr.team, x, z, TerritoryEvents.percent(pr));
            per.get(pr.team).add(m);
            int owner = td.owner(key);
            Integer baseTeam = bases.get(key);
            boolean coveredByBaseAlert = baseTeam != null && baseTeam == owner;
            if (owner >= 0 && owner < n && owner != pr.team && !coveredByBaseAlert) per.get(owner).add(m);
        }

        // 4. Места боя
        COMBAT.removeIf(c -> c.until <= tick);
        for (Combat c : COMBAT) {
            if (c.team < 0 || c.team >= n) continue;
            per.get(c.team).add(new Mk(MarkerType.COMBAT, c.team, c.x, c.z, (int) Math.min(100, (c.until - tick) / 20)));
        }

        // 5. Рассылка только своей команде, только при изменении
        MarkerPacket[] packets = new MarkerPacket[n];
        for (int t = 0; t < n; t++) packets[t] = toPacket(per.get(t));
        MarkerPacket empty = toPacket(List.of());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            int t = TerritoryEvents.teamOf(kd, p);
            MarkerPacket pk = t >= 0 && t < n ? packets[t] : empty;
            int h = hash(pk);
            Integer prev = PLAYER_HASH.put(p.getUUID(), h);
            if (prev == null || prev != h) {
                Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pk);
            }
        }
    }

    private static MarkerPacket toPacket(List<Mk> list) {
        int n = Math.min(list.size(), 255);
        byte[] t = new byte[n], tm = new byte[n], v = new byte[n];
        int[] x = new int[n], z = new int[n];
        for (int i = 0; i < n; i++) {
            Mk m = list.get(i);
            t[i] = (byte) m.type.ordinal();
            tm[i] = (byte) m.team;
            x[i] = m.x;
            z[i] = m.z;
            v[i] = (byte) Math.max(0, Math.min(100, m.value));
        }
        return new MarkerPacket(t, tm, x, z, v);
    }

    private static int hash(MarkerPacket p) {
        int h = Arrays.hashCode(p.types());
        h = 31 * h + Arrays.hashCode(p.teams());
        h = 31 * h + Arrays.hashCode(p.xs());
        h = 31 * h + Arrays.hashCode(p.zs());
        h = 31 * h + Arrays.hashCode(p.values());
        return h;
    }

    private static void alert(MinecraftServer server, KillData kd, int team, String text, int x, int z, int rgb) {
        Component c = Component.literal(text + " [" + x + ", " + z + "]")
                .withStyle(Style.EMPTY.withColor(rgb).withBold(true));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (TerritoryEvents.teamOf(kd, p) != team) continue;
            p.displayClientMessage(c, true);
            p.sendSystemMessage(c);
            p.playNotifySound(SoundEvents.ANVIL_LAND, SoundSource.MASTER, 0.7f, 0.6f);
        }
    }
}
