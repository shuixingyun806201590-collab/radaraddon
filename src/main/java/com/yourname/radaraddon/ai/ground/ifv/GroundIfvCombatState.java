package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.ai.ground.GroundOpticalSight;
import com.yourname.radaraddon.ai.ground.GroundRcwsGun;
import com.yourname.radaraddon.ai.ground.GroundTacSight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One loaded IFV8 core; never persisted by ship id across a TAOV pool reuse. Server thread only. */
final class GroundIfvCombatState {
    final ServerLevel level;
    final long shipId;
    final BlockPos core;
    final GroundTacSight terrain;
    final GroundOpticalSight sight;
    final GroundIfvFireGate gate = new GroundIfvFireGate();
    final GroundIfvContact contact = new GroundIfvContact();
    final GroundIfvTarget[] candidates = new GroundIfvTarget[32];
    final double[] aimPosition = new double[3], aimVelocity = new double[3];
    final long createdAt;
    GroundRcwsGun gun;
    BlockPos station;
    GroundIfvTarget target;
    boolean directClose;
    String rejectedKey;
    long rejectUntil;
    Vec3 center;
    boolean enabled = true;
    long lastTick = Long.MIN_VALUE, nextScan, nextFind, blockedSince = Long.MIN_VALUE, unsolvedSince = Long.MIN_VALUE, shots;
    int scanCursor;
    String status = "等待车体与武器站";

    GroundIfvCombatState(ServerLevel level, long shipId, BlockPos core, long now) {
        this.level = level;
        this.shipId = shipId;
        this.core = core.immutable();
        this.createdAt = now;
        this.terrain = GroundTacSight.of(level);
        this.sight = terrain == null ? null : new GroundOpticalSight(level, terrain);
        this.nextScan = now + Math.floorMod(shipId, 4);
    }

    void clearTarget(String reason) {
        target = null;
        gate.clear();
        contact.clear();
        blockedSince = Long.MIN_VALUE;
        unsolvedSince = Long.MIN_VALUE;
        status = reason;
        if (gun != null) gun.ceaseFire();
    }

    String describe() {
        return "八轮步战车 船" + shipId + " " + (enabled ? "战斗开启" : "战斗关闭") + "；" + status
                + "；目标 " + (target == null ? "无" : target.key()) + "；机炮弹 " + (gun == null ? "待连接" : gun.ammo())
                + "；本次已发 " + shots + "；索敌 " + (int) GroundIfvCombat.RANGE + "m";
    }
}
