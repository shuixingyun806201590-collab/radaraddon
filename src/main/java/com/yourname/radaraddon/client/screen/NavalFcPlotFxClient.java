package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.navalfc.NavalFcPlotArc;
import com.yourname.radaraddon.navalfc.NavalFcPlotLaser;
import com.yourname.radaraddon.navalfc.NavalFcPlotShell;
import com.yourname.radaraddon.network.NavalFcPlotFxPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 客户端最近一份 PPI 附加层。独立顶层类。 */
public final class NavalFcPlotFxClient {

    private static final int PERSIST = 80;
    private static final float[] persistX = new float[PERSIST];
    private static final float[] persistZ = new float[PERSIST];
    private static final long[] persistAt = new long[PERSIST];
    private static int persistI;

    private static NavalFcPlotFxPacket last;
    private static List<NavalFcPlotArc> heldArcs = List.of();
    private static int selectedShellId;
    private static long recvMs;

    private NavalFcPlotFxClient() {}

    public static void accept(NavalFcPlotFxPacket pkt) {
        last = pkt;
        recvMs = System.currentTimeMillis();
        if (pkt != null && pkt.arcs != null && !pkt.arcs.isEmpty()) {
            heldArcs = pkt.arcs;
        }
        if (selectedShellId != 0 && pkt != null && pkt.shells != null && !pkt.shells.isEmpty()) {
            boolean found = false;
            for (NavalFcPlotShell s : pkt.shells) {
                if (s.id == selectedShellId) {
                    found = true;
                    break;
                }
            }
            if (!found) selectedShellId = 0;
        }
    }

    public static void clear() {
        last = null;
        heldArcs = List.of();
        selectedShellId = 0;
        recvMs = 0L;
        Arrays.fill(persistAt, 0L);
        persistI = 0;
    }

    public static void selectShell(int id) {
        selectedShellId = id;
    }

    public static int selectedShellId() {
        return selectedShellId;
    }

    public static void stamp(float x, float z) {
        persistX[persistI] = x;
        persistZ[persistI] = z;
        persistAt[persistI] = System.currentTimeMillis();
        persistI = (persistI + 1) % PERSIST;
    }

