package com.killcounter.network;

import com.killcounter.client.ClientTerritory;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Пакет сервер -> клиент: кому принадлежат чанки и где стоят базы. */
public record TerritoryPacket(long[] keys, byte[] owners, long[] baseKeys, byte[] baseTeams) {

    public static void encode(TerritoryPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.keys().length);
        for (int i = 0; i < p.keys().length; i++) {
            buf.writeLong(p.keys()[i]);
            buf.writeByte(p.owners()[i]);
        }
        buf.writeVarInt(p.baseKeys().length);
        for (int i = 0; i < p.baseKeys().length; i++) {
            buf.writeLong(p.baseKeys()[i]);
            buf.writeByte(p.baseTeams()[i]);
        }
    }

    public static TerritoryPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        long[] keys = new long[n];
        byte[] owners = new byte[n];
        for (int i = 0; i < n; i++) {
            keys[i] = buf.readLong();
            owners[i] = buf.readByte();
        }
        int m = buf.readVarInt();
        long[] baseKeys = new long[m];
        byte[] baseTeams = new byte[m];
        for (int i = 0; i < m; i++) {
            baseKeys[i] = buf.readLong();
            baseTeams[i] = buf.readByte();
        }
        return new TerritoryPacket(keys, owners, baseKeys, baseTeams);
    }

    public static void handle(TerritoryPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientTerritory.update(p)));
        ctx.get().setPacketHandled(true);
    }
}
