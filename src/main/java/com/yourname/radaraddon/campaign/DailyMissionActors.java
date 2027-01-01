package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Runtime handles only. The caller owns one persistent memory compound per objective. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class DailyMissionActors {
    private static final Map<ServerLevel, Map<UUID, DailyMissionActors>> RUNNING = new IdentityHashMap<>();
    private static final Map<ServerLevel, CampaignSpawnPace> PACE = new IdentityHashMap<>();
    private final Set<UUID> records = new HashSet<>();
    private final DailyFlight flight = new DailyFlight();
    private final DailyArmor armor = new DailyArmor();
    private DailyPlatoon infantry;

    private DailyMissionActors() {}

    public static DailyActorStatus tick(ServerLevel level, UUID mission, UUID record, UUID owner,
                                        String role, Vec3 spawn, Vec3 goal, CompoundTag memory, boolean canSpawn) {
        if (memory.getBoolean("destroyed")) return status(memory, spawn, "DESTROYED");
        if (!canSpawn && !memory.getBoolean("started")) return status(memory, spawn, "PENDING");
        DailyMissionActors group = RUNNING.computeIfAbsent(level, k -> new HashMap<>())
                .computeIfAbsent(mission, k -> new DailyMissionActors());
        group.records.add(record);
        memory.putBoolean("started", true);
        if (goal == null) goal = spawn;
        DailyActorStatus result;
        switch (role) {
            case "CAP_FIGHTER", "INTERCEPT_BOMBER", "INTERCEPT_ESCORT" ->
                result = group.flight.update(level, mission, record, role, spawn, goal, memory, canSpawn);
            case "HVT_S50", "HVT_N1000", "HVT_ESCORT", "CAS_TANK" ->
                result = group.armor.update(level, owner, record, role, spawn, goal, memory, canSpawn);
            case "CAS_SOLDIER" -> {
                if (group.infantry == null) group.infantry = new DailyPlatoon(mission, owner);
                result = group.infantry.update(level, record, spawn, goal, memory, canSpawn);
            }
            default -> throw new IllegalArgumentException("Unknown mission role " + role);
        }
        CampaignUnit.vector(memory, "at", result.pos());
        memory.putFloat("health", result.hp());
        if ("DESTROYED".equals(result.state())) memory.putBoolean("destroyed", true);
        return result;
    }

    /** False means an assembly is still finishing or a rider prevents retirement. Retry before deleting the row. */
    public static boolean remove(ServerLevel level, UUID mission, UUID record, String role, CompoundTag memory) {
        var world = RUNNING.computeIfAbsent(level, k -> new HashMap<>());
        DailyMissionActors group = world.computeIfAbsent(mission, k -> new DailyMissionActors());
        group.records.add(record);
        boolean done = switch (role) {
            case "CAP_FIGHTER", "INTERCEPT_BOMBER", "INTERCEPT_ESCORT" ->
                group.flight.retire(level, mission, record, role, memory);
            case "HVT_S50", "HVT_N1000", "HVT_ESCORT", "CAS_TANK" -> group.armor.retire(level, record, memory);
            case "CAS_SOLDIER" -> {
                if (group.infantry != null) group.infantry.retire(record);
                yield true;
            }
            default -> true;
        };
        if (!done) return false;
        AmmoChunkLeases.release(level, record);
        group.records.remove(record);
        if (group.records.isEmpty()) {
            if (group.infantry != null) group.infantry.close();
            world.remove(mission);
        }
        return true;
    }

    static Vec3 position(CompoundTag memory, Vec3 fallback) {
        return memory.contains("atx") ? CampaignUnit.vector(memory, "at") : fallback;
    }

    static DailyActorStatus status(CompoundTag memory, Vec3 fallback, String state) {
        return new DailyActorStatus(position(memory, fallback), memory.getLong("ship"),
                memory.contains("health") ? memory.getFloat("health") : 1, state);
    }

    static boolean lostInCombat(ServerLevel level, long id, CompoundTag memory) {
        return id > 0 && ShipDamageLedger.sunkSince(level.dimension().location().toString(), id,
                memory.getLong("born"), level.getGameTime());
    }

    static boolean nearby(ServerLevel level, UUID owner, Vec3 at, double range) {
        var player = level.getPlayerByUUID(owner);
        if (!(player instanceof net.minecraft.server.level.ServerPlayer viewer)) return false;
        return CampaignIntel.playerPos(viewer).subtract(at).horizontalDistanceSqr() <= range * range;
    }

    static boolean ready(ServerLevel level, UUID record, Vec3 pos) {
        if (!CampaignIntel.inWorld(pos) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(pos))) return false;
        var centre = new ChunkPos(BlockPos.containing(pos));
        return AmmoChunkLeases.request(level, record, centre, LeasePurpose.REPRESENTATION, 3)
                && CampaignBodies.spawnChunksReady(level, pos);
    }

    static CampaignSpawnPace pace(ServerLevel level) {
        return PACE.computeIfAbsent(level, k -> new CampaignSpawnPace());
    }

    static void retry(ServerLevel level, UUID record, CompoundTag memory, String why) {
        long now = level.getGameTime();
        memory.putLong("retry", now + 20);
        if (now >= memory.getLong("warnAfter")) {
            RadarAddonMod.LOGGER.warn("[Daily] record={} awaiting safe spawn: {}", record, why);
            memory.putLong("warnAfter", now + 200);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) {
            RUNNING.remove(level);
            PACE.remove(level);
        }
    }
}
