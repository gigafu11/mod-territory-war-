package com.killcounter.event;

import com.killcounter.KillCounterMod;
import com.killcounter.data.ChunkKey;
import com.killcounter.data.KillData;
import com.killcounter.data.KillTeam;
import com.killcounter.data.TerritoryData;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /kills join legion|guard         — вступить в команду
 * /kills leave                     — выйти из команды
 * /kills assign <игрок> legion|guard — назначить игрока (операторы)
 * /kills top                       — счёт убийств и чанков в чате
 * /kills base set legion|guard     — поставить базу команды на чанк, где стоишь (операторы)
 * /kills base remove               — убрать базу с чанка, где стоишь (операторы)
 * /kills result                    — объявить итоги войны всем (операторы)
 * /kills reset                     — новый раунд: обнулить убийства и территории, базы остаются (операторы)
 */
@Mod.EventBusSubscriber(modid = KillCounterMod.MODID)
public class KillCommands {

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("kills");

        root.then(Commands.literal("top").executes(ctx -> top(ctx.getSource())));

        LiteralArgumentBuilder<CommandSourceStack> join = Commands.literal("join");
        for (KillTeam team : KillTeam.values()) {
            join.then(Commands.literal(team.key).executes(ctx ->
                    setTeam(ctx.getSource(), ctx.getSource().getPlayerOrException(), team)));
        }
        root.then(join);

        root.then(Commands.literal("leave").executes(ctx ->
                setTeam(ctx.getSource(), ctx.getSource().getPlayerOrException(), null)));

