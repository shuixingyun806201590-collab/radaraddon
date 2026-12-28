package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlock;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.ShipPresence;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.ServerShip;

/** One disposable native hull per paid deployment. A TAOV pool id alone is never an identity. */
final class LogisticsRosterArmor {
    private static final Set<String> MODELS = Set.of("truck", "ifv8", "n54", "n90m", "z90m", "n1000");
    private LogisticsRosterArmor() {}

    static boolean start(ServerLevel level, CompoundTag state, Vec3 from, Vec3 target) {
        String model = state.getString("model");
        UUID owner = state.getUUID("owner");
        if (!MODELS.contains(model) || !(level.getPlayerByUUID(owner) instanceof ServerPlayer player)
                || !player.isAlive() || player.isSpectator() || !CampaignChunks.loaded(level, BlockPos.containing(from))) return false;
        String team = TaovFactionBridge.teamKey(player);
        if (team == null || team.isBlank() || TaovAiBridge.schematicMissing("radaraddon-" + model)) return false;
        var blueprint = GroundTankSpawner.blueprint(level, model);
        if (blueprint == null) return false;
        float heading = target == null ? player.getYRot()
                : (float)Math.toDegrees(Math.atan2(from.x - target.x, target.z - from.z));
        var pad = new FriendlyArmorPad(level, blueprint, heading);
        Vec3 ground = pad.serviceBay(from);
        if (ground == null) return false;
        var tank = new FriendlyTank(level, owner, state.getUUID("lease"), team);
        tank.model = model;
        tank.logistics = true;
        tank.assembling = state;
        tank.goal = target;
        if (!FriendlyArmor.enlist(tank, pad, ground)) return false;
        state.remove("failure");
        state.putString("team", team);
        state.putBoolean("building", true);
        return true;
    }

    static void assembling(FriendlyTank tank) {
        long id = GroundTankSpawner.shipId(tank.build);
        if (id <= 0 || tank.assembling.contains("body")) return;
        tank.ship = id;
        if (VsPhysics.shipById(tank.level, id) instanceof ServerShip hull && FriendlyArmor.valid(tank)) {
            hull.setSlug("ai_fob_" + tank.token);
            tank.assembling.putLong("body", id);
        }
    }

    static boolean stamped(Object ship, UUID lease) {
        return ship instanceof ServerShip hull && ("ai_fob_" + lease).equals(hull.getSlug());
    }

    static void rejected(FriendlyTank tank) {
        // Keep an interrupted or failed build reserved until the native pool acknowledges
        // retirement. No retries may create a second hull while this one is still present.
        var tag = tank.assembling;
        if (tag != null) tag.putString("failure", GroundTankSpawner.result(tank.build));
        tank.assembling = null;
    }

    private static boolean occupied(ServerLevel level, long id) {
        for (var rider : level.players())
            if (!FarCoordEntityGuard.isForgeFakePlayer(rider) && CampaignIntel.playerShip(rider) == id) return true;
        return false;
    }

