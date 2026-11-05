package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** ART-INT-1: SeaRAM turret as an ECS anti-missile shooter (kind VLS, same envelope and flight time as the VLS round). */
public final class EcsSeaRamShooter implements EcsShooter {
    private final SeaRamBlockEntity be;

    public EcsSeaRamShooter(SeaRamBlockEntity be) { this.be = be; }

    public static boolean controllable(SeaRamBlockEntity be) { return be != null && !be.isRemoved(); }

    @Override public EcsShooterKind kind() { return EcsShooterKind.VLS; }

    @Override public BlockPos pos() { return be.getBlockPos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, be.getBlockPos());
        int ammo = be.ammo();
        return new EcsShooterState(index, kind(), be.getBlockPos().asLong(), "RAM", p.x, p.y, p.z, be.cooldown() > 0 ? 0 : ammo, ammo,
                be.cooldown(), 0, 100, enabled, be.yaw(), false, EcsBudget.VLS_MIN_RANGE, EcsDoctrine.VLS_SEEK_LIMIT, null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        if (excludedVls != null && excludedVls.contains(be.getBlockPos())) return -1;
        Entity threat = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, track.id());
        if (!ApsInterceptorGuidance.isValidThreat(threat)) return -1;
        Entity arrow = be.fireAt(level, threat);
        return arrow == null ? -1 : Math.max(1, arrow.getId());
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) { return 20L * 13; }
}
