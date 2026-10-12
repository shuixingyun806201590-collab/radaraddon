package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

/**
 * 投放解算本机状态。必须独立顶层类：挂在 {@link BombReleaseSolver} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（{@code BombReleaseSolver$OwnState}），机载火控 tick 直接打崩服务端。
 */
public final class BombReleaseOwnState {
    public final Vec3 pos;
    public final Vec3 vel;
    public final float headingDeg;
    public final float pitchDeg;
    public final float rollDeg;
    public final float altAgl;

    public BombReleaseOwnState(Vec3 pos, Vec3 vel, float headingDeg, float pitchDeg, float rollDeg, float altAgl) {
        this.pos = pos != null ? pos : Vec3.ZERO;
        this.vel = vel != null ? vel : Vec3.ZERO;
        this.headingDeg = headingDeg;
        this.pitchDeg = pitchDeg;
        this.rollDeg = rollDeg;
        this.altAgl = altAgl;
    }

    public Vec3 pos() {
        return pos;
    }

    public Vec3 vel() {
        return vel;
    }

    public float headingDeg() {
        return headingDeg;
    }

    public float pitchDeg() {
        return pitchDeg;
    }

    public float rollDeg() {
        return rollDeg;
    }

    public float altAgl() {
        return altAgl;
    }
}
