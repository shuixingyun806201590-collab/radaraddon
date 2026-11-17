package com.yourname.radaraddon.crew;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P1 card 3.1 / 3.4: who owns which crew members, and when each player last recruited. New SavedData
 * {@code radaraddon_crew} on the overworld; an old world without it = nobody has crew. A UUID leaves when its crew member dies
 * or is dismissed. The roster never creates an entity (TK-018 #4): it only lets a loaded crew member stay. Top-level.
 */
public final class CrewRoster extends SavedData {
    public static final String NAME = "radaraddon_crew";

    private final Map<UUID, Set<UUID>> crew = new HashMap<>();
    private final Map<UUID, Long> lastRecruit = new HashMap<>();
    private final Map<UUID, Integer> serial = new HashMap<>();

    public static CrewRoster get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CrewRoster::load, CrewRoster::new, NAME);
    }

    public static CrewRoster load(CompoundTag tag) {
        CrewRoster r = new CrewRoster();
        ListTag players = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag p = players.getCompound(i);
            if (!p.hasUUID("uuid")) continue;
            UUID id = p.getUUID("uuid");
            Set<UUID> set = new LinkedHashSet<>();
            ListTag c = p.getList("crew", Tag.TAG_INT_ARRAY);
            for (int j = 0; j < c.size(); j++) set.add(NbtUtils.loadUUID(c.get(j)));
            r.crew.put(id, set);
            r.lastRecruit.put(id, p.getLong("last"));
            r.serial.put(id, p.getInt("serial"));
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag players = new ListTag();
        Set<UUID> ids = new LinkedHashSet<>(crew.keySet());
        ids.addAll(lastRecruit.keySet());
        for (UUID id : ids) {
            CompoundTag p = new CompoundTag();
            p.putUUID("uuid", id);
            ListTag c = new ListTag();
            for (UUID u : crew.getOrDefault(id, Set.of())) c.add(NbtUtils.createUUID(u));
            p.put("crew", c);
            p.putLong("last", lastRecruit.getOrDefault(id, 0L));
            p.putInt("serial", serial.getOrDefault(id, 0));
            players.add(p);
        }
        tag.put("players", players);
        return tag;
    }

    public List<UUID> crewOf(UUID player) {
        return new ArrayList<>(crew.getOrDefault(player, Set.of()));
    }

    public int count(UUID player) {
        return crew.getOrDefault(player, Set.of()).size();
    }

    public long lastRecruit(UUID player) {
        return lastRecruit.getOrDefault(player, 0L);
    }

    public boolean has(UUID player, UUID member) {
        return crew.getOrDefault(player, Set.of()).contains(member);
    }

    /** Registers a new crew member; returns its serial number (1, 2, ...) for its name. */
    public int add(UUID player, UUID member, long now) {
        crew.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(member);
        lastRecruit.put(player, now);
        int n = serial.getOrDefault(player, 0) + 1;
        serial.put(player, n);
        setDirty();
        return n;
    }

    public boolean remove(UUID player, UUID member) {
        Set<UUID> s = crew.get(player);
        boolean r = s != null && s.remove(member);
        if (r) setDirty();
        return r;
    }
}
