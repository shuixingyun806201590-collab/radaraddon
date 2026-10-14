package com.yourname.radaraddon.client.eo;

/**
 * Image roll for a camera that only has yaw and pitch. Looking straight up or down, a tiny change of the line of
 * sight swings the yaw by up to 180 degrees and the whole picture spun with it. Here the picture's "up" is carried
 * along with the line of sight (no spin through the zenith or nadir) and eased back to a level horizon once the
 * view is clear of the pole. Pure doubles; the roll uses Minecraft's view order Rz(roll)·Rx(pitch)·Ry(yaw+180).
 */
public final class EoViewRoll {
    /** Below this |pitch| a level picture is kept outright. */
    public static final double LEVEL_PITCH = 70.0;
    /** At or above this |pitch| the carried "up" is held; between the two it eases back to level. */
    public static final double HOLD_PITCH = 80.0;
    public static final double EASE_DEG_PER_SECOND = 120.0;

    private double ux, uy, uz, roll;
    private boolean init;

    public void reset() { init = false; roll = 0; }
    public double roll() { return roll; }
    /** Picture up, world frame. */
    public double[] up() { return new double[] {ux, uy, uz}; }
    /** Picture right, world frame (forward × up). */
    public double[] right(double fx, double fy, double fz) {
        return new double[] {fy * uz - fz * uy, fz * ux - fx * uz, fx * uy - fy * ux};
    }

    /** Camera up for Minecraft yaw/pitch with no roll. */
    public static double[] levelUp(double yawDeg, double pitchDeg) {
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        return new double[] {-Math.sin(y) * Math.sin(p), Math.cos(p), Math.cos(y) * Math.sin(p)};
    }

    /**
     * @param f unit line of sight; yawDeg/pitchDeg its Minecraft angles
     * @return roll in degrees for ViewportEvent.ComputeCameraAngles
     */
    public double update(double fx, double fy, double fz, double yawDeg, double pitchDeg, double seconds) {
        double[] u0 = levelUp(yawDeg, pitchDeg);
        double rx = fy * u0[2] - fz * u0[1], ry = fz * u0[0] - fx * u0[2], rz = fx * u0[1] - fy * u0[0];
        double ap = Math.abs(pitchDeg);
        if (!init || ap < LEVEL_PITCH && Math.abs(roll) < 1e-6) {
            ux = u0[0]; uy = u0[1]; uz = u0[2]; roll = 0; init = true;
            return 0;
        }
        // Carry the previous picture up onto the new image plane.
        double d = ux * fx + uy * fy + uz * fz;
        double cx = ux - d * fx, cy = uy - d * fy, cz = uz - d * fz;
        double n = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double theta = n < 1e-9 ? 0 : Math.toDegrees(Math.atan2((cx * rx + cy * ry + cz * rz) / n, (cx * u0[0] + cy * u0[1] + cz * u0[2]) / n));
        double rate = EASE_DEG_PER_SECOND * Math.max(0, Math.min(1, (HOLD_PITCH - ap) / (HOLD_PITCH - LEVEL_PITCH)));
        double step = rate * Math.max(0, Math.min(.25, seconds));
        theta = Math.abs(theta) <= step ? 0 : theta - Math.signum(theta) * step;
        double c = Math.cos(Math.toRadians(theta)), s = Math.sin(Math.toRadians(theta));
        ux = u0[0] * c + rx * s; uy = u0[1] * c + ry * s; uz = u0[2] * c + rz * s;
        roll = theta;
        return roll;
    }

    /**
     * Screen-axis slew of the line of sight with this picture's up/right: mouse right turns the view toward picture
     * right, mouse down toward picture down, whatever the yaw. Returns the new unit direction.
     */
    public double[] slew(double fx, double fy, double fz, double rightDeg, double downDeg) {
        // The picture up of the last frame, laid onto this line of sight's image plane.
        double d = ux * fx + uy * fy + uz * fz;
        double px = ux - d * fx, py = uy - d * fy, pz = uz - d * fz, pn = Math.sqrt(px * px + py * py + pz * pz);
        if (!init || pn < 1e-6) { px = -fx * fy; py = 1 - fy * fy; pz = -fz * fy; pn = Math.sqrt(px * px + py * py + pz * pz); }
        if (pn < 1e-6) { px = 0; py = 0; pz = 1; pn = 1; }
        px /= pn; py /= pn; pz /= pn;
        double rx = fy * pz - fz * py, ry = fz * px - fx * pz, rz = fx * py - fy * px;
        double a = Math.tan(Math.toRadians(Math.max(-12, Math.min(12, rightDeg))));
        double b = Math.tan(Math.toRadians(Math.max(-12, Math.min(12, downDeg))));
        double x = fx + rx * a - px * b, y = fy + ry * a - py * b, z = fz + rz * a - pz * b;
        double n = Math.sqrt(x * x + y * y + z * z);
        return n < 1e-12 ? new double[] {fx, fy, fz} : new double[] {x / n, y / n, z / n};
    }
}
