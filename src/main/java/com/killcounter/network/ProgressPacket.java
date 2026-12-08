package com.killcounter.network;

import com.killcounter.client.ClientTerritory;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Пакет сервер -> клиент: какие чанки сейчас захватываются, кем и на сколько процентов. */
public record ProgressPacket(long[] keys, byte[] teams, byte[] percents) {

    public static void encode(ProgressPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.keys().length);
        for (int i = 0; i < p.keys().length; i++) {
            buf.writeLong(p.keys()[i]);
            buf.writeByte(p.teams()[i]);
            buf.writeByte(p.percents()[i]);
        }
    }

    public static ProgressPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        long[] keys = new long[n];
        byte[] teams = new byte[n];
        byte[] percents = new byte[n];
        for (int i = 0; i < n; i++) {
            keys[i] = buf.readLong();
            teams[i] = buf.readByte();
            percents[i] = buf.readByte();
        }
        return new ProgressPacket(keys, teams, percents);
    }

    public static void handle(ProgressPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientTerritory.updateProgress(p)));
        ctx.get().setPacketHandled(true);
    }
}
