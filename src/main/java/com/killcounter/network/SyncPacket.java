package com.killcounter.network;

import com.killcounter.client.ClientKillData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Пакет сервер -> клиент: счёт команд и таблица игроков. */
public record SyncPacket(List<Entry> entries, int[] teamKills, String lastKiller) {

    public record Entry(UUID id, String name, int kills, int streak, int team) {
    }

    public static void encode(SyncPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.lastKiller(), 32);
        buf.writeVarInt(p.teamKills().length);
        for (int k : p.teamKills()) {
            buf.writeVarInt(k);
        }
        buf.writeVarInt(p.entries().size());
        for (Entry e : p.entries()) {
            buf.writeUUID(e.id());
            buf.writeUtf(e.name(), 32);
            buf.writeVarInt(e.kills());
            buf.writeVarInt(e.streak());
            buf.writeByte(e.team());
        }
    }

    public static SyncPacket decode(FriendlyByteBuf buf) {
        String killer = buf.readUtf(32);
        int teams = buf.readVarInt();
        int[] teamKills = new int[teams];
        for (int i = 0; i < teams; i++) {
            teamKills[i] = buf.readVarInt();
        }
        int n = buf.readVarInt();
        List<Entry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Entry(buf.readUUID(), buf.readUtf(32), buf.readVarInt(), buf.readVarInt(), buf.readByte()));
        }
        return new SyncPacket(list, teamKills, killer);
    }

    public static void handle(SyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientKillData.update(p)));
        ctx.get().setPacketHandled(true);
    }
}
