package com.yourname.radaraddon.client.director;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Two-tick cadence. Geometry operates solely on the current bounded samples, never the world. */
final class DirectorSenses {
    static final int STEP = 2;
    // Keep the geometry sampler independent of the Forge client and its render session.
    static final int VEHICLE_RADIUS = 224;
    static final int VEHICLE_RADIUS_SQ = VEHICLE_RADIUS * VEHICLE_RADIUS;
    private static final double COS_CONE = Math.cos(Math.toRadians(6));
    private final Consumer<CaptureEvent> events;
    private final Map<String,Integer> lastPass = new HashMap<>();
    private final Map<String,Integer> lastLine = new HashMap<>();
    private final CaptureActor[] group = new CaptureActor[64];
    private final boolean[] grouped = new boolean[64];
    private List<CaptureActor> previous = List.of();
    private CaptureActor prevSource;
    private int lastTick = -STEP;
    private int focusSince, priorityUntil = -1;
    private String focus;
    private long priorityShip;

    DirectorSenses(Consumer<CaptureEvent> events) {
        this.events = events;
    }

    long priorityShip(int t) {
        return t <= priorityUntil ? priorityShip : 0;
    }

    void sample(int t, CaptureActor source, List<CaptureActor> actors, double ex, double ey, double ez,
                double lookX, double lookY, double lookZ) {
        if (t % STEP != 0) return;
        if (prevSource == null || !source.id().equals(prevSource.id()) || t != lastTick + STEP) {
            focus = null;
            priorityUntil = -1;
            previous = List.of();
            lastPass.clear();
        }
        intent(t, source, actors, ex, ey, ez, lookX, lookY, lookZ);
        if (!previous.isEmpty()) passes(t, source, actors);
        formations(t, actors);
        previous = actors;
        prevSource = source;
        lastTick = t;
    }

    private static double alignment(CaptureActor a, double x, double y, double z, double lx, double ly, double lz) {
        double dx = a.x() - x, dy = a.y() - y, dz = a.z() - z;
        double d2 = dx*dx + dy*dy + dz*dz;
        return d2 < 1 || d2 > VEHICLE_RADIUS_SQ ? -1 : (dx*lx + dy*ly + dz*lz) / Math.sqrt(d2);
    }

    private void intent(int t, CaptureActor source, List<CaptureActor> actors,
                        double ex, double ey, double ez, double lx, double ly, double lz) {
        double yaw = Math.toRadians(source.yaw()), pitch = Math.toRadians(source.pitch());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        CaptureActor best = null;
        double score = COS_CONE;
        for (var a : actors) {
            if (!a.kind().equals("ship") || a == source) continue;
            double dot = alignment(a, ex, ey, ez, lx, ly, lz);
            if (!source.kind().equals("player")) {
                dot = Math.max(dot, alignment(a, source.x(), source.y(), source.z(), fx, fy, fz));
            }
            if (dot > score) {
                best = a;
                score = dot;
            }
        }
        if (best == null) {
            focus = null;
        } else if (!best.id().equals(focus)) {
            focus = best.id();
            focusSince = t;
        } else if (t - focusSince >= 8) {
            priorityShip = Long.parseLong(best.id(), 5, best.id().length(), 10);
            priorityUntil = t + 40;
            if (t - focusSince == 8) {
                CaptureActor target = best;
                double confidence = Math.min(1, (score - COS_CONE) / (1 - COS_CONE));
                events.accept(new CaptureEvent(t, "TARGET_INTENT", out -> {
                    out.name("sourceId").value(source.id()).name("targetId").value(target.id())
                            .name("confidence").value(confidence);
                    CaptureEvent.vector(out, "pos", target.x(), target.y(), target.z());
                }));
            }
        }
    }

