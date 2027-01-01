package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

final class DailyPlacement {
    private static final double TURN = Math.PI * (3 - Math.sqrt(5));

    private DailyPlacement() {}

    // First twelve probes cover a tight staging circle. Subsequent probes search open shoulders.
    static Vec3 candidate(Vec3 centre, int index, double reach) {
        if (index <= 0) return centre;
        double inner = Math.min(reach * .40, 32);
        double radius = index < 12 ? inner * Math.sqrt(index / 11.0)
                : inner + (reach - inner) * Math.sqrt(Math.min(1, (index - 11) / 36.0));
        return centre.add(radius * Math.cos(index * TURN), 0, radius * Math.sin(index * TURN));
    }

    static boolean arrived(Vec3 start, Vec3 pos, Vec3 goal) {
        Vec3 delta = goal.subtract(pos).multiply(1, 0, 1);
        if (delta.horizontalDistanceSqr() <= 96 * 96) return true;
        // A fast transport can pass abeam of the gate between two ledger samples.
        Vec3 course = goal.subtract(start).multiply(1, 0, 1).normalize();
        return course.dot(delta) < 0 && Math.abs(course.x * delta.z - course.z * delta.x) <= 180;
    }

    static Vec3 altitude(Vec3 start, int attempt) {
        double y = Math.max(200, Math.min(280, start.y + attempt % 6 * 16));
        Vec3 candidate = candidate(start, attempt / 6 % 48, 96);
        return new Vec3(candidate.x, y, candidate.z);
    }
}
