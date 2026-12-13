package com.yourname.radaraddon.ai.ground.debris;

import java.util.Arrays;
import com.yourname.radaraddon.vehicle.wheel.WheelHeightProbe;

/**
 * Inert thrown turret, using the thrown-wheel path: server rigid-body integration and loaded-world height probes.
 * The actual snapshot's voxel corners provide support and inertia; no cylindrical wheel shape or VS ship is invented.
 * Eight substeps and at most 64 contact constraints bound a tick. Terrain collision is conservative voxel geometry,
 * like wheel debris it does not push players or collide with moving VS hulls. Units are metres and seconds.
 */
public final class TurretDebrisBody {
    public static final int SUBSTEPS = 8, MAX_CONTACTS = 64, ITERATIONS = 6, SAVE_SIZE = 15;
    private static final double G = 9.81, SPEC = .004, SLOP = .002, FRICTION = .7;
    private final double[] points, inverse = new double[9], worldInverse = new double[9], rotation = new double[9];
    private final double[] p = new double[3], v = new double[3], momentum = new double[3], q = {1, 0, 0, 0};
    private final double[][] contacts = new double[MAX_CONTACTS][12];
    private final boolean[] active = new boolean[MAX_CONTACTS];
    private final double[] tmp = new double[4], omega = new double[3];
    private final double radius;
    private double still, top, bottom;
    private boolean asleep;
    private int sleepCheck, contactCount;

    public TurretDebrisBody(double[] points) {
        if (points == null || points.length < 24 || points.length % 3 != 0 || points.length > 512 * 24)
            throw new IllegalArgumentException("turret support count");
        this.points = points.clone();
        double[] inertia = new double[9];
        double r2 = 0;
        for (int i = 0; i < points.length; i += 3) {
            double x = points[i], y = points[i + 1], z = points[i + 2];
            if (!finite(x, y, z) || x*x + y*y + z*z > 32*32) throw new IllegalArgumentException("turret support radius");
            inertia[0] += y*y + z*z; inertia[4] += x*x + z*z; inertia[8] += x*x + y*y;
            inertia[1] -= x*y; inertia[2] -= x*z; inertia[5] -= y*z;
            r2 = Math.max(r2, x*x + y*y + z*z);
        }
        inertia[3] = inertia[1]; inertia[6] = inertia[2]; inertia[7] = inertia[5];
        for (int i = 0; i < 9; i++) inertia[i] /= points.length / 3.0;
        inertia[0] += .05; inertia[4] += .05; inertia[8] += .05;
        invert(inertia, inverse);
        radius = Math.sqrt(r2);
        frame();
    }

    public void launch(double x, double y, double z, double vx, double vy, double vz, double wx, double wy, double wz) {
        if (!finite(x, y, z, vx, vy, vz, wx, wy, wz)) throw new IllegalArgumentException("turret launch");
        p[0] = x; p[1] = y; p[2] = z;
        v[0] = vx; v[1] = vy; v[2] = vz;
        double[] inertia = new double[9]; invert(inverse, inertia);
        multiply(inertia, wx, wy, wz, momentum);
        asleep = false; still = 0;
    }
    public double x() { return p[0]; }
    public double y() { return p[1]; }
    public double z() { return p[2]; }
    public double[] quaternion() { return q.clone(); }
    public boolean asleep() { return asleep; }
    public int contacts() { return contactCount; }
    public double speed() { return norm(v); }
    public double spin() { multiply(worldInverse, momentum[0], momentum[1], momentum[2], omega); return norm(omega); }

    public void moveTo(double x, double y, double z) {
        if (!finite(x, y, z)) return;
        if (x == p[0] && y == p[1] && z == p[2]) return;
        p[0] = x; p[1] = y; p[2] = z; asleep = false; still = 0;
    }

