package com.killcounter.network;

import com.killcounter.KillCounterMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class Network {
    private static final String PROTOCOL = "2";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(KillCounterMod.MODID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        CHANNEL.registerMessage(0, SyncPacket.class,
                SyncPacket::encode, SyncPacket::decode, SyncPacket::handle);
        CHANNEL.registerMessage(1, TerritoryPacket.class,
                TerritoryPacket::encode, TerritoryPacket::decode, TerritoryPacket::handle);
        CHANNEL.registerMessage(2, ProgressPacket.class,
                ProgressPacket::encode, ProgressPacket::decode, ProgressPacket::handle);
    }
}
