package com.yourname.radaraddon.company;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CompanySavedData extends SavedData {

    public static final String DATA_NAME = "radaraddon_company";

    public final Map<UUID, CompanyProfile> companies = new HashMap<>();
    /** player UUID → company id */
    public final Map<UUID, UUID> membership = new HashMap<>();
    public final Map<String, UUID> byTeam = new HashMap<>();
    /** invitee → company id */
    public final Map<UUID, UUID> invites = new HashMap<>();

    public static CompanySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                CompanySavedData::load, CompanySavedData::new, DATA_NAME);
    }

    public static CompanySavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public CompanyProfile byId(UUID id) {
        return id == null ? null : companies.get(id);
    }

    public CompanyProfile byPlayer(UUID playerId) {
        if (playerId == null) return null;
        UUID cid = membership.get(playerId);
        return cid == null ? null : companies.get(cid);
    }

    public CompanyProfile byTeam(String teamKey) {
        if (teamKey == null || teamKey.isBlank()) return null;
        UUID cid = byTeam.get(teamKey);
        return cid == null ? null : companies.get(cid);
    }

    public void index(CompanyProfile p) {
        if (p == null) return;
        companies.put(p.id, p);
        if (p.teamKey != null && !p.teamKey.isBlank()) byTeam.put(p.teamKey, p.id);
        if (p.founderId != null) membership.put(p.founderId, p.id);
        for (UUID m : p.members) membership.put(m, p.id);
    }

    public void drop(CompanyProfile p) {
        if (p == null) return;
        companies.remove(p.id);
        if (p.teamKey != null) byTeam.remove(p.teamKey, p.id);
        if (p.founderId != null) membership.remove(p.founderId, p.id);
        for (UUID m : p.members) membership.remove(m, p.id);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (CompanyProfile p : companies.values()) list.add(p.save());
        tag.put("cos", list);
        ListTag inv = new ListTag();
        for (Map.Entry<UUID, UUID> e : invites.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("p", e.getKey());
            t.putUUID("c", e.getValue());
            inv.add(t);
        }
        tag.put("inv", inv);
        return tag;
    }

    public static CompanySavedData load(CompoundTag tag) {
        CompanySavedData d = new CompanySavedData();
        ListTag list = tag.getList("cos", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompanyProfile p = CompanyProfile.load(list.getCompound(i));
            if (p != null) d.index(p);
        }
        ListTag inv = tag.getList("inv", Tag.TAG_COMPOUND);
        for (int i = 0; i < inv.size(); i++) {
            CompoundTag t = inv.getCompound(i);
            if (t.hasUUID("p") && t.hasUUID("c")) d.invites.put(t.getUUID("p"), t.getUUID("c"));
        }
        return d;
    }
}
