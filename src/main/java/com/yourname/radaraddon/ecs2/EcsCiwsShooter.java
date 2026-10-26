package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Ship CIWS. Never "fires" from here: targets go through CiwsGunControl.dispatch, the gun aims itself. */
public final class EcsCiwsShooter implements EcsShooter {
    private final CiwsBlockEntity gun;

    public EcsCiwsShooter(CiwsBlockEntity gun) {
        this.gun = gun;
    }

    @Override public EcsShooterKind kind() { return EcsShooterKind.CIWS; }

    @Override public BlockPos pos() { return gun.getBlockPos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, gun.getBlockPos());
        int rounds = gun.magazineRounds();
        boolean power = gun.powered();
        return new EcsShooterState(index, kind(), gun.getBlockPos().asLong(), "CIWS", p.x, p.y, p.z,
                power ? rounds : 0, rounds, 0, 0, power ? 100 : 20, enabled, gun.yawDeg(), gun.firing(),
                0, EcsDoctrine.CIWS_RANGE, gun.assignedThreat());
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        return -1;
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        return 20L * 30;
    }
}
