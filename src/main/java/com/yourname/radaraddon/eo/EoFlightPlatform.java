package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.radar.OwnAirframe;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

final class EoFlightPlatform {
    private EoFlightPlatform() {}

    static boolean installed(ServerLevel level, long carrier, LaserTargetingPodBlockEntity pod) {
        return carrier > 0 && !pod.isRemoved() && pod.getLevel() == level && pod.eoCanIlluminate()
                && level.hasChunkAt(pod.getBlockPos()) && level.getExistingBlockEntity(pod.getBlockPos()) == pod
                && OwnAirframe.isOwn(level, carrier, pod.eoOwnShipId());
    }

    /** Only retire an invalid operator. Losing the current view does not invalidate a held point. */
    static boolean available(ServerLevel level, ServerPlayer player, LaserTargetingPodBlockEntity pod) {
        var viewer = pod.getUser();
        if (viewer != null && !viewer.equals(player.getUUID())) {
            var other = level.getServer().getPlayerList().getPlayer(viewer);
            if (other != null && other.isAlive() && pod.eoCanUse(other)) return false;
            pod.eo().remove(level);
            pod.setUser(null);
        }
        return pod.eoCanUse(player);
    }

    static boolean attachedHardware(BlockState state) {
        var block = state.getBlock();
        return block instanceof com.yourname.radaraddon.rcws.CannonTurretBlock
                || block instanceof com.yourname.radaraddon.cannon.BellyTurretCannonBlock
                || block instanceof com.yourname.radaraddon.turret.TurretRingBlock
                || block instanceof com.yourname.radaraddon.turret.TurretTrunnionBlock;
    }

    static boolean nearTurret(ServerLevel level, long carrier, Entity e, Vec3 from) {
        if (!(e instanceof CranePartEntity rig) || rig.owner() == null
                || rig.getBoundingBox().distanceToSqr(from) > OpticalVisibilityRules.MOUNT_RANGE_SQ
                || !level.hasChunkAt(rig.owner())) return false;
        var base = level.getExistingBlockEntity(rig.owner());
        if (!(base instanceof TurretRingBlockEntity) && !(base instanceof TurretTrunnionBlockEntity)) return false;
        return OwnAirframe.isOwn(level, carrier, VsPhysics.shipId(VsPhysics.shipAt(level, rig.owner())));
    }
}
