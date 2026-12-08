package com.killcounter.event;

import com.killcounter.KillCounterMod;
import com.killcounter.data.KillData;
import com.killcounter.data.KillTeam;
import com.killcounter.network.Network;
import com.killcounter.network.SyncPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = KillCounterMod.MODID)
public class ServerEvents {

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim)) return;
        MinecraftServer server = victim.getServer();
        if (server == null) return;

        KillData data = KillData.get(server);
        String victimName = victim.getGameProfile().getName();
        data.addDeath(victim.getUUID(), victimName);

        String killerName = "";
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != victim) {
            String name = killer.getGameProfile().getName();
            KillData.Stat ks = data.stat(killer.getUUID(), name);
            KillData.Stat vs = data.stat(victim.getUUID(), victimName);

            if (ks.team >= 0 && ks.team == vs.team) {
                // Убил своего — в счёт не идёт.
                killer.sendSystemMessage(Component.literal("Это игрок из твоей команды — убийство не засчитано.")
                        .withStyle(ChatFormatting.RED));
            } else {
                killerName = name;
                data.addKill(killer.getUUID(), name);
                if (ks.team >= 0) {
                    data.addTeamKill(ks.team);
                }

                int streak = ks.streak;
                if (streak == 3 || streak == 5 || (streak >= 10 && streak % 5 == 0)) {
                    KillTeam team = KillTeam.byId(ks.team);
                    ChatFormatting color = team != null ? team.format : ChatFormatting.GOLD;
                    server.getPlayerList().broadcastSystemMessage(
                            Component.literal(name).withStyle(color, ChatFormatting.BOLD)
                                    .append(Component.literal(" — серия убийств: " + streak)
                                            .withStyle(ChatFormatting.YELLOW)),
                            false);
                }
            }
        }
        broadcast(server, killerName);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;
        KillData.get(server).stat(player.getUUID(), player.getGameProfile().getName());
        broadcast(server, "");
    }

    /** Отправляет всем игрокам актуальный счёт команд и таблицу. */
    public static void broadcast(MinecraftServer server, String killer) {
        KillData data = KillData.get(server);

        List<SyncPacket.Entry> all = new ArrayList<>();
        for (Map.Entry<UUID, KillData.Stat> e : data.all().entrySet()) {
            KillData.Stat s = e.getValue();
            all.add(new SyncPacket.Entry(e.getKey(), s.name, s.kills, s.streak, s.team));
        }
        all.sort(Comparator.comparingInt(SyncPacket.Entry::kills).reversed()
                .thenComparing(SyncPacket.Entry::name, String.CASE_INSENSITIVE_ORDER));

        List<SyncPacket.Entry> list = all.size() > 40 ? new ArrayList<>(all.subList(0, 40)) : all;
        Network.CHANNEL.send(PacketDistributor.ALL.noArg(),
                new SyncPacket(list, data.teamKills().clone(), killer));
    }
}
