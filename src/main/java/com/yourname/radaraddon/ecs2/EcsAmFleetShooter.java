package com.yourname.radaraddon.ecs2;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.antimissile.AmPendingThreat;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * ART-INT-1: Sea Sparrow box (fleet launcher with an anti-missile round), placed or on a CBC mount. An anti-missile shooter
 * (kind VLS: the ECS pool that answers incoming missiles); fires through FleetLauncherBlockEntity.request with the ECS
 * track handed over by AmPendingThreat, so the lid delay, cell order and CBC mount pose are the launcher's own.
 */
public final class EcsAmFleetShooter implements EcsShooter {
    private final FleetLauncherBlockEntity be;
    private final AbstractContraptionEntity ace; // null when the box stands in the world
    private final BlockPos local, original;

    public EcsAmFleetShooter(FleetLauncherBlockEntity be, AbstractContraptionEntity ace, BlockPos local, BlockPos original) {
        this.be = be; this.ace = ace; this.local = local; this.original = original;
    }

    public static boolean controllable(FleetLauncherBlockEntity be) {
        return be != null && !be.isRemoved() && be.intact() && be.kind().round.antiMissile();
    }

    @Override public EcsShooterKind kind() { return EcsShooterKind.VLS; }

    @Override public BlockPos pos() { return original; }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = ace != null ? ace.position() : VsShipCache.getBlockWorldPos(level, original);
        int ammo = be.ammo();
        boolean busy = be.busy();
        double seek = EcsDoctrine.VLS_SEEK_LIMIT * com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity.RANGE_SCALE;
        return new EcsShooterState(index, kind(), original.asLong(), "RIM-7", p.x, p.y, p.z, busy ? 0 : ammo, ammo,
                busy ? be.kind().openTicks : 0, 0, be.intact() ? 100 : 0, enabled, 0f, busy, EcsBudget.VLS_MIN_RANGE, seek, null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        if (excludedVls != null && excludedVls.contains(original)) return -1;
        Entity threat = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, track.id());
        if (!ApsInterceptorGuidance.isValidThreat(threat)) return -1;
        boolean ok;
        AmPendingThreat.begin(threat);
        try {
            ok = be.request(ace, local, original);
        } finally {
            AmPendingThreat.end();
        }
        return ok ? 0 : -1;
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        return be.kind().openTicks + Math.round(20L * 13 * com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity.RANGE_SCALE);
    }
}
