package com.yourname.radaraddon.eo;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Server-authoritative ordinary smoke. Client particles never determine extinction. */
public record OpticalSmokeVolume(UUID id, Vec3 center, double radius, long born, long expires, boolean fire) {
    public boolean active(long tick) { return tick >= born && tick < expires; }
    public double opticalDepth(Vec3 a, Vec3 b, OpticalChannel band, long tick) {
        if (!active(tick) || radius <= 0 || a == null || b == null || band == null) return 0;
        double grown = radius * Math.min(1, .25 + (tick - born) / 60.0);
        double fade = Math.min(1, (expires - tick) / 40.0);
        Vec3 delta = b.subtract(a); double length = delta.length(); if (length < 1e-9) return 0;
        Vec3 n = delta.scale(1 / length), rel = a.subtract(center);
        double projection = rel.dot(n), disc = projection * projection - rel.lengthSqr() + grown * grown;
        if (disc <= 0) return 0;
        double root = Math.sqrt(disc);
        double inside = Math.max(0, Math.min(length, -projection + root) - Math.max(0, -projection - root));
        double coefficient = band == OpticalChannel.THERMAL ? .05 : band == OpticalChannel.LASER ? .55 : .45;
        return inside * coefficient * fade * (fire ? .55 : 1);
    }
}