    /** One normal game tick only; callers cannot ask the solver for unbounded catch-up work. */
    public double step(WheelHeightProbe ground) {
        top = p[1] + radius + 1; bottom = p[1] - radius - 2;
        if (asleep) {
            if (++sleepCheck < 10) return 0;
            sleepCheck = 0; frame(); gather(ground, -.03);
            boolean support = false;
            for (int i = 0; i < MAX_CONTACTS; i++) if (active[i] && contacts[i][6] < .05) support = true;
            if (support) return 0;
            asleep = false; still = 0;
        }
        double impact = 0, h = .05 / SUBSTEPS;
        for (int sub = 0; sub < SUBSTEPS; sub++) impact = Math.max(impact, substep(h, ground));
        still = contactCount > 0 && speed() < .08 && spin() < .12 ? still + .05 : 0;
        if (still >= .75) {
            asleep = true; Arrays.fill(v, 0); Arrays.fill(momentum, 0); sleepCheck = 0;
        }
        return impact;
    }

    private double substep(double h, WheelHeightProbe ground) {
        v[1] -= G * h;
        frame(); gather(ground, -SPEC);
        multiply(worldInverse, momentum[0], momentum[1], momentum[2], omega);
        double impact = 0;
        for (int i = 0; i < MAX_CONTACTS; i++) if (active[i]) {
            double[] c = contacts[i]; double vn = normalVelocity(c);
            c[7] = c[8] = c[9] = c[10] = 0;
            c[11] = c[6] < 0 ? c[6] / h : vn < -.8 ? -.15 * vn : 0;
            impact = Math.max(impact, -vn);
        }
        for (int it = 0; it < ITERATIONS; it++) for (int i = 0; i < MAX_CONTACTS; i++) if (active[i]) {
            double[] c = contacts[i];
            double change = (c[11] - normalVelocity(c)) / effectiveMass(c, c[3], c[4], c[5]);
            double accumulated = Math.max(0, c[7] + change);
            change = accumulated - c[7]; c[7] = accumulated;
            impulse(c, c[3] * change, c[4] * change, c[5] * change);
            double ux = v[0] + omega[1]*c[2] - omega[2]*c[1];
            double uy = v[1] + omega[2]*c[0] - omega[0]*c[2];
            double uz = v[2] + omega[0]*c[1] - omega[1]*c[0];
            double un = ux*c[3] + uy*c[4] + uz*c[5];
            double tx = ux - un*c[3], ty = uy - un*c[4], tz = uz - un*c[5];
            double length = Math.sqrt(tx*tx + ty*ty + tz*tz);
            if (length < 1e-9) continue;
            tx /= length; ty /= length; tz /= length;
            double friction = -length / effectiveMass(c, tx, ty, tz);
            double fx = c[8] + friction*tx, fy = c[9] + friction*ty, fz = c[10] + friction*tz;
            double magnitude = Math.sqrt(fx*fx + fy*fy + fz*fz), cap = FRICTION*c[7];
            if (magnitude > cap) { double ratio = cap/magnitude; fx *= ratio; fy *= ratio; fz *= ratio; }
            impulse(c, fx - c[8], fy - c[9], fz - c[10]);
            c[8] = fx; c[9] = fy; c[10] = fz;
        }
        // A wreck settles instead of rocking forever. Air motion retains angular momentum.
        if (contactCount > 0) {
            double drag = Math.exp(-2 * h);
            for (int k = 0; k < 3; k++) momentum[k] *= drag;
            multiply(worldInverse, momentum[0], momentum[1], momentum[2], omega);
        }
        for (int k = 0; k < 3; k++) p[k] += v[k] * h;
        double w = q[0], x = q[1], y = q[2], z = q[3];
        q[0] += -.5*h*(omega[0]*x + omega[1]*y + omega[2]*z);
        q[1] += .5*h*(omega[0]*w + omega[1]*z - omega[2]*y);
        q[2] += .5*h*(omega[1]*w + omega[2]*x - omega[0]*z);
        q[3] += .5*h*(omega[2]*w + omega[0]*y - omega[1]*x);
        double length = norm(q); for (int k = 0; k < 4; k++) q[k] /= length;
        frame(); gather(ground, -SPEC);
        double sx = 0, sy = 0, sz = 0;
        for (int pass = 0; pass < 4; pass++) {
            int best = -1; double depth = SLOP;
            for (int i = 0; i < MAX_CONTACTS; i++) if (active[i]) {
                double[] c = contacts[i]; double d = c[6] - c[3]*sx - c[4]*sy - c[5]*sz;
                if (d > depth) { depth = d; best = i; }
            }
            if (best < 0) break;
            double[] c = contacts[best];
            sx += c[3]*(depth - SLOP*.5); sy += c[4]*(depth - SLOP*.5); sz += c[5]*(depth - SLOP*.5);
        }
        p[0] += sx; p[1] += sy; p[2] += sz;
        return impact;
    }

