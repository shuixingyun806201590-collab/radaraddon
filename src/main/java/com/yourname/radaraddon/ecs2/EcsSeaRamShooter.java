package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
import com.yourname.radaraddon.antimissile.SeaRamControl;
import com.yourname.radaraddon.aps.ApsEngagementCoordinator;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * ART-INT-1: SeaRAM turret as an ECS anti-missile shooter (kind VLS, same envelope and flight time as the VLS round).
 * RAM-1: listing it on a scan renews the turret's ECS lease (the turret then stops its own intercepts); a turret in RED-
 * STONE / OFF mode is listed with health 0 (shown on the weapon panel, never planned) and takes no lease; a launch is
 * entered in the engagement book like a bread VLS launch, so other consoles see the threat as engaged.
 */
public final class EcsSeaRamShooter implements EcsShooter {
    private final SeaRamBlockEntity be;
    private final BlockPos console;

    public EcsSeaRamShooter(SeaRamBlockEntity be, BlockPos console) {
        this.be = be;
        this.console = console;
    }

    public static boolean controllable(SeaRamBlockEntity be) { return be != null && !be.isRemoved(); }

    public SeaRamBlockEntity turret() { return be; }

    @Override public EcsShooterKind kind() { return EcsShooterKind.VLS; }

    @Override public BlockPos pos() { return be.getBlockPos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, be.getBlockPos());
        int ammo = be.ammo();
        boolean accepts = be.ecsAccepts();
        if (accepts && enabled) be.notifyEcs(console);
        String label = accepts ? "RAM" : "RAM " + be.mode().label;
        return new EcsShooterState(index, kind(), be.getBlockPos().asLong(), label, p.x, p.y, p.z, be.cooldown() > 0 ? 0 : ammo, ammo,
                be.cooldown(), 0, accepts ? 100 : 0, enabled, be.yaw(), false, EcsBudget.VLS_MIN_RANGE, EcsDoctrine.VLS_SEEK_LIMIT, null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        if (excludedVls != null && excludedVls.contains(be.getBlockPos())) return -1;
        // Not ready: let the next launcher in the pool answer, and keep the turret's last result on its panel.
        if (!SeaRamControl.ecsFires(be.mode()) || be.ammo() <= 0 || be.cooldown() > 0) return -1;
        Entity threat = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, track.id());
        if (!ApsInterceptorGuidance.isValidThreat(threat)) return -1;
        Entity arrow = be.fireAt(level, threat, SeaRamControl.S_ECS);
        if (arrow == null) return -1;
        ApsEngagementCoordinator.noteLaunch(level, console, track.id(), arrow);
        return Math.max(1, arrow.getId());
    }

    /** The console released its weapons (ECS off, radar lost). */
    public void release(BlockPos console) { be.releaseEcs(console); }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) { return 20L * 13; }
}
