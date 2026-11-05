package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.antimissile.SeaRamControl;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.beampd.BeamPdBlockEntity;
import com.yourname.radaraddon.beampd.BeamPdTuning;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * LZ-1 small beam point-defence turret as an ECS anti-missile shooter (kind VLS pool, label "LZ", reach 600). Lease as
 * EcsSeaRamShooter (RAM-1): listing renews it, a REDSTONE / OFF turret is listed with health 0 and never planned. A "round"
 * is a lasing order on the track: no interceptor entity (id 0), so the ledger books it on the kill receipt (BeamPdKill, kind
 * VLS / id 0) or as unconfirmed after {@link #flightTicks}. Not entered in the APS engagement book (it ages id-0 rows out at
 * once); a second console's order is refused while the turret holds an ECS target. "Rounds" = stored FE / FE per kill.
 */
public final class EcsBeamPdShooter implements EcsShooter {
    private final BeamPdBlockEntity be;
    private final BlockPos console;

    public EcsBeamPdShooter(BeamPdBlockEntity be, BlockPos console) {
        this.be = be;
        this.console = console;
    }

    public static boolean controllable(BeamPdBlockEntity be) { return be != null && !be.isRemoved(); }

    public BeamPdBlockEntity turret() { return be; }

    @Override public EcsShooterKind kind() { return EcsShooterKind.VLS; }

    @Override public BlockPos pos() { return be.getBlockPos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, be.getBlockPos());
        boolean accepts = be.ecsAccepts();
        if (accepts && enabled) be.notifyEcs(console);
        int rounds = BeamPdTuning.roundsFor(be.energy());
        boolean ready = BeamPdTuning.canLase(be.energy()) && !be.ecsBusy();
        String label = accepts ? "LZ" : "LZ " + be.mode().label;
        return new EcsShooterState(index, kind(), be.getBlockPos().asLong(), label, p.x, p.y, p.z, ready ? Math.max(1, rounds) : 0,
                Math.max(rounds, ready ? 1 : 0), 0, be.ecsBusy() ? 1 : 0, accepts ? 100 : 0, enabled, be.yaw(), be.phase() == BeamPdTuning.P_LASING,
                EcsBudget.VLS_MIN_RANGE, BeamPdTuning.RANGE, be.target());
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        if (excludedVls != null && excludedVls.contains(be.getBlockPos())) return -1;
        if (!SeaRamControl.ecsFires(be.mode()) || !BeamPdTuning.canLase(be.energy()) || be.ecsBusy()) return -1;
        Entity threat = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, track.id());
        if (!ApsInterceptorGuidance.isValidThreat(threat)) return -1;
        if (!be.ecsEngage(level, threat)) return -1;
        return 0;
    }

    public void release(BlockPos console) { be.releaseEcs(console); }

    /** Doors + slew + lasing at this distance in the turret's weather, 1.5x margin, at least 3 s. */
    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        int t = BeamPdTuning.ticksToKill(track.distance(), be.weather(), BeamPdTuning.NEED_MISSILE);
        long dwell = t == Integer.MAX_VALUE ? 20L * 10 : BeamPdTuning.DEPLOY_TICKS + 20 + (long) (t * 1.5);
        return Math.max(60L, Math.min(20L * 20, dwell));
    }
}
