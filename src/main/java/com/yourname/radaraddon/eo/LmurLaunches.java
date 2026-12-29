package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.guidance.TrackFileSource;
import com.yourname.radaraddon.network.LaserPodMunitionSpawnPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** After the standard station, rack and ammunition checks. No PendingPgBind or RF subscription. */
public final class LmurLaunches {
    private LmurLaunches() {}

    public static boolean airborne(ServerPlayer player, BlockPos rack, BlockPos station,
                                   AirborneRadarBlockEntity radar) {
        ServerLevel level = player.serverLevel();
        long head = radar == null ? 0 : radar.getEoLockId();
        if (head != 0) {
            // The head is only a pointer. Require a new, unobscured IR return from this exact rail.
            Vec3 from = OpticalWeaponService.rackOrigin(level, rack);
            var ship = VsPhysics.shipById(level, head);
            var box = ship == null ? null : VsPhysics.worldBounds(ship);
            if (box == null || from == null || !OpticalRayBudget.of(level).tryCharge(1)) return denied(player);
            Vec3 ray = box.getCenter().subtract(from);
            long own = VsPhysics.shipId(VsPhysics.shipAt(level, rack));
            OpticalObservation o = OpticalVisibilityService.acquire(level, from, ray, ray.length() + 1,
                    OpticalChannel.THERMAL, own, OpticalSensorSpec.WEAPON_SEEKER);
            if (!OpticalTrack.usable(o, level.getGameTime()) || o.target().kind() != OpticalTargetKind.SHIP
                    || o.target().shipId() != head) return denied(player);
            return launch(player, rack, new WeaponLaunchContext(player.getUUID(), station,
                    WeaponSeekerMode.INFRARED, o.target(), o.position(), o.velocity(), o.tick(),
                    null, OpticalTuning.DEFAULT_LASER_CODE, 1), null);
        }
        long id = radar == null ? 0 : radar.getPrimaryLockedShipId();
        Vec3 point = null;
        if (id != 0) {
            var observation = radar.getRadarObservation(id);
            if (!radar.isRfReady() || !radar.getRadarLockedShipIds().contains(id)
                    || observation == null || !observation.stable()) return denied(player);
            point = RadarGuidanceLink.position(observation);
            if (!OpticalTargetRef.finite(point)) return denied(player);
        }
        return television(player, rack, station, point, TrackFileSource.AIRBORNE_RADAR);
    }

    public static boolean ground(ServerPlayer player, BlockPos rack, TrackingRadarBlockEntity fcr) {
        if (!fcr.isLockSettled() || fcr.hasDegradedCue()) return denied(player);
        Vec3 point = fcr.lockedTargetPos(player.serverLevel());
        if (!OpticalTargetRef.finite(point)) return denied(player);
        return television(player, rack, fcr.getBlockPos(), point, TrackFileSource.TRACKING_RADAR);
    }

    private static boolean television(ServerPlayer player, BlockPos rack, BlockPos station,
                                      Vec3 point, TrackFileSource source) {
        // Snapshot only. A radar coordinate has no entity/ship identity or velocity to follow.
        var context = new WeaponLaunchContext(player.getUUID(), station, WeaponSeekerMode.TV,
                null, point, Vec3.ZERO, player.serverLevel().getGameTime(),
                null, OpticalTuning.DEFAULT_LASER_CODE, 1).withPodCue();
        return launch(player, rack, context, point == null ? null : source);
    }

    private static boolean launch(ServerPlayer player, BlockPos rack, WeaponLaunchContext context,
                                  TrackFileSource source) {
        ServerLevel level = player.serverLevel();
        var fired = OpticalWeaponService.fire(level, rack, context);
        if (fired == null) return denied(player);
        if (source != null) fired.getPersistentData().putString("lmur_initial_source", source.name());
        RadarAddonNetwork.sendToClient(player, new LaserPodMunitionSpawnPacket(fired.getId(), fired.getUUID()));
        LaserPodRackScan.invalidateCacheNear(context.station());
        BreadMissileVsSafety.scheduleUnstickIfRidingMunition(level, player);
        player.displayClientMessage(Component.literal(context.mode() == WeaponSeekerMode.TV
                ? "§a光电空地弹 · LOAL DL · 可切换追弹视角接管" : "§a光电空地弹 · LOBL · 已发射"), true);
        return true;
    }

    private static boolean denied(ServerPlayer player) {
        player.displayClientMessage(Component.literal("§e光电空地弹 · 请检查挂架和目标截获状态"), true);
        return false;
    }
}
