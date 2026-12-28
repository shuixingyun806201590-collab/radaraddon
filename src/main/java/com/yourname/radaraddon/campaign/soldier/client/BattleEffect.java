package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.network.SiegeFxPacket;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** A clipped tracer or a purely visual parabolic shell. No world or entity references. */
final class BattleEffect {
    final SiegeFxPacket cue;
    final double span, lift;
    final int duration;
    final boolean mg, delegated;
    int age;

    BattleEffect(SiegeFxPacket cue) {
        this.cue = cue;
        mg = (cue.detail() & MG) != 0 && cue.type() == SHOT;
        delegated = (cue.detail() & DELEGATED) != 0;
        span = cue.from().distanceTo(cue.to());
        lift = switch (cue.type()) {
            case MORTAR -> 39 + (cue.seed() & 7);
            case DISTANT -> 25 + (cue.seed() & 7);
            default -> 0;
        };
        duration = switch (cue.type()) {
            case MORTAR -> 45;
            case DISTANT -> 38;
            case BED -> 11;
            default -> Math.max(2, Math.min(7, (int)Math.ceil(span / 24)));
        };
    }

    Vec3 point(double u) {
        u = Math.max(0, Math.min(u, 1));
        Vec3 p = cue.from().lerp(cue.to(), u);
        return lift == 0 ? p : p.add(0, 4 * lift * u * (1 - u), 0);
    }
}
