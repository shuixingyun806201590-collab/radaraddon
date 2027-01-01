package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.yourname.radaraddon.campaign.DailyMissionActors.*;

/** One front vehicle per ledger row. Never assign an objective to a pre-existing patrol. */
final class DailyArmor {
    private final Map<UUID, FrontTank> vehicles = new HashMap<>();
    private Vec3 lead;
    private long lastBuild = Long.MIN_VALUE;

    private FrontTank resolve(UUID record, CompoundTag memory) {
        FrontTank vehicle = vehicles.get(record);
        if (vehicle == null && memory.contains("hull")) {
            vehicle = FrontTank.load(memory.getCompound("hull"));
            if (vehicle == null || !record.equals(vehicle.token)) return null;
            vehicle.drill = true;
            vehicles.put(record, vehicle);
        }
        return vehicle;
    }

    DailyActorStatus update(ServerLevel level, UUID owner, UUID record, String role, Vec3 spawn, Vec3 goal,
                            CompoundTag memory, boolean canSpawn) {
        long now = level.getGameTime();
        FrontTank tank = resolve(record, memory);
        if (tank == null) {
            if (memory.getLong("ship") > 0) return status(memory, spawn, "LOST");
            if (canSpawn && lastBuild != now && memory.getLong("retry") <= now)
                start(level, owner, record, role, spawn, goal, memory);
            return status(memory, spawn, "PENDING");
        }
        long id = tank.build == null ? tank.id : GroundTankSpawner.shipId(tank.build);
        if (tank.fielded && !canSpawn && VsPhysics.loadedShipById(level, id) == null
                && VsPhysics.shipById(level, id) != null && !nearby(level, owner, position(memory, spawn), 2000))
            return status(memory, spawn, "UNLOADED_ALIVE");
        if (tank.finished(level, true, owner, tank.team, null)) {
            boolean casualty = tank.death >= 0 || lostInCombat(level, id, memory)
                    || tank.lost && tank.fielded && !tank.restoring && (tank.service.loss() >= 1
                    || VsPhysics.loadedShipById(level, id) instanceof org.valkyrienskies.core.api.ships.ServerShip hull
                    && ("ai_front_" + record).equals(hull.getSlug()));
            vehicles.remove(record);
            if (id > 0) AiFarKeep.release(level, id);
            memory.remove("hull");
            memory.remove("ship");
            AmmoChunkLeases.release(level, record);
            if (casualty) return status(memory, spawn, "DESTROYED");
            if (tank.fielded) return status(memory, spawn, "LOST");
            memory.putInt("search", memory.getInt("search") + 1);
            retry(level, record, memory, "assembly");
            return status(memory, spawn, "PENDING");
        }
        if (id > 0) {
            memory.put("hull", tank.save(0));
            memory.putLong("ship", id);
        }
        if (!tank.fielded) return status(memory, spawn, "PENDING");
        var hull = VsPhysics.loadedShipById(level, id);
        Vec3 pos = hull == null ? null : VsPhysics.worldPos(hull);
        if (!tank.present(level) || !CampaignIntel.inWorld(pos)) return status(memory, spawn, "UNLOADED_ALIVE");
        AmmoChunkLeases.release(level, record, LeasePurpose.REPRESENTATION);
        AiFarKeep.touch(level, hull, id, null);
        if (CityHeavy.heavy(tank.model)) lead = pos;
        // Keep escorts dispersed behind the lead instead of issuing identical orders at the destination.
        if (now >= memory.getLong("order")) {
            memory.putLong("order", now + 40);
            Vec3 destination = goal;
            if ("HVT_ESCORT".equals(role) && lead != null) {
                Vec3 axis = goal.subtract(spawn).multiply(1, 0, 1).normalize();
                int flank = (record.hashCode() & 1) == 0 ? 1 : -1;
                destination = lead.subtract(axis.scale(22 + Math.floorMod(record.hashCode(), 20)))
                        .add(-axis.z * flank * 12, 0, axis.x * flank * 12);
                tank.supportGoal(destination, pos);
            } else if (tank.goal == null && destination.subtract(pos).horizontalDistanceSqr() > 15 * 15)
                tank.goal = BlockPos.containing(destination);
        }
        return new DailyActorStatus(pos, id, (float) (1 - tank.service.loss()), "SPAWNED");
    }

    private void start(ServerLevel level, UUID owner, UUID record, String role, Vec3 spawn, Vec3 goal, CompoundTag memory) {
        String model = switch (role) {
            case "HVT_S50" -> CityDefense.S50;
            case "HVT_N1000" -> CityDefense.N1000;
            case "HVT_ESCORT" -> CityDefense.IFV;
            default -> CityDefense.N54;
        };
        model = model.substring(model.indexOf(':') + 1);
        long now = level.getGameTime();
        int index = Math.floorMod(memory.getInt("search"), 48);
        Vec3 candidate = DailyPlacement.candidate(spawn, index, CityHeavy.heavy(model) ? 112 : 64);
        if (!ready(level, record, candidate)) return;
        var bp = GroundTankSpawner.blueprint(level, model);
        if (bp == null || "HVT_S50".equals(role) && !bp.stalker()) {
            retry(level, record, memory, "blueprint " + model);
            return;
        }
        double yaw = Math.toDegrees(Math.atan2(candidate.x - goal.x, goal.z - candidate.z));
        BlockPos pad = site(level, candidate, bp, yaw, model);
        if (pad == null || GroundTankSpawner.reserved(level, bp, pad.getX() + .5, pad.getZ() + .5)) {
            memory.putInt("search", index + 1);
            if (index == 11 || index == 47) retry(level, record, memory, "alternate staging area " + model);
            return;
        }
        var pace = pace(level);
        if (pace.admit(now, model, true, false, true) != CampaignSpawnPace.OK) return;
        Vec3 at = Vec3.atBottomCenterOf(pad);
        FrontTank tank = new FrontTank(record, false, owner, "");
        tank.model = model;
        tank.drill = true;
        tank.goal = BlockPos.containing(goal);
        tank.assembly = pad;
        long before = System.nanoTime();
        tank.build = GroundTankSpawner.front(level, at, yaw, null, record, model);
        pace.spawned(now, model, System.nanoTime() - before);
        lastBuild = now;
        if (tank.build == null) {
            retry(level, record, memory, "armor queue");
            return;
        }
        tank.build.streetCheck(() -> vehicles.get(record) == tank && pad.equals(site(level, at, bp, yaw, tank.model)));
        vehicles.put(record, tank);
        memory.putLong("born", now);
        memory.put("hull", tank.save(0));
    }

    private static BlockPos site(ServerLevel level, Vec3 candidate, GroundBlueprint bp, double yaw, String model) {
        if (bp.stalker()) {
            var ground = CityPatrolPads.column(level, candidate);
            return ground != null && GroundS50Site.clear(level, Vec3.atBottomCenterOf(ground.above()), yaw, true)
                    ? ground : null;
        }
        if (CityHeavy.heavy(model)) return HeavySite.check(level, candidate, bp, yaw, false);
        return CityPatrolPads.armor(level, candidate, bp);
    }

    boolean retire(ServerLevel level, UUID record, CompoundTag memory) {
        FrontTank tank = resolve(record, memory);
        if (tank == null) return true;
        if (CityRoadPatrols.aboard(level, tank)) return false;
        if (!tank.finished(level, false, tank.owner, tank.team, null)) return false;
        vehicles.remove(record);
        if (tank.id > 0) AiFarKeep.release(level, tank.id);
        return true;
    }
}
