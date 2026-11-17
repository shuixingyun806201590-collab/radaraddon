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
 * or is dismissed. The roster never creates an entity (TK-018 #4). Entities are the truth (code review 2): a loaded owned crew
 * member the roster lost comes back onto it ({@link CrewRules#joinVerdict}); only ones dismissed while unloaded ("dismissed",
 * capped at 64 per player) are removed when they load. Keys per player: uuid, crew, last, serial, dismissed. Top-level.
 */
public final class CrewRoster extends SavedData {
    public static final String NAME = "radaraddon_crew";

    private final Map<UUID, Set<UUID>> crew = new HashMap<>();
    private final Map<UUID, Long> lastRecruit = new HashMap<>();
    private final Map<UUID, Integer> serial = new HashMap<>();
    /** Code review 2: crew dismissed / forgotten while not loaded; such an entity is removed when it next loads. Saved, capped. */
    private final Map<UUID, Set<UUID>> dismissed = new HashMap<>();
    static final int DISMISSED_KEEP = 64;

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
            ListTag d = p.getList("dismissed", Tag.TAG_INT_ARRAY);
            if (!d.isEmpty()) {
                Set<UUID> ds = new LinkedHashSet<>();
                for (int j = 0; j < d.size(); j++) ds.add(NbtUtils.loadUUID(d.get(j)));
                r.dismissed.put(id, ds);
            }
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag players = new ListTag();
        Set<UUID> ids = new LinkedHashSet<>(crew.keySet());
        ids.addAll(lastRecruit.keySet());
        ids.addAll(dismissed.keySet());
        for (UUID id : ids) {
            CompoundTag p = new CompoundTag();
            p.putUUID("uuid", id);
            ListTag c = new ListTag();
            for (UUID u : crew.getOrDefault(id, Set.of())) c.add(NbtUtils.createUUID(u));
            p.put("crew", c);
            p.putLong("last", lastRecruit.getOrDefault(id, 0L));
            p.putInt("serial", serial.getOrDefault(id, 0));
            Set<UUID> ds = dismissed.getOrDefault(id, Set.of());
            if (!ds.isEmpty()) {
                ListTag d = new ListTag();
                for (UUID u : ds) d.add(NbtUtils.createUUID(u));
                p.put("dismissed", d);
            }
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

    public boolean isDismissed(UUID player, UUID member) {
        return dismissed.getOrDefault(player, Set.of()).contains(member);
    }

    /** Off the roster and remembered as dismissed, so the entity is removed if it is somewhere unloaded and comes back. */
    public void dismiss(UUID player, UUID member) {
        remove(player, member);
        Set<UUID> ds = dismissed.computeIfAbsent(player, k -> new LinkedHashSet<>());
        ds.add(member);
        while (ds.size() > DISMISSED_KEEP) ds.remove(ds.iterator().next());
        setDirty();
    }

    /** A dismissed entity was seen and removed: nothing left to remember. */
    public void forgetDismissed(UUID player, UUID member) {
        Set<UUID> ds = dismissed.get(player);
        if (ds != null && ds.remove(member)) setDirty();
    }

    /** Code review 2: an owned crew member the roster lost (crash between saves) is put back; no serial, no cooldown. */
    public void readd(UUID player, UUID member) {
        crew.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(member);
        setDirty();
    }

    public boolean remove(UUID player, UUID member) {
        Set<UUID> s = crew.get(player);
        boolean r = s != null && s.remove(member);
        if (r) setDirty();
        return r;
    }
}
