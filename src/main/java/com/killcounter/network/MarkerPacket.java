package com.killcounter.network;

import com.killcounter.client.ClientMarkers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Метки команды. Сервер шлёт только игрокам этой команды и только при изменении набора. */
public record MarkerPacket(byte[] types, byte[] teams, int[] xs, int[] zs, byte[] values) {

    public static void encode(MarkerPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.types.length);
        for (int i = 0; i < p.types.length; i++) {
            buf.writeByte(p.types[i]);
            buf.writeByte(p.teams[i]);
            buf.writeInt(p.xs[i]);
            buf.writeInt(p.zs[i]);
            buf.writeByte(p.values[i]);
        }
    }

    public static MarkerPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        byte[] t = new byte[n], tm = new byte[n], v = new byte[n];
        int[] x = new int[n], z = new int[n];
        for (int i = 0; i < n; i++) {
            t[i] = buf.readByte();
            tm[i] = buf.readByte();
            x[i] = buf.readInt();
            z[i] = buf.readInt();
            v[i] = buf.readByte();
        }
        return new MarkerPacket(t, tm, x, z, v);
    }

    public static void handle(MarkerPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientMarkers.update(p)));
        c.setPacketHandled(true);
    }
}
