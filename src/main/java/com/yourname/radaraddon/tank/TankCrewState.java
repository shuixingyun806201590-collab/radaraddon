package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.util.UUID;

final class TankCrewState {
    final ServerLevel level;
    final long shipId;
    BlockPos seatPos;
    Direction seatFacing;
    final UUID token;
    final UUID ownerId;
    String team;
    TankTopology rig;
    long rescanAt;
    TurretRingBlockEntity heldRing;
    final TankSecondary secondary = new TankSecondary();
    final GroundIfvTarget[] targetBuf = new GroundIfvTarget[GroundIfvTargets.MAX_CANDIDATES];
    GroundIfvTarget target;
    long nextScan;

    TankCrewState(ServerLevel level, long shipId, BlockPos seatPos, Direction seatFacing, UUID token, UUID ownerId, String team) {
        this.level = level;
        this.shipId = shipId;
        this.seatPos = seatPos.immutable();
        this.seatFacing = seatFacing;
        this.token = token;
        this.ownerId = ownerId;
        this.team = team;
    }
}
