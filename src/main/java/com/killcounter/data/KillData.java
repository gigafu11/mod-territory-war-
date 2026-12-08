package com.killcounter.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Статистика убийств и командный счёт, хранится в папке мира и переживает перезапуск сервера. */
public class KillData extends SavedData {
    private static final String NAME = "killcounter_data";

    public static class Stat {
        public String name = "";
        public int kills;
        public int deaths;
        public int streak;
        /** Номер команды (индекс в KillTeam) или -1, если игрок не в команде. */
        public int team = -1;
    }

    private final Map<UUID, Stat> stats = new LinkedHashMap<>();
    private final int[] teamKills = new int[KillTeam.values().length];

    public static KillData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(KillData::load, KillData::new, NAME);
    }

    public Map<UUID, Stat> all() {
        return stats;
    }

    public int[] teamKills() {
        return teamKills;
    }

    public Stat stat(UUID id, String name) {
        Stat s = stats.get(id);
        if (s == null) {
            s = new Stat();
            stats.put(id, s);
            setDirty();
        }
        if (!name.isEmpty() && !name.equals(s.name)) {
            s.name = name;
            setDirty();
        }
        return s;
    }

    public void setTeam(UUID id, String name, int team) {
        stat(id, name).team = team;
        setDirty();
    }

    public void addKill(UUID id, String name) {
        Stat s = stat(id, name);
        s.kills++;
        s.streak++;
        setDirty();
    }

    public void addTeamKill(int team) {
        if (team >= 0 && team < teamKills.length) {
            teamKills[team]++;
            setDirty();
        }
    }

    public void addDeath(UUID id, String name) {
        Stat s = stat(id, name);
        s.deaths++;
        s.streak = 0;
        setDirty();
    }

    /** Сбрасывает счёт, но оставляет игроков в их командах. */
    public void reset() {
        for (Stat s : stats.values()) {
            s.kills = 0;
            s.deaths = 0;
            s.streak = 0;
        }
        java.util.Arrays.fill(teamKills, 0);
        setDirty();
    }

    public static KillData load(CompoundTag tag) {
        KillData data = new KillData();
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            Stat s = new Stat();
            s.name = t.getString("name");
            s.kills = t.getInt("kills");
            s.deaths = t.getInt("deaths");
            s.streak = t.getInt("streak");
            s.team = t.contains("team") ? t.getInt("team") : -1;
            data.stats.put(t.getUUID("id"), s);
        }
        int[] saved = tag.getIntArray("teamKills");
        if (saved.length == data.teamKills.length) {
            System.arraycopy(saved, 0, data.teamKills, 0, saved.length);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Stat> e : stats.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", e.getKey());
            t.putString("name", e.getValue().name);
            t.putInt("kills", e.getValue().kills);
            t.putInt("deaths", e.getValue().deaths);
            t.putInt("streak", e.getValue().streak);
            t.putInt("team", e.getValue().team);
            list.add(t);
        }
        tag.put("players", list);
        tag.putIntArray("teamKills", teamKills);
        return tag;
    }
}
