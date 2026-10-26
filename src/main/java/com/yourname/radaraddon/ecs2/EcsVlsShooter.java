package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.aps.ApsCellStatus;
import com.yourname.radaraddon.aps.ApsEngagementCoordinator;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Bread VLS head with anti-missile rounds. Firing reuses ApsFireControl.fireAtThreat (best ready cell). */
public final class EcsVlsShooter implements EcsShooter {
    private final ApsCellStatus cell;

    public EcsVlsShooter(ApsCellStatus cell) {
        this.cell = cell;
    }

    @Override public EcsShooterKind kind() { return EcsShooterKind.VLS; }

    @Override public BlockPos pos() { return cell.pos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, cell.pos());
        int ready = cell.cooldown() > 0 ? 0 : cell.readyRounds();
        return new EcsShooterState(index, kind(), cell.pos().asLong(), "VLS", p.x, p.y, p.z, ready, cell.readyRounds(),
                Math.max(0, cell.cooldown()), 0, cell.structOk() ? 100 : 60, enabled, 0f, false,
                EcsBudget.VLS_MIN_RANGE, EcsDoctrine.VLS_SEEK_LIMIT, null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        Entity arrow = ApsEngagementCoordinator.launchVls(level, console, track.id(), excludedVls);
        return arrow == null ? -1 : Math.max(1, arrow.getId());
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        return 20L * 13;
    }
}
