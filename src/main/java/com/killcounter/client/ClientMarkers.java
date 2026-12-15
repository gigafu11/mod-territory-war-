package com.killcounter.client;

import com.killcounter.data.MarkerType;
import com.killcounter.network.MarkerPacket;

import java.util.ArrayList;
import java.util.List;

/** Клиентское хранилище меток (по аналогии с ClientTerritory). Содержит только то, что прислал сервер для вашей команды. */
public final class ClientMarkers {
    public record Marker(MarkerType type, int team, int x, int z, int value) {}

    private static volatile List<Marker> markers = List.of();

    private ClientMarkers() {}

    public static List<Marker> all() {
        return markers;
    }

    public static void update(MarkerPacket p) {
        List<Marker> out = new ArrayList<>(p.types().length);
        for (int i = 0; i < p.types().length; i++) {
            MarkerType t = MarkerType.byId(p.types()[i]);
            if (t != null) out.add(new Marker(t, p.teams()[i], p.xs()[i], p.zs()[i], p.values()[i] & 0xFF));
        }
        markers = List.copyOf(out);
    }

    public static void clear() {
        markers = List.of();
    }
}
