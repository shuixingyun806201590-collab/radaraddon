package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 折线 + 水平圆弧组成的航迹；按弧长均匀采样。
 */
public final class CarrierPath {

    public static final class Sample {
        public final double x, y, z;
        public final float yaw;
        public final float pitch;
        public final float signedCurvature;

        public Sample(double x, double y, double z, float yaw, float pitch, float curv) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.signedCurvature = curv;
        }
    }

    private final double[] x;
    private final double[] y;
    private final double[] z;
    private final double[] cum;
    private final double length;

    private CarrierPath(double[] x, double[] y, double[] z, double[] cum, double length) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.cum = cum;
        this.length = length;
    }

    public double length() {
        return length;
    }

    public boolean isEmpty() {
        return length < 1.0e-3 || x.length < 2;
    }

    public Sample sample(double dist) {
        if (isEmpty()) {
            return new Sample(0, 0, 0, 0, 0, 0);
        }
        double s = Mth.clamp(dist, 0, length);
        int i = 0;
        while (i < cum.length - 2 && cum[i + 1] < s) i++;
        double seg = cum[i + 1] - cum[i];
        float u = seg < 1.0e-6 ? 0f : (float) ((s - cum[i]) / seg);
        double px = Mth.lerp(u, x[i], x[i + 1]);
        double py = Mth.lerp(u, y[i], y[i + 1]);
        double pz = Mth.lerp(u, z[i], z[i + 1]);

        int a = Math.max(0, i - 1);
        int b = Math.min(x.length - 1, i + 2);
        double dx = x[b] - x[a];
        double dy = y[b] - y[a];
        double dz = z[b] - z[a];
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = horiz < 1.0e-6 ? 0f : (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, Math.max(1.0e-6, horiz)));

        float yaw0 = pointYaw(Math.max(0, i - 1));
        float yaw1 = pointYaw(Math.min(x.length - 2, i + 1));
        float dYaw = Mth.wrapDegrees(yaw1 - yaw0);
        double ds = Math.max(1.0e-3, cum[Math.min(cum.length - 1, i + 1)] - cum[Math.max(0, i - 1)]);
        float curv = (float) (Math.toRadians(dYaw) / ds);

        return new Sample(px, py, pz, yaw, pitch, curv);
    }

    public Sample sampleLooped(double dist) {
        if (isEmpty()) return sample(0);
        double s = dist % length;
        if (s < 0) s += length;
        return sample(s);
    }

    private float pointYaw(int i) {
        int j = Math.min(x.length - 1, i + 1);
        double dx = x[j] - x[i];
        double dz = z[j] - z[i];
        if (dx * dx + dz * dz < 1.0e-8 && i > 0) {
            dx = x[i] - x[i - 1];
            dz = z[i] - z[i - 1];
        }
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final List<Vec3> pts = new ArrayList<>();

        public Builder moveTo(Vec3 p) {
            pts.clear();
            pts.add(p);
            return this;
        }

        public Builder lineTo(Vec3 p) {
            if (pts.isEmpty()) {
                pts.add(p);
            } else {
                densifyLine(pts.get(pts.size() - 1), p, 1.25);
            }
            return this;
        }

        public Builder turn(double radius, double turnDeg, double endY, Vec3 headingHint) {
            if (pts.isEmpty()) return this;
            Vec3 start = pts.get(pts.size() - 1);
            Vec3 head = headingHint;
            if (pts.size() >= 2) {
                Vec3 prev = pts.get(pts.size() - 2);
                Vec3 fromSeg = new Vec3(start.x - prev.x, 0, start.z - prev.z);
                if (fromSeg.lengthSqr() > 1.0e-8) {
                    head = fromSeg;
                }
            }
            if (head == null || head.lengthSqr() < 1.0e-8) {
                head = new Vec3(0, 0, 1);
            }
            head = new Vec3(head.x, 0, head.z).normalize();
            Vec3 left = new Vec3(-head.z, 0, head.x);
            boolean leftTurn = turnDeg >= 0;
            double absAng = Math.abs(turnDeg);
            double R = Math.max(4.0, radius);
            Vec3 center = start.add((leftTurn ? left : left.scale(-1)).scale(R));
            Vec3 rel = start.subtract(center);
            int steps = Math.max(12, (int) Math.ceil(absAng / 4.0));
            for (int i = 1; i <= steps; i++) {
                double a = Math.toRadians(turnDeg) * (i / (double) steps);
                double c = Math.cos(a);
                double s = Math.sin(a);
                double rx = rel.x * c - rel.z * s;
                double rz = rel.x * s + rel.z * c;
                double yy = Mth.lerp(i / (double) steps, start.y, endY);
                pts.add(new Vec3(center.x + rx, yy, center.z + rz));
            }
            return this;
        }

        private void densifyLine(Vec3 a, Vec3 b, double step) {
            double dist = a.distanceTo(b);
            int n = Math.max(1, (int) Math.ceil(dist / step));
            for (int i = 1; i <= n; i++) {
                float t = i / (float) n;
                pts.add(new Vec3(
                        Mth.lerp(t, a.x, b.x),
                        Mth.lerp(t, a.y, b.y),
                        Mth.lerp(t, a.z, b.z)));
            }
        }

        public CarrierPath build() {
            if (pts.size() < 2) {
                double[] z1 = {0, 0};
                return new CarrierPath(z1, z1, z1, new double[]{0, 0}, 0);
            }
            int n = pts.size();
            double[] xs = new double[n];
            double[] ys = new double[n];
            double[] zs = new double[n];
            double[] cum = new double[n];
            for (int i = 0; i < n; i++) {
                Vec3 p = pts.get(i);
                xs[i] = p.x;
                ys[i] = p.y;
                zs[i] = p.z;
                if (i > 0) {
                    cum[i] = cum[i - 1] + pts.get(i - 1).distanceTo(p);
                }
            }
            return new CarrierPath(xs, ys, zs, cum, cum[n - 1]);
        }
    }
}