    public static void drawPersist(GuiGraphics g, NavalFcCicPlot plot) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < PERSIST; i++) {
            if (persistAt[i] == 0L) continue;
            float age = (now - persistAt[i]) / 1100f;
            if (age < 0f || age > 1f) continue;
            int sx = plot.px(persistX[i]);
            int sz = plot.pz(persistZ[i]);
            if (!plot.onDisk(sx, sz, 2)) continue;
            int a = (int) ((1f - age) * (1f - age) * 0x70);
            g.fill(sx, sz, sx + 2, sz + 2, (a << 24) | 0x00E8A830);
        }
    }

    public static NavalFcPlotFxPacket raw() {
        return last;
    }

    public static List<NavalFcPlotArc> arcs() {
        if (last != null && last.arcs != null && !last.arcs.isEmpty()) return last.arcs;
        return heldArcs;
    }

    public static List<NavalFcPlotLaser> lasers() {
        return last == null || last.lasers == null ? List.of() : last.lasers;
    }

    public static float headingDeg() {
        return last == null ? 0f : last.headingDeg;
    }

    public static NavalFcPlotArc pickArc() {
        List<NavalFcPlotArc> arcs = arcs();
        NavalFcPlotArc best = null;
        for (NavalFcPlotArc a : arcs) {
            if (a.green) return a;
            if (best == null) best = a;
        }
        return best;
    }

    public static NavalFcPlotShell selectedShell() {
        if (selectedShellId == 0) return null;
        for (NavalFcPlotShell s : shellsNow()) {
            if (s.id == selectedShellId) return s;
        }
        return null;
    }

    /** 右栏 RH：点中弹体用该发轨迹+余程，否则锁住上一发 GREEN 解算。 */
    public static NavalFcPlotArc rhArc() {
        NavalFcPlotShell sel = selectedShell();
        if (sel != null) return rhFromShell(sel, matchArc(sel));
        return pickArc();
    }

    public static List<NavalFcPlotShell> shellsNow() {
        if (last == null || last.shells == null || last.shells.isEmpty()) return List.of();
        if (recvMs > 0L && System.currentTimeMillis() - recvMs > 2500L) return List.of();
        float dt = (System.currentTimeMillis() - recvMs) / 50f;
        if (dt < 0f) dt = 0f;
        if (dt > 8f) dt = 8f;
        List<NavalFcPlotShell> out = new ArrayList<>(last.shells.size());
        for (NavalFcPlotShell s : last.shells) {
            if (deadShell(s)) continue;
            NavalFcPlotShell c = new NavalFcPlotShell();
            c.id = s.id;
            double spd = speed(s);
            if (dt >= 0.05f && spd >= 0.04) {
                c.x = s.x + s.vx * dt;
                c.y = s.y + s.vy * dt;
                c.z = s.z + s.vz * dt;
            } else {
                c.x = s.x;
                c.y = s.y;
                c.z = s.z;
            }
            c.vx = s.vx;
            c.vy = s.vy;
            c.vz = s.vz;
            c.trailX = s.trailX;
            c.trailY = s.trailY;
            c.trailZ = s.trailZ;
            c.age = s.age;
            c.maxAge = s.maxAge;
            c.kind = s.kind;
            out.add(c);
        }
        return out;
    }

    /** 到 cue 的运动学 TTI（秒）。0=已停/落地，负值=无法估计。不要用实体寿命。 */
    public static float ttiSec(NavalFcPlotShell s, Vec3 cue) {
        if (s == null) return -1f;
        double spd = speed(s);
        boolean longLife = s.kind == NavalFcPlotShell.KIND_MSL || s.kind == NavalFcPlotShell.KIND_ROCKET;
        if (spd < 0.04) return 0f;
        if (cue != null) {
            double dx = cue.x - s.x;
            double dy = cue.y - s.y;
            double dz = cue.z - s.z;
            double rem = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double closing = (dx * s.vx + dy * s.vy + dz * s.vz) / spd;
            if (closing > 0.04) {
                return (float) (rem / (closing * 20.0));
            }
            return (float) (rem / (spd * 20.0));
        }
        if (longLife) return -1f;
        if (s.maxAge > 0) return Math.max(0f, (s.maxAge - s.age) / 20f);
        return -1f;
    }

    public static double speed(NavalFcPlotShell s) {
        if (s == null) return 0;
        return Math.sqrt(s.vx * s.vx + s.vy * s.vy + s.vz * s.vz);
    }

    private static boolean deadShell(NavalFcPlotShell s) {
        if (s == null) return true;
        if (s.kind != NavalFcPlotShell.KIND_MSL && s.kind != NavalFcPlotShell.KIND_ROCKET) return false;
        return s.age > 80 && speed(s) < 0.04;
    }

    private static NavalFcPlotArc matchArc(NavalFcPlotShell s) {
        NavalFcPlotArc best = null;
        double bestD = 90 * 90;
        for (NavalFcPlotArc a : arcs()) {
            int n = a.n();
            for (int i = 0; i < n; i++) {
                double dx = a.x[i] - s.x;
                double dz = a.z[i] - s.z;
                double d = dx * dx + dz * dz;
                if (d < bestD) {
                    bestD = d;
                    best = a;
                }
            }
        }
        return best;
    }

    private static NavalFcPlotArc rhFromShell(NavalFcPlotShell s, NavalFcPlotArc hint) {
        if (hint != null && hint.n() >= 2) {
            return hint;
        }
        int tn = Math.min(NavalFcPlotShell.MAX_TRAIL, s.trailN());
        int extra = 20;
        float[] xs = new float[tn + 1 + extra];
        float[] ys = new float[tn + 1 + extra];
        float[] zs = new float[tn + 1 + extra];
        int n = 0;
        for (int i = 0; i < tn; i++) {
            xs[n] = s.trailX[i];
            ys[n] = s.trailY[i];
            zs[n] = s.trailZ[i];
            n++;
        }
        xs[n] = s.x;
        ys[n] = s.y;
        zs[n] = s.z;
        n++;
        double px = s.x, py = s.y, pz = s.z;
        double vx = s.vx, vy = s.vy, vz = s.vz;
        double g = FireControlSolver.DEFAULT_GRAVITY;
        double drag = FireControlSolver.DEFAULT_DRAG;
        float floor = tn > 0 ? s.trailY[0] - 24f : s.y - 80f;
        for (int i = 0; i < extra; i++) {
            double spd = Math.sqrt(vx * vx + vy * vy + vz * vz);
            double fx = 0, fy = g, fz = 0;
            if (spd > 1e-6) {
                double mag = Math.min(drag, spd);
                fx -= vx / spd * mag;
                fy -= vy / spd * mag;
                fz -= vz / spd * mag;
            }
            px += vx + 0.5 * fx;
            py += vy + 0.5 * fy;
            pz += vz + 0.5 * fz;
            vx += fx;
            vy += fy;
            vz += fz;
            xs[n] = (float) px;
            ys[n] = (float) py;
            zs[n] = (float) pz;
            n++;
            if (py < floor) break;
        }
        NavalFcPlotArc a = new NavalFcPlotArc();
        a.x = Arrays.copyOf(xs, n);
        a.y = Arrays.copyOf(ys, n);
        a.z = Arrays.copyOf(zs, n);
        a.muzzleX = tn > 0 ? s.trailX[0] : s.x;
        a.muzzleY = tn > 0 ? s.trailY[0] : s.y;
        a.muzzleZ = tn > 0 ? s.trailZ[0] : s.z;
        a.splashX = a.x[n - 1];
        a.splashY = a.y[n - 1];
        a.splashZ = a.z[n - 1];
        a.rangeM = (float) Math.hypot(a.splashX - a.muzzleX, a.splashZ - a.muzzleZ);
        float tti = ttiSec(s, new Vec3(a.splashX, a.splashY, a.splashZ));
        a.tofSec = tti >= 0f ? tti : extra / 20f;
        a.pitchDeg = (float) Math.toDegrees(Math.atan2(s.vy, Math.hypot(s.vx, s.vz)));
        a.green = true;
        return a;
    }
}