    private void passes(int t, CaptureActor source, List<CaptureActor> actors) {
        for (var a : actors) {
            if (a == source || (!a.kind().equals("ship") && !a.kind().equals("vehicle"))) continue;
            if (t - lastPass.getOrDefault(a.id(), -100) < 40) continue;
            for (var prior : previous) {
                if (!prior.id().equals(a.id())) continue;
                double x = prior.x() - prevSource.x(), y = prior.y() - prevSource.y(), z = prior.z() - prevSource.z();
                double dx = a.x() - source.x() - x, dy = a.y() - source.y() - y, dz = a.z() - source.z() - z;
                double v2 = dx*dx + dy*dy + dz*dz;
                if (v2 < 0.16) break;
                // Minimize |relative position + u * relative displacement|^2 inside this segment.
                double u = -(x*dx + y*dy + z*dz) / v2;
                if (u < 0 || u > 1) break;
                x += u * dx;
                y += u * dy;
                z += u * dz;
                double distance = Math.sqrt(x*x + y*y + z*z);
                if (distance > 64) break;
                double px = prevSource.x() + u * (source.x() - prevSource.x());
                double py = prevSource.y() + u * (source.y() - prevSource.y());
                double pz = prevSource.z() + u * (source.z() - prevSource.z());
                remember(lastPass, a.id(), t);
                events.accept(new CaptureEvent(lastTick + (int)Math.round(u * STEP), "CPA_PASS", out -> {
                    out.name("sourceId").value(source.id()).name("targetId").value(a.id())
                            .name("minDist").value(distance);
                    CaptureEvent.vector(out, "pos", px, py, pz);
                }));
                break;
            }
        }
    }

    private static void remember(Map<String,Integer> times, String id, int t) {
        if (times.size() >= 128) times.remove(times.keySet().iterator().next());
        times.put(id, t);
    }

    // Connect nearby same-type actors before fitting. A distant unrelated squad should not twist the axis.
    private void formations(int t, List<CaptureActor> actors) {
        int size = Math.min(grouped.length, actors.size());
        java.util.Arrays.fill(grouped, false);
        for (int i = 0; i < size; i++) {
            CaptureActor first = actors.get(i);
            if (grouped[i] || first.kind().equals("projectile")) continue;
            grouped[i] = true;
            group[0] = first;
            int n = 1;
            boolean ship = first.kind().equals("ship");
            for (int a = 0; a < n; a++) {
                var member = group[a];
                for (int j = i + 1; j < size; j++) {
                    if (grouped[j]) continue;
                    var other = actors.get(j);
                    if (!first.type().equals(other.type()) || Math.abs(member.y() - other.y()) > (ship ? 24 : 5)) continue;
                    double dx = member.x() - other.x(), dz = member.z() - other.z();
                    if (dx*dx + dz*dz > (ship ? 64*64 : 24*24)) continue;
                    grouped[j] = true;
                    group[n++] = other;
                }
            }
            if (n >= 3) fitLine(t, n);
        }
    }

    private void fitLine(int t, int n) {
        double x = 0, y = 0, z = 0;
        for (int i = 0; i < n; i++) {
            CaptureActor a = group[i];
            if (t - lastLine.getOrDefault(a.id(), -100) < 100) return;
            x += a.x(); y += a.y(); z += a.z();
        }
        x /= n; y /= n; z /= n;
        double xx = 0, zz = 0, xz = 0;
        for (int i = 0; i < n; i++) {
            double dx = group[i].x() - x, dz = group[i].z() - z;
            xx += dx*dx; zz += dz*dz; xz += dx*dz;
        }
        // Principal eigenvalue must explain at least 94% of horizontal variance.
        if (xx + zz < 1 || Math.hypot(xx - zz, 2*xz) < 0.88 * (xx + zz)) return;
        double angle = Math.atan2(2*xz, xx - zz) / 2;
        double ux = Math.cos(angle), uz = Math.sin(angle), min = 0, max = 0;
        for (int i = 0; i < n; i++) {
            double p = (group[i].x() - x) * ux + (group[i].z() - z) * uz;
            min = Math.min(min, p);
            max = Math.max(max, p);
        }
        if (max - min < 3) return;
        for (int i = 0; i < n; i++) remember(lastLine, group[i].id(), t);
        String kind = switch (group[0].kind()) {
            case "ship" -> "ship_line";
            case "vehicle" -> "vehicle_line";
            default -> "infantry_line";
        };
        double ax = x + ux*min, az = z + uz*min, bx = x + ux*max, bz = z + uz*max, height = y;
        events.accept(new CaptureEvent(t, "FORMATION_CLUSTER", out -> {
            out.name("groupKind").value(kind).name("count").value(n);
            CaptureEvent.vector(out, "axisStart", ax, height, az);
            CaptureEvent.vector(out, "axisEnd", bx, height, bz);
        }));
    }
}
