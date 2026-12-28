package com.yourname.radaraddon.guidance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 一条激光照射源。顶层类，禁止做成 EventBus / Index 内部 record。
 */
public final class LaserIlluminationSnap {

    public static final int HANDHELD = 0;
    public static final int POD = 1;
    /** 机炮吊舱和重机炮武器站。同 IFF 的激光武器都能跟，不限同一艘船。 */
    public static final int GUN = 2;

    public final int source;
    public final int priority;
    public final int iff;
    public final Vec3 aim;
    public final Vec3 operatorPos;
    @Nullable
    public final UUID playerId;
    @Nullable
    public final BlockPos podPos;
    public final long ownerShipId;
    /** Present only on a server EO station return. Never inferred from a nearby entity. */
    @Nullable final UUID stationId;

    public LaserIlluminationSnap(int source, int priority, int iff, Vec3 aim, Vec3 operatorPos,
                                 @Nullable UUID playerId, @Nullable BlockPos podPos, long ownerShipId) {
        this(source, priority, iff, aim, operatorPos, playerId, podPos, ownerShipId, null);
    }
    LaserIlluminationSnap(int source, int priority, int iff, Vec3 aim, Vec3 operatorPos,
                          @Nullable UUID playerId, @Nullable BlockPos podPos, long ownerShipId, @Nullable UUID stationId) {
        this.stationId = stationId;
        this.source = source;
        this.priority = priority;
        this.iff = iff;
        this.aim = aim;
        this.operatorPos = operatorPos;
        this.playerId = playerId;
        this.podPos = podPos == null ? null : podPos.immutable();
        this.ownerShipId = ownerShipId;
    }
}
