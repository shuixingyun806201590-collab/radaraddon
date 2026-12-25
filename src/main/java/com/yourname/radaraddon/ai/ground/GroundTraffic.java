package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/** Friendly AI traffic. Server-thread snapshot owned and discarded by its pilot. */
final class GroundTraffic {
    private static final double GAP = 5, REACTION = .30;
    private Object dimension;
    private int side;
    private long tick;
    private WheelVec center;
    private double hx, hy, hz;
    private double x, y, z, fx, fz, length, width, height, vx, vz, yawRate, decel;
    private long refreshAt;

    boolean needsBounds(Object dim, int team, long now) {
        return side != team || dimension != dim || now < tick || now >= refreshAt;
    }

    // VS stores inclusive voxel coordinates. Keep the geometric centre separate from
    // the moving centre of mass; a super-heavy hull need not be symmetric around it.
    void bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        hx = (maxX - minX + 1) * .5;
        hy = (maxY - minY + 1) * .5;
        hz = (maxZ - minZ + 1) * .5;
        center = new WheelVec(minX + hx, minY + hy, minZ + hz);
    }

    void observe(Object dim, int team, long now, WheelBodyState b, GroundState s, GroundModel model) {
        if (needsBounds(dim, team, now)) refreshAt = now + (center == null ? 1 : 20);
        dimension = dim;
        tick = now;
        side = team;
        fx = Math.sin(s.yaw());
        fz = -Math.cos(s.yaw());
        WheelVec c = center == null ? b.com() : b.toWorld(center);
        x = c.x; y = c.y; z = c.z;
        vx = b.vel().x; vz = b.vel().z;
        yawRate = s.yawRate();
        decel = Math.max(.5, Math.min(2, .65 * model.brakeDecel));
        // Project roll and pitch onto both horizontal axes as well.
        var r = b.rot();
        length = Math.max(model.length * .5, projection(r.m00*fx + r.m20*fz, r.m01*fx + r.m21*fz, r.m02*fx + r.m22*fz));
        width = Math.max(model.width * .5, projection(r.m00*fz - r.m20*fx, r.m01*fz - r.m21*fx, r.m02*fz - r.m22*fx));
        height = Math.max(model.height * .5, projection(r.m10, r.m11, r.m12));
    }

    private double projection(double a, double b, double c) {
        return Math.abs(a)*hx + Math.abs(b)*hy + Math.abs(c)*hz;
    }

    private double extent(double nx, double nz) {
        return Math.abs(fx*nx + fz*nz)*length + Math.abs(fx*nz - fz*nx)*width;
    }

    private double stopping(double closing) {
        return closing <= 0 ? 0 : closing * (REACTION + closing / (2 * decel));
    }

    // Largest separating gap on either hull's axes. Parallel columns can pass
    // without a world-aligned bounding box stopping both on diagonal roads.
    double limit(GroundTraffic other, double command, double turn) {
        if (side == 0 || other == this || other.side != side || other.dimension != dimension
                || tick < other.tick || tick - other.tick > 1 || Math.abs(y-other.y) > height+other.height+1)
            return Double.POSITIVE_INFINITY;
        double dx = other.x-x, dz = other.z-z;
        double range = length + width + other.length + other.width + GAP + 3
                + stopping(Math.abs(vx)+Math.abs(vz)) + other.stopping(Math.abs(other.vx)+Math.abs(other.vz));
        if (Math.abs(dx) > range || Math.abs(dz) > range) return Double.POSITIVE_INFINITY;

        double gap = Double.NEGATIVE_INFINITY, nx = 0, nz = 0;
        for (int i=0; i<4; i++) {
            GroundTraffic h = i < 2 ? this : other;
            double ax = i%2 == 0 ? h.fx : -h.fz, az = i%2 == 0 ? h.fz : h.fx;
            double d = dx*ax + dz*az;
            double g = Math.abs(d) - extent(ax,az) - other.extent(ax,az);
            if (g > gap) {
                gap = g;
                nx = d >= 0 ? ax : -ax;
                nz = d >= 0 ? az : -az;
            }
        }
        double along = (fx*nx + fz*nz) * Math.signum(command);
        double closing = vx*nx + vz*nz;
        // Avoid a mutual brake lock when the front vehicle drives away or reverses out.
        if (along < -.01 && closing < .05) return Double.POSITIVE_INFINITY;
        double turnRate = Math.max(Math.abs(yawRate), Math.abs(turn));
        if (along < .01 && closing < .05 && turnRate < .01) return Double.POSITIVE_INFINITY;
        double swing = REACTION * ((length+width)*turnRate + (other.length+other.width)*Math.abs(other.yawRate));
        double space = gap - GAP - .35 - swing - other.stopping(-other.vx*nx - other.vz*nz);
        if (space <= 0) return 0;
        double a = decel * REACTION;
        // Solve d = reaction*v + v²/(2a) in the direction of the separating axis.
        double safe = Math.sqrt(a*a + 2*decel*space) - a;
        if (closing > safe + .1) return 0;
        return along > .01 ? safe / along : Double.POSITIVE_INFINITY;
    }

    GroundDriveOutput apply(GroundPilot own, Iterable<GroundPilot> pilots, GroundDriveOutput out) {
        if (out.brake() >= 1 || (out.left() == 0 && out.right() == 0)) return out;
        double command = (out.left()+out.right())*.5;
        double turn = out.car() ? 0 : Math.min(1, Math.abs(out.left()-out.right()) / own.model().effTrack);
        double cap = Double.POSITIVE_INFINITY;
        for (GroundPilot pilot : pilots) {
            cap = Math.min(cap, limit(pilot.traffic, command, turn));
            if (cap < .2) return own.driver.waitForTraffic(out);
        }
        if (Math.abs(command) <= cap) return out;
        double scale = cap / Math.abs(command);
        return new GroundDriveOutput(out.left()*scale, out.right()*scale, out.brake(), out.status(), out.attempts(),
                out.dist(), out.stuckX(), out.stuckZ(), out.steer());
    }
}
