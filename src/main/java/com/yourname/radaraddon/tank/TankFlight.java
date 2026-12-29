package com.yourname.radaraddon.tank;

import net.minecraft.world.phys.Vec3;

/** One tick per step. No world reads, including while crossing an unloaded column. */
final class TankFlight {
    static final double DRAG = .9995, GRAVITY = .025;
    static final int IGNITION = 6;
    final TankAmmoKind kind;
    final double limit;
    Vec3 position;
    Vec3 velocity;
    double distance;
    int age;

    TankFlight(TankAmmoKind kind, Vec3 muzzle, Vec3 dir, double fuzeRange) {
        this.kind = kind;
        position = muzzle;
        velocity = dir.normalize().scale(kind.speed() * (kind == TankAmmoKind.ATGM ? .5 : 1));
        limit = kind == TankAmmoKind.ATGM ? 1200 :
                kind == TankAmmoKind.HEFRAG && fuzeRange >= 8 ? Math.min(2400, fuzeRange) : 2400;
    }

    void step(Vec3 beam) {
        if (kind == TankAmmoKind.ATGM && age >= IGNITION) {
            Vec3 unit = velocity.normalize();
            if (beam != null) {
                Vec3 aim = beam.subtract(position).normalize();
                // Project the correction onto the tangent plane. A lost or passed beam cannot reverse the missile.
                double dot = unit.dot(aim);
                if (dot > 0) {
                    Vec3 error = aim.subtract(unit.scale(dot));
                    unit = unit.add(error.scale(Math.min(.55, .08 / Math.max(1e-9, error.length())))).normalize();
                }
            }
            velocity = unit.scale(kind.speed());
        }
        double step = Math.min(limit - distance, velocity.length());
        position = position.add(velocity.normalize().scale(step));
        distance += step;
        age++;
        if (kind != TankAmmoKind.ATGM) velocity = velocity.scale(DRAG).add(0, -GRAVITY, 0);
    }

    /** Invert the discrete Euler step, including drag. This is evaluated in world space before compensating hull roll. */
    static Vec3 compensate(TankAmmoKind kind, Vec3 unit, double range) {
        if (range < 1 || kind == TankAmmoKind.ATGM) return unit;
        Vec3 line = unit.scale(range);
        Vec3 compensated = line;
        for (int i = 0; i < 4; i++) {
            double gain = compensated.length() / kind.speed();
            double ticks = Math.log1p(-Math.min(.95, gain * (1 - DRAG))) / Math.log(DRAG);
            compensated = line.add(0, GRAVITY * Math.max(0, ticks - gain) / (1 - DRAG), 0);
        }
        return compensated.normalize();
    }
}
