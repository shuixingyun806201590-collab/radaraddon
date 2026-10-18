package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Cosmetic state survives the pressure front. Positions interpolate between fixed game ticks. */
public final class ConventionalDebrisParticle {
    public static final int CHUNK=0, EMBER=1, DUST=2, WOOD=3, SPARK=4, DROP=5, FOAM=6;
    Vec3 pos, previous, velocity, localRest;
    final int kind;
    final double size, seed;
    final float red, green, blue;
    double age, end, fadeTicks, spin, oldSpin, spinSpeed, heatTicks;
    int hits, restTicks;
    long restShip;
    BlockPos support;
    boolean impactEmitted, wet;
    ConventionalDebrisParticle(Vec3 pos, Vec3 velocity, int kind, double size, double life,
            double seed, float red, float green, float blue) {
        this.pos=pos;this.previous=pos;this.velocity=velocity;this.kind=kind;this.size=size;
        this.end=life;this.seed=seed;this.red=red;this.green=green;this.blue=blue;
        fadeTicks=kind==CHUNK||kind==WOOD?60:kind==EMBER?40:kind==DUST||kind==FOAM?24:8;
        heatTicks=18+12*seed;
        spinSpeed=(seed-.5)*.8;
    }
    double alpha(double partial) {
        double t=age+partial;
        return ConventionalShockwaveBurst.smooth(t/(kind==EMBER||kind==SPARK?.35:2))
                *ConventionalShockwaveBurst.smooth((end-t)/fadeTicks);
    }
    void retire(double ticks) { end=Math.min(end,age+ticks);fadeTicks=Math.min(fadeTicks,ticks); }
}