        LiteralArgumentBuilder<CommandSourceStack> assign = Commands.literal("assign")
                .requires(s -> s.hasPermission(2));
        for (KillTeam team : KillTeam.values()) {
            assign.then(Commands.argument("player", EntityArgument.player())
                    .then(Commands.literal(team.key).executes(ctx ->
                            setTeam(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), team))));
        }
        root.then(assign);

        LiteralArgumentBuilder<CommandSourceStack> base = Commands.literal("base")
                .requires(s -> s.hasPermission(2));
        LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set");
        for (KillTeam team : KillTeam.values()) {
            set.then(Commands.literal(team.key).executes(ctx -> setBase(ctx.getSource(), team)));
        }
        base.then(set);
        base.then(Commands.literal("remove").executes(ctx -> removeBase(ctx.getSource())));
        root.then(base);

        root.then(Commands.literal("result")
                .requires(s -> s.hasPermission(2))
                .executes(ctx -> result(ctx.getSource())));

        root.then(Commands.literal("reset")
                .requires(s -> s.hasPermission(2))
                .executes(ctx -> reset(ctx.getSource())));

        event.getDispatcher().register(root);
    }

    private static int setTeam(CommandSourceStack src, ServerPlayer player, KillTeam team) {
        KillData data = KillData.get(src.getServer());
        String name = player.getGameProfile().getName();
        data.setTeam(player.getUUID(), name, team == null ? -1 : team.ordinal());
        ServerEvents.broadcast(src.getServer(), "");

        Component msg;
        if (team == null) {
            msg = Component.literal(name + " вышел из команды").withStyle(ChatFormatting.GRAY);
        } else {
            msg = Component.literal(name + " вступил в команду ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(team.title).withStyle(team.format, ChatFormatting.BOLD));
        }
        src.getServer().getPlayerList().broadcastSystemMessage(msg, false);
        return 1;
    }

    private static int setBase(CommandSourceStack src, KillTeam team) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (!p.level().dimension().equals(Level.OVERWORLD)) {
            src.sendFailure(Component.literal("Базы можно ставить только в Overworld."));
            return 0;
        }
        int cx = p.blockPosition().getX() >> 4;
        int cz = p.blockPosition().getZ() >> 4;
        TerritoryData.get(src.getServer()).setBase(ChunkKey.of(cx, cz), team.ordinal());
        TerritoryEvents.sendAll(src.getServer());
        TerritoryEvents.sendProgress(src.getServer());
        src.sendSuccess(() -> Component.literal("База «" + team.title + "» стоит на чанке [" + cx + ", " + cz + "]"), true);
        return 1;
    }

    private static int removeBase(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        int cx = p.blockPosition().getX() >> 4;
        int cz = p.blockPosition().getZ() >> 4;
        boolean removed = TerritoryData.get(src.getServer()).removeBase(ChunkKey.of(cx, cz));
        if (!removed) {
            src.sendFailure(Component.literal("На этом чанке нет базы."));
            return 0;
        }
        TerritoryEvents.sendAll(src.getServer());
        src.sendSuccess(() -> Component.literal("База с чанка [" + cx + ", " + cz + "] убрана (чанк остался за владельцем)."), true);
        return 1;
    }

    private static Component chunksLine(TerritoryData td) {
        KillTeam g = KillTeam.GUARD;
        KillTeam l = KillTeam.LEGION;
        return Component.literal("Чанки: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(g.title + " " + td.count(g.ordinal())).withStyle(g.format, ChatFormatting.BOLD))
                .append(Component.literal("  :  ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(td.count(l.ordinal()) + " " + l.title).withStyle(l.format, ChatFormatting.BOLD));
    }

    private static int top(CommandSourceStack src) {
        KillData data = KillData.get(src.getServer());
        TerritoryData td = TerritoryData.get(src.getServer());
        int[] tk = data.teamKills();
        KillTeam a = KillTeam.values()[0];
        KillTeam b = KillTeam.values()[1];

        Component score = Component.literal(a.title + " " + tk[0]).withStyle(a.format, ChatFormatting.BOLD)
                .append(Component.literal("  :  ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(tk[1] + " " + b.title).withStyle(b.format, ChatFormatting.BOLD));
        src.sendSuccess(() -> score, false);

        Component chunks = chunksLine(td);
        src.sendSuccess(() -> chunks, false);

        List<Map.Entry<UUID, KillData.Stat>> list = new ArrayList<>(data.all().entrySet());
        list.sort(Comparator.comparingInt((Map.Entry<UUID, KillData.Stat> e) -> e.getValue().kills).reversed());

        int rank = 1;
        for (Map.Entry<UUID, KillData.Stat> e : list) {
            KillData.Stat s = e.getValue();
            KillTeam t = KillTeam.byId(s.team);
            ChatFormatting color = t != null ? t.format : ChatFormatting.GRAY;
            String line = rank + ". " + s.name + " — " + s.kills + " (смертей: " + s.deaths + ")";
            src.sendSuccess(() -> Component.literal(line).withStyle(color), false);
            rank++;
        }
        return 1;
    }

    private static int result(CommandSourceStack src) {
        TerritoryData td = TerritoryData.get(src.getServer());
        int guard = td.count(KillTeam.GUARD.ordinal());
        int legion = td.count(KillTeam.LEGION.ordinal());

        src.getServer().getPlayerList().broadcastSystemMessage(
                Component.literal("— ИТОГИ ВОЙНЫ ЗА ТЕРРИТОРИИ —").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        src.getServer().getPlayerList().broadcastSystemMessage(chunksLine(td), false);

        Component verdict;
        if (guard == legion) {
            verdict = Component.literal("Ничья: чанков поровну.").withStyle(ChatFormatting.YELLOW);
        } else {
            KillTeam w = guard > legion ? KillTeam.GUARD : KillTeam.LEGION;
            verdict = Component.literal("Побеждает ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(w.title).withStyle(w.format, ChatFormatting.BOLD))
                    .append(Component.literal("!").withStyle(ChatFormatting.YELLOW));
        }
        src.getServer().getPlayerList().broadcastSystemMessage(verdict, false);
        return 1;
    }

    private static int reset(CommandSourceStack src) {
        KillData.get(src.getServer()).reset();
        TerritoryData.get(src.getServer()).reset();
        ServerEvents.broadcast(src.getServer(), "");
        TerritoryEvents.sendAll(src.getServer());
        TerritoryEvents.sendProgress(src.getServer());
        src.sendSuccess(() -> Component.literal("Новый раунд: убийства и территории обнулены, команды и базы остались."), true);
        return 1;
    }
}
