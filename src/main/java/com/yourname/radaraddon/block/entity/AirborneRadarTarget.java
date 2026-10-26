package com.yourname.radaraddon.block.entity;

import net.minecraft.world.phys.Vec3;

/**
 * 机载雷达接触。必须独立顶层类：挂在 {@link AirborneRadarBlockEntity} 上的内部 record
 * 会在 Forge ModuleClassLoader 下 CNF（BE tick / 包解码）。
 */
public final class AirborneRadarTarget {
    public final long shipId;
    public final Vec3 pos;
    public final Vec3 vel;
    public final double distance;
    public final boolean jammed;
    public final boolean iffFriend;
    /** AR-1：距上次被波束照到的 tick（0 = 这次刚照到；越大越是外推的记忆点）。 */
    public final int memoryAge;

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend) {
        this(shipId, pos, vel, distance, jammed, iffFriend, 0);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge) {
        this.shipId = shipId;
        this.pos = pos;
        this.vel = vel;
        this.distance = distance;
        this.jammed = jammed;
        this.iffFriend = iffFriend;
        this.memoryAge = Math.max(0, memoryAge);
    }

    public AirborneRadarTarget withMemoryAge(int age) {
        return age == memoryAge ? this : new AirborneRadarTarget(shipId, pos, vel, distance, jammed, iffFriend, age);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed) {
        this(shipId, pos, vel, distance, jammed, false);
    }

    public long shipId() { return shipId; }
    public Vec3 pos() { return pos; }
    public Vec3 vel() { return vel; }
    public double distance() { return distance; }
    public boolean jammed() { return jammed; }
    public boolean iffFriend() { return iffFriend; }
    public int memoryAge() { return memoryAge; }
}
