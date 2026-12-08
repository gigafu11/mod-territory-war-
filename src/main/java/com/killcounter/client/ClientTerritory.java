package com.killcounter.client;

import com.killcounter.network.ProgressPacket;
import com.killcounter.network.TerritoryPacket;

import java.util.HashMap;
import java.util.Map;

/** Данные о территориях на стороне клиента (для карты). */
public class ClientTerritory {
    /** Чанк -> номер команды-владельца. */
    public static volatile Map<Long, Integer> owners = Map.of();
    /** Чанк -> номер команды, которой принадлежит база. */
    public static volatile Map<Long, Integer> bases = Map.of();
    /** Чанк -> {номер захватывающей команды, процент захвата}. */
    public static volatile Map<Long, int[]> progress = Map.of();

    public static int owner(long key) {
        Integer o = owners.get(key);
        return o == null ? -1 : o;
    }

    public static int count(int team) {
        int c = 0;
        for (int v : owners.values()) {
            if (v == team) c++;
        }
        return c;
    }

    public static void update(TerritoryPacket p) {
        Map<Long, Integer> o = new HashMap<>();
        for (int i = 0; i < p.keys().length; i++) {
            o.put(p.keys()[i], (int) p.owners()[i]);
        }
        Map<Long, Integer> b = new HashMap<>();
        for (int i = 0; i < p.baseKeys().length; i++) {
            b.put(p.baseKeys()[i], (int) p.baseTeams()[i]);
        }
        owners = o;
        bases = b;
    }

    public static void updateProgress(ProgressPacket p) {
        Map<Long, int[]> m = new HashMap<>();
        for (int i = 0; i < p.keys().length; i++) {
            m.put(p.keys()[i], new int[]{p.teams()[i], p.percents()[i]});
        }
        progress = m;
    }

    public static void clear() {
        owners = Map.of();
        bases = Map.of();
        progress = Map.of();
    }
}