    static String tick(ServerLevel level, CompoundTag state, Vec3 target) {
        UUID lease = state.getUUID("lease");
        var tank = FriendlyArmor.logistics(level, lease);
        if (tank != null && tank.build != null) return "BUILDING";
        long id = state.getLong("body");
        boolean building = state.getBoolean("building");
        if (id <= 0 || TaovAiBridge.availableNow().contains(id)) return building ? "RETRY" : "LOST";
        if (VsPhysics.shipById(level, id) == null
                && VS2ShipOps.shipPresence(level.getServer(), id) == ShipPresence.ABSENT)
            return building ? "RETRY" : "LOST";
        var ship = VsPhysics.loadedShipById(level, id);
        if (ship == null) return building ? "BUILDING" : "ACTIVE"; // unloaded is not a casualty
        if (!stamped(ship, lease) || CampaignGroundTanks.byShip(id) != null) return building ? "RETRY" : "LOST";
        var core = tank == null || tank.corePos == null
                ? FriendlyArmor.findCore(level, id)
                : ExistingBlockEntities.get(VsPhysics.shipLevel(level, ship), tank.corePos);
        if (building && tank == null) {
            if (core != null && core.getPersistentData().hasUUID("SupportOrder")) {
                if (!lease.equals(core.getPersistentData().getUUID("SupportOrder"))) return "LOST";
                state.remove("building");
            } else {
                if (!occupied(level, id) && CampaignBodies.TEARDOWN.add(id)) {
                    try { TaovAiBridge.release(id); }
                    finally { CampaignBodies.TEARDOWN.remove(id); }
                }
                return TaovAiBridge.availableNow().contains(id) || VsPhysics.shipById(level, id) == null ? "RETRY" : "BUILDING";
            }
        }
        if (GroundGuardCasualties.wreck(level, id) || core != null && core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))
            return "LOST";
        if (tank == null || core == null) return "ACTIVE"; // wait for the core's own rebind after a reload
        if (tank.ship != id || !tank.owner.equals(state.getUUID("owner")) || !tank.team.equals(state.getString("team"))
                || !tank.model.equals(state.getString("model")) || !FriendlyArmor.bound(tank)) return "LOST";
        Vec3 here = VsPhysics.worldPos(ship);
        if (!CampaignIntel.inWorld(here)) return "ACTIVE";
        LogisticsRoster.position(state, here);
        state.putBoolean("damaged", tank.service.loss() > 0 || GroundGuardCasualties.wear(level, id) > 0);
        if (target == null || level.getGameTime() - tank.seen > 5) return "ACTIVE";
        if (!state.getBoolean("recall") && RegionOrders.location(level,LogisticsRoster.key(state),here.y) != null) {
            // A newer map order supersedes the first sortie waypoint, including on reload.
            state.remove("destination");
            tank.goal = null;
            return "ACTIVE";
        }
        if (tank.ride != null && !tank.ride.empty() || occupied(level, id)
                || RegionOrders.remoteGroups(level).hasCargo(LogisticsRoster.key(state), tank.owner)) return "ACTIVE";
        if (Math.abs(here.y - target.y) <= 8 && Math.hypot(here.x - target.x, here.z - target.z) <= 6) {
            if (state.getBoolean("recall")) {
                if (!"hold".equals(tank.mode)) FriendlyArmor.stop(tank);
                tank.mode = "hold"; // a shortage must not lead the tank away from its service bay
            } else state.remove("destination");
            return "ARRIVED";
        }
        if (!state.getBoolean("recall") && tank.goal == null && "auto".equals(tank.mode)) tank.goal = target;
        if (state.getBoolean("recall") && (!"goto".equals(tank.mode) || !target.equals(tank.goal))) {
            FriendlyArmor.stop(tank);
            tank.mode = "goto";
            tank.returning = false;
            tank.goal = target;
            tank.nextDrive = 0;
            tank.retries = 0;
        }
        return "ACTIVE";
    }

    static boolean park(ServerLevel level, CompoundTag state, Vec3 target) {
        if (!"ARRIVED".equals(tick(level, state, target))) return false;
        var tank = FriendlyArmor.logistics(level, state.getUUID("lease"));
        if (!FriendlyArmor.bound(tank) || GroundGuardCasualties.wreck(level, tank.ship)) return false;
        if (!VS2ShipOps.deleteReady(level, VsPhysics.shipById(level, tank.ship))) return false;
        FriendlyArmor.stop(tank);
        // A pool discard may give the player back the damaged hull. The replacement must
        // be built from the same blueprint, so remove this exact hull and require proof.
        if (!CampaignBodies.TEARDOWN.add(tank.ship)) return false;
        ShipYardCaptureGuard.begin();
        try {
            if (!TaovAiBridge.purge(level, tank.ship)
                    && VS2ShipOps.shipPresence(level.getServer(), tank.ship) != ShipPresence.ABSENT) return false;
        } finally {
            ShipYardCaptureGuard.end();
            CampaignBodies.TEARDOWN.remove(tank.ship);
        }
        FriendlyArmor.forget(tank.ship);
        GroundGuardCombat.forget(tank.ship);
        GroundIfvCombat.forget(tank.ship);
        GroundGuardCasualties.forget(tank.ship);
        return true;
    }

    /** The native builder sets hull HP and restores the CBC loader and sealed APS.
     * Some bundled templates deliberately store empty RCWS or HMG blocks. */
    static void equip(FriendlyTank tank) {
        Object hull = VsPhysics.loadedShipById(tank.level, tank.ship);
        if (hull == null || !(VsPhysics.shipLevel(tank.level, hull) instanceof ServerLevel yard)) return;
        CrewShipScan.forEach(yard, hull, be -> {
            if (!be.isRemoved() && VsPhysics.shipId(VsPhysics.shipAt(yard, be.getBlockPos())) == tank.ship)
                fill(yard, be, be.getBlockPos());
        });
        for (var mount : ContraptionWeapons.all(tank.level)) {
            if (mount.motherShipId() == tank.ship && mount.blockEntity() != null)
                ContraptionWeapons.run(mount, () -> fill(tank.level, mount.blockEntity(), mount.original()));
        }
    }

    private static void fill(ServerLevel level, BlockEntity be, BlockPos position) {
        if (be instanceof RcwsStationBlockEntity gun && gun.heavy() && !gun.pod()) {
            gun.loadGun(RcwsStationBlockEntity.CANNON_BOX);
            for (int n=gun.heatAmmo(); n<RcwsStationBlockEntity.HEAT_CAP; n++) if (!gun.loadHeat()) break;
        } else if (be instanceof BreadHmgGun gun) {
            gun.setBelt(BreadHmgRules.BELT);
            gun.setReloadUntil(Long.MIN_VALUE);
        } else if (be instanceof LineChargeLauncherBlockEntity) {
            BlockPos partner = position.relative(be.getBlockState().getValue(LineChargeLauncherBlock.FACING));
            if (ContraptionWeapons.active(level) || level.getChunkSource().getChunkNow(partner.getX() >> 4, partner.getZ() >> 4) != null)
                LineChargeLauncherBlock.reload(level, position);
        } else return;
        ContraptionWeapons.changed(be);
    }
}