    private void gather(WheelHeightProbe ground, double minDepth) {
        Arrays.fill(active, false); contactCount = 0;
        for (int i = 0; i < points.length; i += 3) {
            double x = points[i], y = points[i+1], z = points[i+2];
            double rx = rotation[0]*x + rotation[1]*y + rotation[2]*z;
            double ry = rotation[3]*x + rotation[4]*y + rotation[5]*z;
            double rz = rotation[6]*x + rotation[7]*y + rotation[8]*z;
            if (!contact(ground, p[0]+rx, p[1]+ry, p[2]+rz) || tmp[0] <= minDepth) continue;
            // Fixed buckets spread support over the whole cell list, retaining the deepest point in each.
            int bucket = (i / 3) % MAX_CONTACTS; double[] c = contacts[bucket];
            if (active[bucket] && c[6] >= tmp[0]) continue;
            if (!active[bucket]) contactCount++;
            active[bucket] = true;
            c[0] = rx; c[1] = ry; c[2] = rz; c[3] = tmp[1]; c[4] = tmp[2]; c[5] = tmp[3]; c[6] = tmp[0];
        }
    }

    /** Same slope/step-face height-probe rule as WheelDebris, without the wheel-only cylinder edges. */
    private boolean contact(WheelHeightProbe ground, double x, double y, double z) {
        double height = ground.top(x, z, top, bottom);
        if (!Double.isFinite(height)) return false;
        double depth = height - y;
        if (depth <= -SPEC) { tmp[0] = depth; return true; }
        double e = .06, limit = 1.2 * e;
        double xp = finiteHeight(ground.top(x+e, z, top, bottom), height), xm = finiteHeight(ground.top(x-e, z, top, bottom), height);
        double zp = finiteHeight(ground.top(x, z+e, top, bottom), height), zm = finiteHeight(ground.top(x, z-e, top, bottom), height);
        double sx = slope(height, xp, xm, e, limit), sz = slope(height, zp, zm, e, limit);
        double n = Math.sqrt(sx*sx + 1 + sz*sz), nx = -sx/n, ny = 1/n, nz = -sz/n;
        double projected = depth*ny;
        if (depth > 0) for (int d = 0; d < 4; d++) {
            double neighbor = d == 0 ? xp : d == 1 ? xm : d == 2 ? zp : zm;
            if (Math.abs(neighbor-height) <= limit || neighbor >= y) continue;
            double ux = d == 0 ? 1 : d == 1 ? -1 : 0, uz = d == 2 ? 1 : d == 3 ? -1 : 0;
            double lo = 0, hi = e;
            for (int k = 0; k < 10; k++) {
                double mid = (lo+hi)/2, h = ground.top(x+ux*mid, z+uz*mid, top, bottom);
                if (Double.isFinite(h) && h > y) lo = mid; else hi = mid;
            }
            if (hi < projected) { projected = hi; nx = ux; ny = 0; nz = uz; }
        }
        tmp[0] = projected; tmp[1] = nx; tmp[2] = ny; tmp[3] = nz;
        return true;
    }
    private static double finiteHeight(double v, double fallback) { return Double.isFinite(v) ? v : fallback; }
    private static double slope(double center, double plus, double minus, double e, double limit) {
        boolean p = Math.abs(plus-center) <= limit, m = Math.abs(minus-center) <= limit;
        return p && m ? (plus-minus)/(2*e) : p ? (plus-center)/e : m ? (center-minus)/e : 0;
    }
    private double normalVelocity(double[] c) {
        return (v[0]+omega[1]*c[2]-omega[2]*c[1])*c[3] + (v[1]+omega[2]*c[0]-omega[0]*c[2])*c[4]
                + (v[2]+omega[0]*c[1]-omega[1]*c[0])*c[5];
    }
    private double effectiveMass(double[] c, double x, double y, double z) {
        double cx = c[1]*z-c[2]*y, cy = c[2]*x-c[0]*z, cz = c[0]*y-c[1]*x;
        double ix = worldInverse[0]*cx+worldInverse[1]*cy+worldInverse[2]*cz;
        double iy = worldInverse[3]*cx+worldInverse[4]*cy+worldInverse[5]*cz;
        double iz = worldInverse[6]*cx+worldInverse[7]*cy+worldInverse[8]*cz;
        return 1 + cx*ix + cy*iy + cz*iz;
    }
    private void impulse(double[] c, double x, double y, double z) {
        v[0] += x; v[1] += y; v[2] += z;
        momentum[0] += c[1]*z-c[2]*y; momentum[1] += c[2]*x-c[0]*z; momentum[2] += c[0]*y-c[1]*x;
        multiply(worldInverse, momentum[0], momentum[1], momentum[2], omega);
    }
    private void frame() {
        double w=q[0], x=q[1], y=q[2], z=q[3];
        rotation[0]=1-2*(y*y+z*z); rotation[1]=2*(x*y-w*z); rotation[2]=2*(x*z+w*y);
        rotation[3]=2*(x*y+w*z); rotation[4]=1-2*(x*x+z*z); rotation[5]=2*(y*z-w*x);
        rotation[6]=2*(x*z-w*y); rotation[7]=2*(y*z+w*x); rotation[8]=1-2*(x*x+y*y);
        for (int row=0;row<3;row++) for(int col=0;col<3;col++) {
            double value=0;
            for(int a=0;a<3;a++) for(int b=0;b<3;b++) value+=rotation[3*row+a]*inverse[3*a+b]*rotation[3*col+b];
            worldInverse[3*row+col]=value;
        }
    }
    private static void multiply(double[] m,double x,double y,double z,double[] out) {
        out[0]=m[0]*x+m[1]*y+m[2]*z; out[1]=m[3]*x+m[4]*y+m[5]*z; out[2]=m[6]*x+m[7]*y+m[8]*z;
    }
    private static void invert(double[] a, double[] out) {
        double determinant=a[0]*(a[4]*a[8]-a[5]*a[7])-a[1]*(a[3]*a[8]-a[5]*a[6])+a[2]*(a[3]*a[7]-a[4]*a[6]);
        if (!(determinant>1e-10) || !Double.isFinite(determinant)) throw new IllegalArgumentException("turret inertia");
        out[0]=(a[4]*a[8]-a[5]*a[7])/determinant; out[1]=(a[2]*a[7]-a[1]*a[8])/determinant; out[2]=(a[1]*a[5]-a[2]*a[4])/determinant;
        out[3]=(a[5]*a[6]-a[3]*a[8])/determinant; out[4]=(a[0]*a[8]-a[2]*a[6])/determinant; out[5]=(a[2]*a[3]-a[0]*a[5])/determinant;
        out[6]=(a[3]*a[7]-a[4]*a[6])/determinant; out[7]=(a[1]*a[6]-a[0]*a[7])/determinant; out[8]=(a[0]*a[4]-a[1]*a[3])/determinant;
    }
    private static double norm(double[] a) { double n=0; for(double x:a)n+=x*x; return Math.sqrt(n); }
    private static boolean finite(double... values) { for(double value:values)if(!Double.isFinite(value))return false;return true; }
    public double[] save() {
        return new double[]{p[0],p[1],p[2],v[0],v[1],v[2],q[0],q[1],q[2],q[3],momentum[0],momentum[1],momentum[2],still,asleep?1:0};
    }
    public boolean load(double[] a) {
        if(a==null || a.length!=SAVE_SIZE || !finite(a))return false;
        double n=Math.sqrt(a[6]*a[6]+a[7]*a[7]+a[8]*a[8]+a[9]*a[9]);
        if(n<1e-9 || Math.abs(a[0])>3e7 || Math.abs(a[2])>3e7 || Math.abs(a[1])>1e6 || a[13]<0 || a[13]>60)return false;
        if(a[3]*a[3]+a[4]*a[4]+a[5]*a[5]>10000)return false;
        for(int i=0;i<3;i++){p[i]=a[i];v[i]=a[3+i];momentum[i]=a[10+i];}
        for(int i=0;i<4;i++)q[i]=a[6+i]/n;
        still=a[13];asleep=a[14]>.5;frame();
        return spin()<20;
    }
}
