package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewSightRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * User 11-19 ("炮镜和炮不像是同轴的"): the gun-bore mark - where the round would go now, from this client's own gun entity: the
 * barrel's direction less the offset it had from the line of sight when the server last reported it laid at this range
 * (superelevation, the eye's parallax at that range, lead: {@link CrewSightRules#laidOffset}); laid, the mark sits on the
 * reticle; while the gun still turns after the mouse it shows where the gun is. Before any lay at the range: the breech
 * round's superelevation. User 11-19 ("没有命中黄色的圈"): with a predicted impact ({@link CrewImpactMark}) the mark is that
 * point. Drawn when off by more than {@link CrewSightRules#BORE_MARK_DEG} or laid. Also third person's marker ({@link #screen}).
 * Client only. Top-level.
 */
public final class CrewBoreMark {
    private CrewBoreMark() {}

    /**
     * A world point on the screen of a camera at {@code eye} looking along {@code f} (unit; roll 0) with vertical FOV
     * {@code fovDeg}: {x, y, depth} in GUI units; null if behind the camera.
     */
    @Nullable
    static double[] screen(Vec3 eye, Vec3 f, Vec3 p, double fovDeg, int w, int h) {
        Vec3 v = p.subtract(eye);
        double[] cam = CrewGunRules.worldAngles(new double[]{f.x, f.y, f.z});
        double[] r = cam == null ? null : CrewGunRules.dir(cam[0] + 90, 0);
        if (r == null) return null;
        Vec3 right = new Vec3(r[0], r[1], r[2]), up = right.cross(f);
        double depth = v.dot(f);
        if (!(depth > 1e-3)) return null;
        double k = (h / 2.0) / Math.tan(Math.toRadians(fovDeg) / 2.0);
        return new double[]{w / 2.0 + v.dot(right) / depth * k, h / 2.0 - v.dot(up) / depth * k, depth};
    }

    /** The laid offset (CrewSightRules#laidOffset) seen last, for which ship and range (it holds while the range does). */
    private static double[] laidOff;
    private static long laidShip = Long.MIN_VALUE;
    private static double laidRange = Double.NaN;
    /** The line of sight last frame and since when it has held still (game time). */
    private static Vec3 lastLook;
    private static long steadySince;

    /**
     * Where the round would go now, as a world direction from the eye: the barrel less the offset it had when the server last
     * reported it laid at this range (laid = the line of sight exactly); before any lay at this range, the breech round's
     * superelevation (no parallax). Null without the gun entity.
     */
    @Nullable
    static Vec3 aim(Minecraft mc, float pt, double range, boolean laid, long shipId) {
        Vec3 imp = CrewImpactMark.lastImpact(), eye = CrewGunView.sightWorld(mc, pt);
        if (imp != null && eye != null && imp.distanceToSqr(eye) > 1) return imp.subtract(eye).normalize();   // user 11-19: the predicted impact
        Vec3 b = CrewGunView.barrelWorld(mc, pt), f = CrewGunView.lookWorld(mc, pt);
        if (b == null || f == null) return null;
        double[] ba = CrewGunRules.worldAngles(new double[]{b.x, b.y, b.z}), fa = CrewGunRules.worldAngles(new double[]{f.x, f.y, f.z});
        if (ba == null || fa == null) return null;
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        if (lastLook == null || CrewSightRules.angleDeg(new double[]{f.x, f.y, f.z}, new double[]{lastLook.x, lastLook.y, lastLook.z}) > CrewSightRules.STEADY_DEG) steadySince = now;
        lastLook = f;
        if (CrewSightRules.takeLaidOffset(laid, now - steadySince)) {
            laidOff = CrewSightRules.laidOffset(ba, fa);
            laidShip = shipId;
            laidRange = range;
        }
        double[] m;
        if (laidOff != null && laidShip == shipId && Math.abs(laidRange - range) < 1) {
            m = CrewSightRules.markAngles(ba, laidOff);
        } else {
            CrewGunOptics o = CrewGunView.opticsAny();
            double theta = o == null || !(range > 0) ? 0 : CannonScopeBallistics.elevationDeg(o.charge(), o.gravity(), o.drag(), o.quadratic(), (int) Math.round(range));
            m = new double[]{ba[0], ba[1] + theta};                     // MC pitch is positive down: lowered by the superelevation
        }
        double[] d = m == null ? null : CrewGunRules.dir(m[0], m[1]);
        return d == null ? null : new Vec3(d[0], d[1], d[2]);
    }

    /** The bore mark in the open sight: {@code range} the range the gun is laid for (lased / zero / under the cross). */
    static void draw(GuiGraphics g, Minecraft mc, float pt, double range, boolean laid, int col) {
        com.yourname.radaraddon.crew.CrewGunStatusPacket st = CrewGunView.status();
        Vec3 eye = CrewGunView.sightWorld(mc, pt), f = CrewGunView.lookWorld(mc, pt), a = st == null ? null : aim(mc, pt, range, laid, st.shipId);
        if (eye == null || f == null || a == null) return;
        double off = CrewSightRules.angleDeg(new double[]{a.x, a.y, a.z}, new double[]{f.x, f.y, f.z});
        if (!CrewSightRules.boreMark(off, laid)) return;
        int w = g.guiWidth(), h = g.guiHeight();
        double[] s = screen(eye, f, eye.add(a.scale(1000)), CrewGunView.fovDeg(), w, h);
        if (s == null) return;
        int x = (int) Math.round(Math.max(6, Math.min(w - 7, s[0]))), y = (int) Math.round(Math.max(6, Math.min(h - 7, s[1])));
        impact(g, x + 1, y + 1, 3, 0xA0000000);
        impact(g, x, y, 3, col);
    }

    /** User 11-19: the predicted-impact mark - a small ring of radius {@code r} and a dot at x, y. */
    static void impact(GuiGraphics g, int x, int y, int r, int col) {
        int n = Math.max(16, r * 6);
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            int px = x + (int) Math.round(r * Math.cos(a)), py = y + (int) Math.round(r * Math.sin(a));
            g.fill(px, py, px + 1, py + 1, col);
        }
        g.fill(x, y, x + 1, y + 1, col);
    }

    /** User 11-24: a 1 px open diamond of half-size {@code r} at x, y - no centre dot, each pixel once. */
    static void diamondOutline(GuiGraphics g, int x, int y, int r, int col) {
        for (int i = 0; i <= r; i++) {
            int dx = r - i;
            g.fill(x - dx, y - i, x - dx + 1, y - i + 1, col);
            if (dx != 0) g.fill(x + dx, y - i, x + dx + 1, y - i + 1, col);
            if (i != 0) {
                g.fill(x - dx, y + i, x - dx + 1, y + i + 1, col);
                if (dx != 0) g.fill(x + dx, y + i, x + dx + 1, y + i + 1, col);
            }
        }
    }

    /** A small open diamond (the bore mark) of half-size {@code r} at x, y. */
    static void diamond(GuiGraphics g, int x, int y, int r, int col) {
        for (int i = 0; i <= r; i++) {
            int dx = r - i;
            g.fill(x - dx, y - i, x - dx + 1, y - i + 1, col);
            g.fill(x + dx, y - i, x + dx + 1, y - i + 1, col);
            g.fill(x - dx, y + i, x - dx + 1, y + i + 1, col);
            g.fill(x + dx, y + i, x + dx + 1, y + i + 1, col);
        }
        g.fill(x, y, x + 1, y + 1, col);
    }
}
