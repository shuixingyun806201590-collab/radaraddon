package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Server-thread only. Vault records use storageId, never the reusable blueprint id. */
public final class CrewVehicleData extends SavedData {
    final Map<Long,CrewVehicle> live = new HashMap<>();
    final Map<UUID,CrewVehicle> stored = new HashMap<>();
    public static CrewVehicleData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CrewVehicleData::load, CrewVehicleData::new, "radaraddon_crew_vehicles");
    }

    public static UUID owner(MinecraftServer server, long ship) {
        CrewVehicle v = get(server).live.get(ship);
        return v == null ? null : v.owner;
    }
    /** Match CrewDrive's commissioning and membership gate when a vehicle also has a unified seat. */
    public static boolean permitsDrive(MinecraftServer server, long ship, UUID who) {
        CrewVehicle v = get(server).live.get(ship);
        return v == null || (v.commissioned && v.member(who));
    }
    CrewVehicle claim(MinecraftServer server, long ship, UUID who) {
        UUID bound = ShipYardSavedData.get(server).worldClaims.get(ship);
        if (ship <= 0 || live.containsKey(ship) || bound != null && !bound.equals(who)) return null;
        CrewVehicle v = new CrewVehicle(UUID.randomUUID(), who);
        live.put(ship,v);
        setDirty();
        return v;
    }
    public void removeNpc(UUID npc) {
        for (CrewVehicle v : live.values()) if (v.release(v.owner,npc)) setDirty();
        for (CrewVehicle v : stored.values()) if (v.release(v.owner,npc)) setDirty();
    }
    public void store(long ship, UUID record) {
        CrewVehicle v = live.remove(ship);
        if (v != null) {
            CrewFleet.detach(v.id);
            stored.put(record,v);
            setDirty();
        }
    }
    private void changeOwner(CrewVehicle v, UUID who) {
        for (CrewVehicle other : live.values()) other.paired.remove(v.id);
        for (CrewVehicle other : stored.values()) other.paired.remove(v.id);
        CrewFleet.detach(v.id);
        v.transfer(who);
        setDirty();
    }
    public void transfer(UUID record, UUID who) {
        CrewVehicle v = stored.get(record);
        if (v != null) changeOwner(v, who);
    }
    public void restore(UUID record, long ship, UUID who, boolean sale) {
        if (ship <= 0) return;
        CrewVehicle v = stored.remove(record);
        if (v == null && !sale) return;
        if (v == null) v = new CrewVehicle(UUID.randomUUID(), who);
        else if (sale || !who.equals(v.owner)) changeOwner(v, who);
        live.put(ship, v);
        setDirty();
    }

    static ListTag ids(Collection<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) list.add(NbtUtils.createUUID(id));
        return list;
    }
    private static void readIds(CompoundTag t, String k, Set<UUID> out) {
        for (Tag id : t.getList(k, Tag.TAG_INT_ARRAY)) {
            if (((IntArrayTag) id).size() == 4) out.add(NbtUtils.loadUUID(id));
        }
    }
    static CompoundTag write(CrewVehicle v) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id",v.id);
        t.putUUID("owner",v.owner);
        if (v.anchor!=null) t.putUUID("anchor",v.anchor);
        t.put("members",ids(v.members)); t.put("officers",ids(v.officers));
        t.put("invited",ids(v.invited)); t.put("pairs",ids(v.paired));
        t.put("stoodDown",ids(v.stoodDown));
        t.putBoolean("commissioned",v.commissioned);
        t.putBoolean("rides",v.rides);
        CompoundTag roster = new CompoundTag(), names = new CompoundTag(), settings = new CompoundTag();
        v.recruits.forEach((id, owner) -> roster.putUUID(id.toString(),owner));
        v.names.forEach((id, name) -> names.putString(id.toString(),name));
        v.options.forEach(settings::putInt);
        t.put("roster",roster); t.put("names",names); t.put("settings",settings);
        return t;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag rows = new ListTag();
        live.forEach((ship,v) -> { CompoundTag t = write(v); t.putLong("ship",ship); rows.add(t); });
        stored.forEach((rec,v) -> { CompoundTag t = write(v); t.putUUID("record",rec); rows.add(t); });
        tag.put("vehicles",rows);
        return tag;
    }
    static CrewVehicleData load(CompoundTag tag) {
        CrewVehicleData data = new CrewVehicleData();
        for (Tag row : tag.getList("vehicles",Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag)row;
            if (!t.hasUUID("id") || !t.hasUUID("owner")) continue;
            CrewVehicle v = new CrewVehicle(t.getUUID("id"), t.getUUID("owner"));
            if (t.hasUUID("anchor")) v.anchor=t.getUUID("anchor");
            readIds(t,"members",v.members); readIds(t,"officers",v.officers);
            v.officers.retainAll(v.members);
            readIds(t,"invited",v.invited); readIds(t,"pairs",v.paired);
            v.commissioned = t.getBoolean("commissioned");
            v.rides = !t.contains("rides") || t.getBoolean("rides");
            CompoundTag roster=t.getCompound("roster"), names=t.getCompound("names"), settings=t.getCompound("settings");
            for (String k : roster.getAllKeys()) if (roster.hasUUID(k)) {
                try { v.recruits.put(UUID.fromString(k),roster.getUUID(k)); } catch (IllegalArgumentException ignored) {}
            }
            for (String k : names.getAllKeys()) {
                try { v.names.put(UUID.fromString(k),names.getString(k)); } catch (IllegalArgumentException ignored) {}
            }
            readIds(t,"stoodDown",v.stoodDown);
            v.stoodDown.retainAll(v.recruits.keySet());
            for (String k : settings.getAllKeys()) v.options.put(k,settings.getInt(k));
            if (t.hasUUID("record")) data.stored.put(t.getUUID("record"),v);
            else if (t.getLong("ship")>0) data.live.put(t.getLong("ship"),v);
        }
        return data;
    }
}
