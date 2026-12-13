package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Overworld-owned ledger: one slot for the entire server, with no static world or entity references. */
public final class MotorArtilleryData extends SavedData {
    static final String NAME = "radaraddon_motor_artillery";
    static final String PROJECTILE_MISSION = "radaraddon_motor_artillery_mission";
    final Map<UUID, MotorArtilleryRound> rounds = new LinkedHashMap<>();
    MotorArtilleryMission pending;
    private boolean unreadable;

    static MotorArtilleryData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MotorArtilleryData::load,
                MotorArtilleryData::new, NAME);
    }

    boolean busy() { return unreadable || pending != null || !rounds.isEmpty(); }

    boolean reserve(MotorArtilleryMission mission) {
        if (mission == null || busy()) return false;
        pending = mission;
        return true;
    }

    void stopPending(MotorArtilleryMission mission) {
        if (pending == mission) pending = null;
    }

    void track(Entity entity, UUID mission) {
        MotorArtilleryRound round = rounds.get(entity.getUUID());
        if (round == null) {
            var chunk = entity.chunkPosition();
            round = new MotorArtilleryRound(entity.getUUID(), mission, entity.level().dimension(), chunk.x, chunk.z);
            rounds.put(round.id, round);
            setDirty();
        }
        round.entity = entity;
        round.waitForUnload = false;
        round.absentChecks = 0;
        locate(round, entity);
    }

    void locate(MotorArtilleryRound round, Entity entity) {
        var chunk = entity.chunkPosition();
        if (!round.dimension.equals(entity.level().dimension()) || round.chunkX != chunk.x || round.chunkZ != chunk.z) {
            round.dimension = entity.level().dimension();
            round.chunkX = chunk.x;
            round.chunkZ = chunk.z;
            setDirty();
        }
    }

    void terminal(UUID id) {
        if (rounds.remove(id) != null) setDirty();
    }

    static MotorArtilleryData load(CompoundTag tag) {
        MotorArtilleryData data = new MotorArtilleryData();
        data.unreadable = tag.getBoolean("Unreadable") || tag.getInt("Schema") != 1;
        ListTag entries = tag.getList("Rounds", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            ResourceLocation dim = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dim == null || !entry.hasUUID("Id") || !entry.hasUUID("Mission")) {
                data.unreadable = true;
                continue;
            }
            UUID id = entry.getUUID("Id");
            data.rounds.put(id, new MotorArtilleryRound(id, entry.getUUID("Mission"),
                    ResourceKey.create(Registries.DIMENSION, dim), entry.getInt("ChunkX"), entry.getInt("ChunkZ")));
        }
        // Soldiers are transient. A restart cancels their unlaunched rounds, but not their native shells.
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Schema", 1);
        tag.putBoolean("Unreadable", unreadable);
        ListTag entries = new ListTag();
        for (MotorArtilleryRound round : rounds.values()) {
            if (round.entity != null) locate(round, round.entity);
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", round.id);
            entry.putUUID("Mission", round.mission);
            entry.putString("Dimension", round.dimension.location().toString());
            entry.putInt("ChunkX", round.chunkX);
            entry.putInt("ChunkZ", round.chunkZ);
            entries.add(entry);
        }
        tag.put("Rounds", entries);
        return tag;
    }
}
