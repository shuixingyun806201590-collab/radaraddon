package com.yourname.radaraddon;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 活跃导弹索引一条。顶层类，禁止做成 {@link ActiveMissileIndex} 内部 record
 *（该类每 2 tick 从 EventBus 走进来）。
 */
public final class ActiveMissileSnap {
    public final UUID id;
    public final Vec3 pos;
    public final long tick;

    public ActiveMissileSnap(UUID id, Vec3 pos, long tick) {
        this.id = id;
        this.pos = pos;
        this.tick = tick;
    }

    public UUID id() {
        return id;
    }

    public Vec3 pos() {
        return pos;
    }

    public long tick() {
        return tick;
    }
}
