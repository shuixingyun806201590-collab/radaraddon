package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.network.SiegeFxPacket;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** A clipped tracer or a brief sound cue. No world or entity references. */
final class BattleEffect {
    final SiegeFxPacket cue;
    final double span;
    final int duration;
    final boolean mg, delegated;
    int age;
    private double firstFrame = Double.NaN;

    // Never extend the server ray. Pull off the collision face to avoid coplanar pixels.
    static SiegeFxPacket clip(SiegeFxPacket p, Vec3 hit) {
        if (hit == null) return p;
        double length = p.from().distanceTo(p.to());
        double stop = Math.max(0, Math.min(length, p.from().distanceTo(hit)) - .015);
        Vec3 end = length > 0 ? p.from().lerp(p.to(), stop / length) : p.from();
        return new SiegeFxPacket(SHOT, (p.detail() & ~HIT) | WALL, p.from(), end, p.seed());
    }

    double progress(float partial) {
        double clock = age + partial;
        if (Double.isNaN(firstFrame)) firstFrame = Math.min(clock,.05);
        return Math.max(0, Math.min(1, (clock - firstFrame) / duration));
    }

    Vec3 tail(double t) {
        return point(t - (mg ? 4.5 : 2.8) / Math.max(.1, span));
    }

    BattleEffect(SiegeFxPacket cue) {
        this.cue = cue;
        mg = (cue.detail() & MG) != 0 && cue.type() == SHOT;
        delegated = (cue.detail() & DELEGATED) != 0;
        span = cue.from().distanceTo(cue.to());
        duration = cue.type() == BED ? 11 : Math.max(2, Math.min(7, (int)Math.ceil(span / 24)));
    }

    Vec3 point(double u) {
        return cue.from().lerp(cue.to(), Math.max(0, Math.min(u, 1)));
    }
}
