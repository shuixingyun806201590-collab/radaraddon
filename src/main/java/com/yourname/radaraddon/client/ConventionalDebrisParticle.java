package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Only the retained hot orange fragments; cooling never turns them into dark chunks. */
public final class ConventionalDebrisParticle {
    Vec3 pos, previous, velocity;
    final double size, seed;
    final boolean secondary;
    double age, end, fadeTicks=10;
    boolean impactEmitted, wet;
    ConventionalDebrisParticle(Vec3 pos, Vec3 velocity, double size, double life, double seed, boolean secondary) {
        this.pos=pos;this.previous=pos;this.velocity=velocity;this.size=size;
        this.end=life;this.seed=seed;this.secondary=secondary;
    }
    double alpha(double partial) {
        double t=age+partial;
        return ConventionalShockwaveBurst.smooth(t/.35)*ConventionalShockwaveBurst.smooth((end-t)/fadeTicks);
    }
    void retire(double ticks) { end=Math.min(end,age+ticks);fadeTicks=Math.min(fadeTicks,ticks); }
}
