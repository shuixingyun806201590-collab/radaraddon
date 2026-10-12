package com.yourname.radaraddon.block.entity;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * 机载雷达在途弹。必须独立顶层类，禁止挂在 BE 上当内部 record。
 */
public final class AirborneMissileTrack {
    public final UUID id;
    public final Vec3 pos;
    public final Vec3 vel;
    public final double distance;
    public final boolean friendly;
    public final long targetShip;
    public final boolean seekerActive;
    /** 还锁着目标时的瞄准点。脱锁后为 null，雷达上不画线。 */
    public final Vec3 aim;

    public AirborneMissileTrack(UUID id, Vec3 pos, Vec3 vel, double distance,
                                boolean friendly, long targetShip, boolean seekerActive, Vec3 aim) {
        this.id = id;
        this.pos = pos;
        this.vel = vel;
        this.distance = distance;
        this.friendly = friendly;
        this.targetShip = targetShip;
        this.seekerActive = seekerActive;
        this.aim = aim;
    }

    public UUID id() { return id; }
    public Vec3 pos() { return pos; }
    public Vec3 vel() { return vel; }
    public double distance() { return distance; }
    public boolean friendly() { return friendly; }
    public long targetShip() { return targetShip; }
    public boolean seekerActive() { return seekerActive; }
    public Vec3 aim() { return aim; }
    public boolean guided() { return aim != null; }
}
