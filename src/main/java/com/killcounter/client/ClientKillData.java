package com.killcounter.client;

import com.killcounter.network.SyncPacket;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Данные таблицы на стороне клиента + времена вспышек (для анимации). */
public class ClientKillData {
    public static volatile List<SyncPacket.Entry> entries = List.of();
    public static volatile int[] teamKills = new int[]{0, 0};

    public static final Map<UUID, Long> flash = new HashMap<>();
    public static final long[] teamFlash = new long[2];

    private static final Map<UUID, Integer> lastKills = new HashMap<>();
    private static final int[] lastTeamKills = new int[]{-1, -1};

    public static void update(SyncPacket p) {
        long now = System.currentTimeMillis();

        for (SyncPacket.Entry e : p.entries()) {
            Integer old = lastKills.get(e.id());
            if (old != null && e.kills() > old) {
                flash.put(e.id(), now);
            }
            lastKills.put(e.id(), e.kills());
        }

        int[] tk = p.teamKills();
        for (int i = 0; i < 2 && i < tk.length; i++) {
            if (lastTeamKills[i] >= 0 && tk[i] > lastTeamKills[i]) {
                teamFlash[i] = now;
            }
            lastTeamKills[i] = tk[i];
        }

        entries = p.entries();
        teamKills = tk.length >= 2 ? tk : new int[]{0, 0};
    }

    public static void clear() {
        entries = List.of();
        teamKills = new int[]{0, 0};
        flash.clear();
        lastKills.clear();
        teamFlash[0] = 0;
        teamFlash[1] = 0;
        lastTeamKills[0] = -1;
        lastTeamKills[1] = -1;
    }
}
