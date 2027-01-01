package com.yourname.radaraddon.campaign;

import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.tac.DailyFlightControl;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.radionet.AirSupportSpawn;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.testflight.craft.AiAirframes;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.ServerShip;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static com.yourname.radaraddon.campaign.DailyMissionActors.*;

final class DailyFlight {
    private final Map<UUID, Vec3> transports = new LinkedHashMap<>();
    private long lastBuild = Long.MIN_VALUE;

    private static String team(UUID mission) { return "daily_" + mission; }
    private static String token(UUID record) { return "ai_daily_" + record; }

    DailyActorStatus update(ServerLevel level, UUID mission, UUID record, String role,
                            Vec3 spawn, Vec3 goal, CompoundTag memory, boolean canSpawn) {
        long now = level.getGameTime();
        boolean cargo = "INTERCEPT_BOMBER".equals(role);
        long id = memory.getLong("ship");
        if (id == 0) {
            if (!canSpawn || now < memory.getLong("retry") || lastBuild == now) return status(memory, spawn, "PENDING");
            id = launch(level, mission, record, cargo, spawn, memory);
            if (id == 0) return status(memory, spawn, "PENDING");
        }
        if (lostInCombat(level, id, memory) || AiAirframes.down(id)) {
            transports.remove(record);
            return status(memory, spawn, "DESTROYED");
        }
        Vec3 last = position(memory, spawn);
        if (!(VsPhysics.loadedShipById(level, id) instanceof ServerShip hull)) {
            if (VsPhysics.shipById(level, id) == null && !waitForIdentity(memory, now))
                return status(memory, spawn, "LOST");
            if (canSpawn) ready(level, record, last);
            return status(memory, spawn, "UNLOADED_ALIVE");
        }
        if (!(AirSupportSpawn.identity(hull) instanceof AIVehicleBlackboard info)) {
            return status(memory, spawn, waitForIdentity(memory, now) ? "UNLOADED_ALIVE" : "LOST");
        }
        if (!team(mission).equals(info.team) || info.isFriendly || info.hired || VsPhysics.knownElsewhere(level, hull)
                || memory.getBoolean("bound") && !token(record).equals(hull.getSlug()))
            return status(memory, spawn, "LOST");
        if (!memory.getBoolean("bound")) {
            hull.setSlug(token(record));
            memory.putBoolean("bound", true);
        }
        memory.remove("missing");
        Vec3 pos = VsPhysics.worldPos(hull);
        if (!CampaignIntel.inWorld(pos)) return status(memory, spawn, "UNLOADED_ALIVE");
        AiFarKeep.touch(level, hull, id, null);
        Vec3 anchor = goal;
        if ("INTERCEPT_ESCORT".equals(role)) {
            Vec3 centre = transports.isEmpty() ? spawn : transports.values().iterator().next();
            Vec3 axis = goal.subtract(spawn).multiply(1, 0, 1).normalize();
            anchor = centre.add(axis.scale(430));
        }
        boolean flying = DailyFlightControl.start(level, hull, id, cargo, !memory.getBoolean("flying"), spawn, goal, anchor);
        if (!flying) {
            if (now - memory.getLong("born") > 200) return status(memory, spawn, "LOST");
            return status(memory, spawn, "PENDING");
        }
        if (!memory.getBoolean("flying")) {
            memory.putBoolean("flying", true);
            AmmoChunkLeases.release(level, record);
        }
        if (cargo) transports.put(record, pos);
        String state = cargo && DailyPlacement.arrived(spawn, pos, goal) ? "ARRIVED" : "SPAWNED";
        double damage = ShipDamageLedger.damageRatio(level.dimension().location().toString(), id, now);
        float hp = Math.min(memory.contains("health") ? memory.getFloat("health") : 1, (float) (1 - damage));
        return new DailyActorStatus(pos, id, hp, state);
    }

    private static boolean waitForIdentity(CompoundTag memory, long now) {
        if (!memory.contains("missing")) memory.putLong("missing", now);
        return now - memory.getLong("missing") < 100;
    }

    private long launch(ServerLevel level, UUID mission, UUID record, boolean cargo, Vec3 spawn, CompoundTag memory) {
        int attempt = memory.getInt("search");
        Vec3 pos = DailyPlacement.altitude(spawn, attempt);
        if (!ready(level, record, pos)) return 0;
        long now = level.getGameTime();
        String key = cargo ? "default:" + AirdropCatalog.BLUEPRINT : "default:noxes-FOX2";
        if (!cargo && CampaignBodies.spawnable(key) == null) key = "default:noxes-FOX3";
        var pace = pace(level);
        if (pace.admit(now, key, true, false, true) != CampaignSpawnPace.OK) return 0;
        if (VsPhysics.loadedShipsIn(level, new AABB(pos, pos).inflate(18, 8, 18), new long[1], 0) != 0) {
            memory.putInt("search", attempt + 1);
            return 0;
        }
        long[] out = new long[1];
        long before = System.nanoTime();
        lastBuild = now;
        String failure;
        try {
            failure = AirSupportSpawn.exercise(level, key, pos, team(mission), false, out);
        } finally {
            pace.spawned(now, key, System.nanoTime() - before);
        }
        if (failure != null || out[0] <= 0) {
            memory.putInt("search", attempt + 1);
            retry(level, record, memory, "airframe staging");
            return 0;
        }
        memory.putLong("ship", out[0]);
        memory.putLong("born", now);
        CampaignUnit.vector(memory, "at", pos);
        if (cargo) GaDriver.reserveDrop(out[0]);
        return out[0];
    }

    boolean retire(ServerLevel level, UUID mission, UUID record, String role, CompoundTag memory) {
        transports.remove(record);
        long id = memory.getLong("ship");
        if (id <= 0 || TaovAiBridge.availableNow().contains(id)) return true;
        var ship = VsPhysics.shipById(level, id);
        if (ship == null) return true;
        if (!(VsPhysics.loadedShipById(level, id) instanceof ServerShip hull)) {
            var pos = VsPhysics.worldPos(ship);
            if (CampaignIntel.inWorld(pos)) ready(level, record, pos);
            return false;
        }
        if (!(AirSupportSpawn.identity(hull) instanceof AIVehicleBlackboard info) || !team(mission).equals(info.team)
                || memory.getBoolean("bound") && !token(record).equals(hull.getSlug())) return true;
        if (CityRoadPatrols.aboard(level, id)) return false;
        DailyFlightControl.release(level, id, "INTERCEPT_BOMBER".equals(role));
        AiFarKeep.release(level, id);
        AiCombatMass.discardExact(level, id);
        return TaovAiBridge.availableNow().contains(id) || VsPhysics.shipById(level, id) == null;
    }
}
