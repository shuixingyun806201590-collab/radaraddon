package com.yourname.radaraddon.campaign;

/** Horizontal distances in blocks. Clearance is measured between hulls, not VS origins. */
final class ArmorSpacing {
    private ArmorSpacing() {}

    // Eight directions around the hull. A corner, opposed walls or several obstacles
    // qualify, while a single tree, pillar or distant building does not.
    static boolean covered(int mask) {
        mask &= 255;
        int across = (mask >>> 4) | (mask << 4);
        int corner = (mask >>> 2) | (mask << 6);
        return Integer.bitCount(mask) >= 3 || (mask & (across | corner)) != 0;
    }

    static double gap(boolean covered) {
        return covered ? 5.0 : 50.0;
    }

    // Width projected on the line of fire can grow while a stopped hull
    // pivots. Start the tangent leg before that sweep consumes the hard gap.
    static double maneuverRoom(double clearance, boolean covered) {
        return clearance - gap(covered) - (covered ? 1.5 : 3);
    }

    static double extent(double dx, double dz, double minX, double maxX, double minZ, double maxZ) {
        return Math.max(0, dx * (dx > 0 ? maxX : minX) + dz * (dz > 0 ? maxZ : minZ));
    }

    static double brake(double speed, double otherClosing, double deceleration) {
        double v = Math.max(0, speed);
        double a = Math.max(0.5, Math.min(2.0, deceleration * 0.65));
        return 1.5 + 0.35 * v + v * v / (2 * a)
                + Math.max(0, otherClosing) * Math.min(1.5, 0.35 + v / a);
    }

    static boolean hold(double available, double braking, boolean holding) {
        return available <= braking + (holding ? 5 : 0);
    }

    // Arrest inward momentum only. A hull at rest can pivot and leave
    // tangentially, even if an opponent already entered the exclusion zone.
    static boolean mustBrake(double available, double braking, double closing, boolean holding) {
        return closing > .35 && hold(available, braking, holding);
    }

    static boolean cut(double available, double braking, boolean covered, boolean cutting) {
        return available <= Math.max(braking + 5, covered ? 11 : 22) + (cutting ? 9 : 0);
    }

    static double forward(double available, boolean cut, boolean covered) {
        if (!cut) return Math.min(step(available), Math.max(0, available - (covered ? 5 : 12)));
        return Math.max(covered ? -5 : -9, Math.min(covered ? 4 : 9, (available - (covered ? 5 : 12)) * .65));
    }

    // Choose the tangent leading back into this tank's lane, accounting
    // for the changing bearing to a moving or newly selected opponent.
    static int returnLeg(double offset, double alignment, int flank, boolean covered) {
        if (Math.abs(offset) < (covered ? 6 : 12) || Math.abs(alignment) < .2) return flank;
        return offset * alignment > 0 ? -1 : 1;
    }

    static double lateral(double wing, int flank, boolean cut, boolean covered, int failures) {
        if (cut) return flank * (covered ? 10 : 19);
        if (failures > 0) return flank * (6 + 4 * ((failures-1)/2));
        return wing * (covered ? 5 : 11);
    }

    static double step(double available) {
        return Math.max(0, Math.min(36, available - 1));
    }
}
