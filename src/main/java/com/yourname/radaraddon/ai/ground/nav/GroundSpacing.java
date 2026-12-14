package com.yourname.radaraddon.ai.ground.nav;

/** A slow vehicle crowded from the front may make one short, collision-checked
 * reverse move. Never changes the route, the destination or the vehicle's pose. */
public final class GroundSpacing {
    private final GroundDriveIntent out = new GroundDriveIntent();
    private long since = -1, until, retry, previous = -1;
    private double x, z, distance;
    private int blocked;

    public void reset() {
        since = previous = -1;
        until = retry = 0;
    }

    /** Null leaves the current order alone. Only OTHER contacts request space.
     * FRIEND contacts and reservations still veto any unsafe reverse. */
    public GroundDriveIntent step(GroundNavPilot p, GroundNavState own, GroundContact[] traffic,
                                  int count, GroundNavBudget budget, long now) {
        if (previous >= 0 && (now < previous || now - previous > 2)) reset();
        previous = now;
        if (now < retry) return null;
        double gap = Double.POSITIVE_INFINITY;
        double fx = Math.sin(own.heading), fz = Math.cos(own.heading);
        for (int i = 0; i < count; i++) {
            GroundContact c = traffic[i];
            if (c.kind != GroundContact.OTHER) continue;
            double dx = c.x - own.x, dz = c.z - own.z;
            double forward = dx * fx + dz * fz;
            double side = Math.abs(dx * fz - dz * fx);
            double free = forward - p.rules.halfLength - c.radius;
            if (forward <= 0 || side > p.rules.halfWidth + c.radius || free > 9 || free >= gap) continue;
            if (p.map.ensureDerivedAt(own.x, own.z, budget) && p.map.ensureDerivedAt(c.x, c.z, budget)
                    && p.map.lineClear(own.x, own.z, c.x, c.z, 1)) gap = free;
        }
        if (until == 0) {
            if (gap > 3.5 || Math.abs(own.speed) > 1.5) {
                since = -1;
                return null;
            }
            if (since < 0) since = now;
            if (now - since < 5) return null;
            x = own.x;
            z = own.z;
            distance = Math.min(8.0, 9.0 - gap);
            until = now + 110;
            blocked = 0;
            p.intent.stop("spacing", false);
        }
        p.follower.touchProgress(budget.tick);
        double left = distance - Math.hypot(own.x - x, own.z - z);
        if (now >= until || left <= 1.2 || gap >= 9.0) {
            since = -1;
            until = 0;
            retry = now + 40;
            out.stop("spacing-done", false);
        } else if (own.speed > 0.25 || !budget.localLeft()) {
            out.stop("spacing-brake", true);
        } else {
            double bx = own.x - fx * left, bz = own.z - fz * left;
            p.map.viewTeam = p.team;
            if (!p.map.ensureDerivedAt(bx, bz, budget)) {
                out.stop("spacing-wait", true);
            } else {
                p.local.separating = true;
                try {
                    p.local.decide(own, bx, bz, own.heading, 0.0, 2.5, null, p.map, traffic, count,
                            p.reservations, p.id, p.priority, budget, out);
                } finally {
                    p.local.separating = false;
                }
                if (out.mode == GroundDriveIntent.DRIVE) {
                    blocked = 0;
                    out.why = "spacing-reverse";
                    if (p.reservations != null) p.reservations.publish(p.id, p.priority, budget.tick, p.local.dt,
                            p.local.bestX, p.local.bestZ, p.local.bestCount);
                    return out;
                }
                // A persistent rear obstruction hands control back to normal route finding.
                if (++blocked >= 10) until = now;
            }
        }
        if (p.reservations != null) {
            p.local.bestX[0] = own.x;
            p.local.bestZ[0] = own.z;
            p.reservations.publish(p.id, p.priority, budget.tick, p.local.dt, p.local.bestX, p.local.bestZ, 1);
        }
        return out;
    }
}
