package com.yourname.radaraddon.limb;

/** Segment swept by a sphere against one collision box. Reuse one workspace for the entire arm. */
final class LimbCapsuleBox {
    private final double[] cuts = new double[8]; // 0, up to six face planes, 1

    /** Keep the smallest signed gap in hit. All inputs use the same orthonormal frame. */
    void test(double ax, double ay, double az, double bx, double by, double bz, double radius,
              double x0, double y0, double z0, double x1, double y1, double z1, boolean fixedStart, double[] hit) {
        double pad = Math.max(0, radius + hit[0]);
        if (Math.min(ax,bx) > x1+pad || Math.max(ax,bx) < x0-pad
                || Math.min(ay,by) > y1+pad || Math.max(ay,by) < y0-pad
                || Math.min(az,bz) > z1+pad || Math.max(az,bz) < z0-pad) return;

        // On each interval the closest feature is fixed, so squared distance is quadratic in t.
        // Unlike sampling along AB, this also sees a thin pane between two clear pivots.
        double dx = bx-ax, dy = by-ay, dz = bz-az;
        int count = planes(1, ax, dx, x0, x1);
        count = planes(count, ay, dy, y0, y1);
        count = planes(count, az, dz, z0, z1);
        cuts[count] = 1;
        double best = Double.POSITIVE_INFINITY, t = 0, nx = 0, ny = 0, nz = 0;
        for (int i=1; i<=count; i++) {
            double lo = cuts[i-1], hi = cuts[i];
            if (hi <= lo) continue;
            double mid = .5*(lo+hi);
            double x = outside(ax+mid*dx, x0, x1), y = outside(ay+mid*dy, y0, y1), z = outside(az+mid*dz, z0, z1);
            double slope = (x==0 ? 0 : dx*dx) + (y==0 ? 0 : dy*dy) + (z==0 ? 0 : dz*dz);
            double u = slope==0 ? mid : Math.max(lo, Math.min(hi, mid-(x*dx+y*dy+z*dz)/slope));
            x = outside(ax+u*dx, x0, x1);
            y = outside(ay+u*dy, y0, y1);
            z = outside(az+u*dz, z0, z1);
            double d2 = x*x+y*y+z*z;
            // Prefer the middle of a flat contact to the first edge, which may have no lever arm.
            if (d2 < best || slope==0 && d2 <= best+1.e-20) {
                t = u; best = d2; nx = x; ny = y; nz = z;
            }
        }
        if (best > 1.e-18) {
            double distance = Math.sqrt(best);
            record(distance-radius, nx/distance, ny/distance, nz/distance, t, fixedStart, hit);
            return;
        }

        // The axis itself touches or cuts the box. Find the least separating translation
        // on the three face normals and the non-degenerate segment x box-edge axes.
        double gap = Math.max(x0-Math.max(ax,bx), Math.min(ax,bx)-x1);
        nx = x0-Math.max(ax,bx) > Math.min(ax,bx)-x1 ? -1 : 1;
        ny = nz = 0;
        double gy = Math.max(y0-Math.max(ay,by), Math.min(ay,by)-y1);
        if (gy > gap) {
            gap = gy; nx = 0; ny = y0-Math.max(ay,by) > Math.min(ay,by)-y1 ? -1 : 1;
        }
        double gz = Math.max(z0-Math.max(az,bz), Math.min(az,bz)-z1);
        if (gz > gap) {
            gap = gz; nx = ny = 0; nz = z0-Math.max(az,bz) > Math.min(az,bz)-z1 ? -1 : 1;
        }
        double normalMotion = nx*dx+ny*dy+nz*dz;
        if (Math.abs(normalMotion) > 1.e-12) t = normalMotion > 0 ? 0 : 1;
        for (int i=0; i<3; i++) {
            double x = i==0 ? 0 : i==1 ? dz : -dy;
            double y = i==0 ? -dz : i==1 ? 0 : dx;
            double z = i==0 ? dy : i==1 ? -dx : 0;
            double length = Math.sqrt(x*x+y*y+z*z);
            if (length < 1.e-12) continue;
            double projection = x*(ax-.5*(x0+x1)) + y*(ay-.5*(y0+y1)) + z*(az-.5*(z0+z1));
            double extent = .5*(Math.abs(x)*(x1-x0)+Math.abs(y)*(y1-y0)+Math.abs(z)*(z1-z0));
            double separation = (Math.abs(projection)-extent)/length;
            if (separation > gap+1.e-10) {
                double factor = projection < 0 ? -1/length : 1/length;
                gap = separation; nx = x*factor; ny = y*factor; nz = z*factor;
                double along = (i==0 ? 0 : ((nx>0 ? x1 : x0)-ax)*dx)
                        + (i==1 ? 0 : ((ny>0 ? y1 : y0)-ay)*dy)
                        + (i==2 ? 0 : ((nz>0 ? z1 : z0)-az)*dz);
                t = Math.max(0, Math.min(1, along/(length*length)));
            }
        }
        record(gap-radius, nx, ny, nz, t, fixedStart, hit);
    }

    private int planes(int count, double a, double d, double lo, double hi) {
        if (Math.abs(d) < 1.e-14) return count;
        for (int j=0; j<2; j++) {
            double u = ((j==0 ? lo : hi)-a)/d;
            if (u<=0 || u>=1) continue;
            int i = count++;
            while (cuts[i-1] > u) {
                cuts[i] = cuts[i-1];
                i--;
            }
            cuts[i] = u;
        }
        return count;
    }

    private static double outside(double p, double lo, double hi) {
        return p < lo ? p-lo : p > hi ? p-hi : 0;
    }

    private static void record(double gap, double x, double y, double z, double t, boolean fixedStart, double[] hit) {
        // The first cap can overlap a stationary mounting post. A constraint right at
        // this pivot is immovable and would mask other hits anywhere on the segment.
        if (gap >= hit[0] || fixedStart && t <= 1.e-8) return;
        hit[0] = gap; hit[1] = x; hit[2] = y; hit[3] = z; hit[4] = t;
    }
}
