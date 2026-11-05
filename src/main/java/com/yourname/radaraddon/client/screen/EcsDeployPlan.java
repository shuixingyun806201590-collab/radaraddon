package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.ecs2.Ecs2Frame;
import com.yourname.radaraddon.ecs2.EcsFrameTrack;
import com.yourname.radaraddon.ecs2.EcsHullPlan;
import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.ecs2.EcsShooterState;
import com.yourname.radaraddon.ecs2.EcsThreatClass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * ECS-UI weapon deployment plan, drawn like a ship design plan: north-up top view of the own hull rasterised pixel by pixel from
 * EcsHullPlan (deck levels in four tones, hull outline, superstructure contours, drop shadow), every controlled weapon as a numbered
 * badge with its inventory icon at its real place, gun pointing, the line to the threat it is on, and each gun's firing-arc ring:
 * bearings where the own superstructure stands above the gun (low-level fire masked) are dark red. Scale HULL fits hull and
 * weapons; RANGE fits the point-defence ranges and shows coverage depth and the masked sectors out to range. Threats are numbered
 * by interception priority. Pure paint; returns the badge centres for picking. Top-level class.
 */
public final class EcsDeployPlan {
    public static final int MODE_HULL = 0, MODE_RANGE = 1;
    /** Deck tones low to high, outline and contour colours (blueprint on the phosphor palette). */
    static final int[] DECK = {0xFF103426, 0xFF17503A, 0xFF22704F, 0xFF329466};
    static final int OUTLINE = 0xFF6BF0A0, CONTOUR = 0xFF3E9E6E, SHADOW = 0x70000000, MASKED = 0xFFC0402C;
    /** Masking: bearings sampled per gun, and how far above the gun's own height a hull cell must reach to mask it. */
    static final int BEARINGS = 72;
    static final double MASK_CLEAR = 0.6, MASK_SELF = 1.25;
    static final int BADGE_R = 10;

    private EcsDeployPlan() {}

    /** Marker centres of this paint: {key, screenX, screenY} per weapon. */
    public static List<long[]> draw(GuiGraphics g, Font font, int x, int y, int pw, int ph, Ecs2Frame f, List<MissileWarningTrack> tracks,
                                    Vec3 own, Map<UUID, EcsFrameTrack> notes, long focusKey, int mode) {
        List<long[]> markers = new ArrayList<>();
        EcsHullPlan hull = f.hull();
        List<EcsShooterState> shooters = f.shooters();
        double maxRange = 0;
        for (EcsShooterState s : shooters) if (s.enabled() && s.kind() != EcsShooterKind.FLEET_SAM) maxRange = Math.max(maxRange, s.maxRange());
        // RANGE fits the point-defence layer (VLS / CIWS / RCWS); area SAM rings of several km simply leave the plan.
        if (maxRange <= 0) for (EcsShooterState s : shooters) if (s.enabled()) maxRange = Math.max(maxRange, s.maxRange());
        boolean range = mode == MODE_RANGE && maxRange > 0;
        // HULL: a design plan along the hull's own long axis (its +X drawn to the right); RANGE: north up.
        double ux = 1, uz = 0;
        if (!range && hull.present() && Math.hypot(hull.exX(), hull.exZ()) > 1e-3) { ux = hull.exX(); uz = hull.exZ(); }
        EcsPlanProj frameP = new EcsPlanProj(x, y, pw, ph, 0, 0, 1, ux, uz);
        double minR = -4, maxR = 4, minD = -4, maxD = 4;
        List<double[]> pts = new ArrayList<>();
        if (hull.present()) for (int[] c : new int[][]{{0, 0}, {hull.cols(), 0}, {0, hull.rows()}, {hull.cols(), hull.rows()}})
            pts.add(new double[]{hull.worldX(c[0], c[1]), hull.worldZ(c[0], c[1])});
        for (EcsShooterState s : shooters) pts.add(new double[]{s.x(), s.z()});
        for (double[] q : pts) {
            double r = frameP.right(q[0], q[1]), d = frameP.down(q[0], q[1]);
            minR = Math.min(minR, r); maxR = Math.max(maxR, r); minD = Math.min(minD, d); maxD = Math.max(maxD, d);
        }
        double cx, cz, half, scale;
        if (range) {
            cx = 0; cz = 0;
            half = Math.min(12000, Math.max(Math.max(Math.abs(minR), Math.abs(maxR)), Math.max(Math.abs(minD), Math.abs(maxD))) + maxRange * 1.06);
            scale = Math.min(pw, ph) / (2 * half);
        } else {
            double mr = (minR + maxR) / 2, md = (minD + maxD) / 2;
            cx = mr * frameP.ux + md * frameP.vx; cz = mr * frameP.uz + md * frameP.vz;
            // fit width and height separately (a hull is long): a margin of 6 % plus room for a badge
            double hr = Math.max(8, (maxR - minR) * 0.5 * 1.06), hd = Math.max(8, (maxD - minD) * 0.5 * 1.06);
            scale = Math.min((pw - 2 * (BADGE_R + 10)) / (2 * hr), (ph - 2 * (BADGE_R + 12)) / (2 * hd));
            scale = Math.max(1e-3, scale);
            half = Math.max(pw, ph) / (2 * scale);
        }
        EcsPlanProj p = new EcsPlanProj(x, y, pw, ph, cx, cz, scale, ux, uz);
        boolean compact = Math.max(maxR - minR, maxD - minD) * scale < 48;

        g.fill(x, y, x + pw, y + ph, EcsUi.SCOPE);
        g.enableScissor(x, y, x + pw, y + ph);
        try {
            grid(g, p, half);
            if (range) coverage(g, p, shooters);
            Map<Long, boolean[]> masks = new HashMap<>();
            for (EcsShooterState s : shooters) if (isGun(s) && hull.present()) masks.put(s.key(), mask(hull, s));
            if (range) for (EcsShooterState s : shooters) maskWedges(g, p, s, masks.get(s.key()));
            hull(g, p, hull);
            Map<UUID, MissileWarningTrack> byId = new HashMap<>();
            for (MissileWarningTrack t : tracks) byId.put(t.id(), t);
            for (EcsShooterState s : shooters) rings(g, p, s, s.key() == focusKey, range);
            for (EcsShooterState s : shooters) {
                if (s.target() == null) continue;
                MissileWarningTrack t = byId.get(s.target());
                if (t == null) continue;
                Vec3 rel = t.pos().subtract(own);
                int sx = p.sx(s.x(), s.z()), sy = p.sy(s.x(), s.z()), tx = p.sx(rel.x, rel.z), ty = p.sy(rel.x, rel.z);
                double d = Math.hypot(tx - sx, ty - sy);
                if (d < BADGE_R + 2) continue;
                int ax = sx + (int) Math.round((tx - sx) / d * (BADGE_R + 1)), ay = sy + (int) Math.round((ty - sy) / d * (BADGE_R + 1));
                EcsUi.dashed(g, ax, ay, tx, ty, s.firing() ? EcsUi.WARN : EcsUi.alpha(EcsUi.kindColor(s.kind()), 0xD0), 5, 3);
            }
            threats(g, font, p, tracks, own, notes);
            int ox = p.sx(0, 0), oy = p.sy(0, 0);
            g.fill(ox - 4, oy, ox + 5, oy + 1, EcsUi.TEXT);
            g.fill(ox, oy - 4, ox + 1, oy + 5, EcsUi.TEXT);
            for (List<EcsShooterState> group : groups(p, shooters, compact)) {
                EcsShooterState s = group.get(0);
                boolean focus = false;
                for (EcsShooterState m : group) focus |= m.key() == focusKey;
                long[] at = compact ? dot(g, p, s, focus) : badge(g, font, p, hull, s, focus, masks.get(s.key()), group);
                for (EcsShooterState m : group) markers.add(new long[]{m.key(), at[1], at[2]});
            }
            for (EcsShooterState s : shooters) if (s.key() == focusKey) info(g, font, p, s, masks.get(s.key()));
        } finally {
            g.disableScissor();
        }
        EcsUi.frame(g, x, y, pw, ph, EcsUi.PHOS_DIM);
        northArrow(g, font, p, x + pw - 13, y + 13);
        scaleBar(g, font, x + 5, y + ph - 12, scale);
        return markers;
    }

    /** Interception priority: threat value high to low, then soonest impact; friendly tracks get no number. */
    public static Map<UUID, Integer> ranks(List<MissileWarningTrack> tracks, Map<UUID, EcsFrameTrack> notes) {
        List<MissileWarningTrack> l = new ArrayList<>();
        for (MissileWarningTrack t : tracks) {
            EcsFrameTrack n = notes.get(t.id());
            EcsThreatClass cls = n == null ? EcsThreatClass.fromTag(t.type()) : EcsThreatClass.fromCode(n.cls());
            if (cls != EcsThreatClass.FRIENDLY) l.add(t);
        }
        l.sort(Comparator.comparingInt((MissileWarningTrack t) -> {
            EcsFrameTrack n = notes.get(t.id());
            return n == null ? 0 : -n.value();
        }).thenComparingDouble(t -> t.closing() && t.ttiSec() >= 0 ? t.ttiSec() : 1e9));
        Map<UUID, Integer> m = new HashMap<>();
        for (int i = 0; i < l.size(); i++) m.put(l.get(i).id(), i + 1);
        return m;
    }

    /**
     * Low-level masking of a gun by its own hull: for each of BEARINGS bearings (0 = north, clockwise) true when a hull cell on that
     * line stands more than MASK_CLEAR above the gun. Cells within MASK_SELF of the gun (its own mount) are ignored.
     */
    public static boolean[] mask(EcsHullPlan h, EcsShooterState s) {
        boolean[] out = new boolean[BEARINGS];
        if (!h.present()) return out;
        double reach = Math.hypot(h.cols(), h.rows()) * h.cell() + 2;
        double step = Math.max(0.35, h.cell() * 0.5);
        for (int b = 0; b < BEARINGS; b++) {
            double a = Math.toRadians(b * 360.0 / BEARINGS);
            double dx = Math.sin(a), dz = -Math.cos(a);
            for (double t = MASK_SELF; t <= reach; t += step) {
                int v = h.heightAt(s.x() + dx * t, s.z() + dz * t);
                if (v > 0 && h.oy() + v > s.y() + MASK_CLEAR) {
                    out[b] = true;
                    break;
                }
            }
        }
        return out;
    }

    static boolean isGun(EcsShooterState s) {
        return s.kind() == EcsShooterKind.CIWS || s.kind() == EcsShooterKind.RCWS;
    }

    /** Scale grid aligned with the view, centred on the console (major line every 4 steps). */
    private static void grid(GuiGraphics g, EcsPlanProj p, double half) {
        double step = nice(half / 4);
        double r0 = p.right(0, 0), d0 = p.down(0, 0);
        for (int k = (int) Math.floor((-half - r0) / step); k * step + r0 <= half; k++) {
            int sx = p.x + p.w / 2 + (int) Math.round((k * step + r0) * p.scale);
            g.fill(sx, p.y, sx + 1, p.y + p.h, k % 4 == 0 ? 0x2A30A050 : 0x1430A050);
        }
        for (int k = (int) Math.floor((-half - d0) / step); k * step + d0 <= half; k++) {
            int sy = p.y + p.h / 2 + (int) Math.round((k * step + d0) * p.scale);
            g.fill(p.x, sy, p.x + p.w, sy + 1, k % 4 == 0 ? 0x2A30A050 : 0x1430A050);
        }
    }

    /**
     * Badges that would overlap become one: same family within 2.2 badge radii of the group's first weapon (a VLS block of four
     * cells shows as one badge "x4"). Order kept.
     */
    static List<List<EcsShooterState>> groups(EcsPlanProj p, List<EcsShooterState> shooters, boolean compact) {
        List<List<EcsShooterState>> out = new ArrayList<>();
        double lim = compact ? 0 : BADGE_R * 2.2;
        for (EcsShooterState s : shooters) {
            List<EcsShooterState> into = null;
            for (List<EcsShooterState> grp : out) {
                EcsShooterState h = grp.get(0);
                if (h.kind() != s.kind() || isGun(s)) continue;
                if (Math.hypot(p.sx(h.x(), h.z()) - p.sx(s.x(), s.z()), p.sy(h.x(), h.z()) - p.sy(s.x(), s.z())) < lim) { into = grp; break; }
            }
            if (into == null) { into = new ArrayList<>(); out.add(into); }
            into.add(s);
        }
        return out;
    }

    private static void coverage(GuiGraphics g, EcsPlanProj p, List<EcsShooterState> shooters) {
        List<EcsShooterState> live = new ArrayList<>();
        // point-defence layer only, the scale of this view (area SAM coverage is the situation page's business)
        for (EcsShooterState s : shooters)
            if (s.enabled() && s.health() > 0 && s.loaded() > 0 && s.kind() != EcsShooterKind.FLEET_SAM) live.add(s);
        if (live.isEmpty()) return;
        int step = 3;
        for (int py = p.y; py < p.y + p.h; py += step) {
            int run = p.x, runA = -1;
            for (int px = p.x; px <= p.x + p.w; px += step) {
                int a = 0;
                if (px < p.x + p.w) {
                    double wx = p.wx(px + step / 2.0, py + step / 2.0), wz = p.wz(px + step / 2.0, py + step / 2.0);
                    int n = 0;
                    for (EcsShooterState s : live) {
                        double d = Math.hypot(wx - s.x(), wz - s.z());
                        if (d >= s.minRange() && d <= s.maxRange()) n++;
                    }
                    a = n == 0 ? 0 : Math.min(0x46, 0x10 + 0x0C * n);
                }
                if (a != runA) {
                    if (runA > 0) g.fill(run, py, px, py + step, EcsUi.alpha(EcsUi.PHOS, runA));
                    run = px; runA = a;
                }
            }
        }
    }

    /** Masked sectors of one gun out to its range, filled per 2-px sample (bearing -> mask bin) as horizontal runs. */
    private static void maskWedges(GuiGraphics g, EcsPlanProj p, EcsShooterState s, boolean[] mask) {
        if (mask == null || !s.enabled()) return;
        boolean any = false;
        for (boolean b : mask) any |= b;
        if (!any) return;
        int sx = p.sx(s.x(), s.z()), sy = p.sy(s.x(), s.z());
        int r = (int) Math.min(2048, Math.round(s.maxRange() * p.scale));
        int col = EcsUi.alpha(MASKED, 0x30), step = 2;
        int y0 = Math.max(p.y, sy - r), y1 = Math.min(p.y + p.h, sy + r), x0 = Math.max(p.x, sx - r), x1 = Math.min(p.x + p.w, sx + r);
        for (int py = y0; py < y1; py += step) {
            int run = -1;
            for (int px = x0; px <= x1; px += step) {
                boolean in = false;
                if (px < x1) {
                    double dr = px - sx + step / 2.0, dd = py - sy + step / 2.0;
                    if (dr * dr + dd * dd <= (double) r * r) {
                        // screen offset -> world direction -> bearing (0 = north, clockwise)
                        double wx = dr * p.ux + dd * p.vx, wz = dr * p.uz + dd * p.vz;
                        double brg = Math.toDegrees(Math.atan2(wx, -wz));
                        if (brg < 0) brg += 360;
                        in = mask[Math.min(BEARINGS - 1, (int) (brg * BEARINGS / 360.0))];
                    }
                }
                if (in && run < 0) run = px;
                if (!in && run >= 0) { g.fill(run, py, px, py + step, col); run = -1; }
            }
        }
    }

    /** Pixel-exact hull raster: shadow, four deck tones, then outline (hull edge) and contour (deck level change) pixels. */
    private static void hull(GuiGraphics g, EcsPlanProj p, EcsHullPlan h) {
        if (!h.present()) return;
        int bx0 = Integer.MAX_VALUE, by0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, by1 = Integer.MIN_VALUE;
        for (int[] c : new int[][]{{0, 0}, {h.cols(), 0}, {0, h.rows()}, {h.cols(), h.rows()}}) {
            double wx = h.worldX(c[0], c[1]), wz = h.worldZ(c[0], c[1]);
            int sx = p.sx(wx, wz), sy = p.sy(wx, wz);
            bx0 = Math.min(bx0, sx); by0 = Math.min(by0, sy); bx1 = Math.max(bx1, sx); by1 = Math.max(by1, sy);
        }
        bx0 = Math.max(p.x - 1, bx0 - 1); by0 = Math.max(p.y - 1, by0 - 1);
        bx1 = Math.min(p.x + p.w + 1, bx1 + 2); by1 = Math.min(p.y + p.h + 1, by1 + 2);
        int w = bx1 - bx0, ht = by1 - by0;
        if (w <= 0 || ht <= 0 || (long) w * ht > 1_000_000L) return;
        int top = Math.max(1, h.maxHeight());
        int[] band = new int[w * ht];
        for (int j = 0; j < ht; j++) {
            for (int i = 0; i < w; i++) {
                int v = h.heightAt(p.wx(bx0 + i + .5, by0 + j + .5), p.wz(bx0 + i + .5, by0 + j + .5));
                band[j * w + i] = v == 0 ? 0 : 1 + Math.min(3, (int) Math.floor(4.0 * (v - 1) / top));
            }
        }
        spans(g, band, w, ht, bx0 + 2, by0 + 2, true);
        spans(g, band, w, ht, bx0, by0, false);
        for (int j = 0; j < ht; j++) {
            for (int i = 0; i < w; i++) {
                int b = band[j * w + i];
                if (b == 0) continue;
                int r = i + 1 < w ? band[j * w + i + 1] : 0, d = j + 1 < ht ? band[(j + 1) * w + i] : 0;
                int l = i > 0 ? band[j * w + i - 1] : 0, u = j > 0 ? band[(j - 1) * w + i] : 0;
                int col = 0;
                if (r == 0 || d == 0 || l == 0 || u == 0) col = OUTLINE;
                else if (r < b || d < b || l < b || u < b) col = CONTOUR;
                if (col != 0) g.fill(bx0 + i, by0 + j, bx0 + i + 1, by0 + j + 1, col);
            }
        }
    }

    private static void spans(GuiGraphics g, int[] band, int w, int ht, int ox, int oy, boolean shadow) {
        for (int j = 0; j < ht; j++) {
            int start = 0, cur = band[j * w];
            for (int i = 1; i <= w; i++) {
                int b = i < w ? band[j * w + i] : -1;
                if (b == cur) continue;
                if (cur > 0) g.fill(ox + start, oy + j, ox + i, oy + j + 1, shadow ? SHADOW : DECK[cur - 1]);
                start = i; cur = b;
            }
        }
    }

    private static void rings(GuiGraphics g, EcsPlanProj p, EcsShooterState s, boolean focus, boolean range) {
        if (!focus && !s.enabled()) return;
        int c = EcsUi.kindColor(s.kind());
        int sx = p.sx(s.x(), s.z()), sy = p.sy(s.x(), s.z());
        int r = (int) Math.round(s.maxRange() * p.scale);
        if (r > BADGE_R + 2 && r < 4096 && (range || focus)) EcsUi.circle(g, sx, sy, r, EcsUi.alpha(c, focus ? 0xE0 : 0x70));
        int rmin = (int) Math.round(s.minRange() * p.scale);
        if (rmin > BADGE_R + 2 && rmin < 4096 && (range || focus)) EcsUi.dashedCircle(g, sx, sy, rmin, EcsUi.alpha(EcsUi.WARN, focus ? 0xC0 : 0x50), 3, 3);
    }

    private static void threats(GuiGraphics g, Font font, EcsPlanProj p, List<MissileWarningTrack> tracks, Vec3 own, Map<UUID, EcsFrameTrack> notes) {
        Map<UUID, Integer> rank = ranks(tracks, notes);
        int midX = p.w / 2, midY = p.h / 2;
        for (MissileWarningTrack t : tracks) {
            Integer r = rank.get(t.id());
            if (r == null) continue;
            EcsFrameTrack n = notes.get(t.id());
            EcsThreatClass cls = n == null ? EcsThreatClass.fromTag(t.type()) : EcsThreatClass.fromCode(n.cls());
            int col = EcsUi.threatColor(n == null ? cls.baseValue : n.value());
            Vec3 rel = t.pos().subtract(own);
            int sx = p.sx(rel.x, rel.z), sy = p.sy(rel.x, rel.z);
            boolean in = sx >= p.x + 6 && sx < p.x + p.w - 6 && sy >= p.y + 6 && sy < p.y + p.h - 6;
            if (!in) {
                double dx = sx - (p.x + midX), dy = sy - (p.y + midY);
                double k = Math.min((midX - 9) / Math.max(1e-6, Math.abs(dx)), (midY - 9) / Math.max(1e-6, Math.abs(dy)));
                sx = p.x + midX + (int) (dx * k); sy = p.y + midY + (int) (dy * k);
                double len = Math.hypot(dx, dy), ux = dx / Math.max(1e-6, len), uy = dy / Math.max(1e-6, len);
                EcsUi.line(g, sx - (int) Math.round(ux * 6 - uy * 3), sy - (int) Math.round(uy * 6 + ux * 3), sx, sy, col);
                EcsUi.line(g, sx - (int) Math.round(ux * 6 + uy * 3), sy - (int) Math.round(uy * 6 - ux * 3), sx, sy, col);
            } else {
                EcsUi.symbol(g, cls, sx, sy, col);
            }
            String num = Integer.toString(r);
            int tw = font.width(num) + 4, tx = sx + 5, ty = sy - 11;
            if (tx + tw > p.x + p.w - 1) tx = sx - 5 - tw;
            if (ty < p.y + 1) ty = sy + 4;
            g.fill(tx, ty, tx + tw, ty + 10, r <= 3 ? EcsUi.alpha(col, 0xD0) : 0xE0020805);
            EcsUi.frame(g, tx, ty, tw, 10, col);
            g.drawString(font, num, tx + 2, ty + 1, r <= 3 ? 0xFF020805 : col, false);
        }
    }

    private static long[] dot(GuiGraphics g, EcsPlanProj p, EcsShooterState s, boolean focus) {
        int sx = p.sx(s.x(), s.z()), sy = p.sy(s.x(), s.z());
        g.fill(sx - 2, sy - 2, sx + 3, sy + 3, s.enabled() ? EcsUi.kindColor(s.kind()) : EcsUi.MUTED);
        if (focus) EcsUi.brackets(g, sx, sy, 5, EcsUi.TEXT);
        return new long[]{s.key(), sx, sy};
    }

    private static long[] badge(GuiGraphics g, Font font, EcsPlanProj p, EcsHullPlan hull, EcsShooterState s, boolean focus, boolean[] mask,
                                List<EcsShooterState> group) {
        int c = s.enabled() ? EcsUi.kindColor(s.kind()) : EcsUi.MUTED;
        double gx = 0, gz = 0;
        for (EcsShooterState m : group) { gx += m.x(); gz += m.z(); }
        gx /= group.size(); gz /= group.size();
        int sx = p.sx(gx, gz), sy = p.sy(gx, gz);
        if (isGun(s)) {
            // firing-arc ring: clear bearings in the family colour, low-level masked bearings dark red
            int steps = BEARINGS * 2;
            for (int k = 0; k < steps; k++) {
                boolean masked = mask != null && mask[k * BEARINGS / steps];
                double a = Math.toRadians((k + .5) * 360.0 / steps);
                double dr = p.dirRight(Math.sin(a), -Math.cos(a)), dd = p.dirDown(Math.sin(a), -Math.cos(a));
                for (int rr = BADGE_R + 2; rr <= BADGE_R + 4; rr++) {
                    int px = sx + (int) Math.round(dr * rr), py = sy + (int) Math.round(dd * rr);
                    g.fill(px, py, px + 1, py + 1, masked ? MASKED : EcsUi.alpha(c, 0x90));
                }
            }
            double yaw = Math.toRadians(s.yawDeg());
            double lx = -Math.sin(yaw), lz = Math.cos(yaw), wx = lx, wz = lz;
            if (hull.present()) { wx = hull.exX() * lx + hull.ezX() * lz; wz = hull.exZ() * lx + hull.ezZ() * lz; }
            double vr = p.dirRight(wx, wz), vd = p.dirDown(wx, wz);
            wx = vr; wz = vd;
            double len = Math.hypot(wx, wz);
            if (len > 1e-6) {
                wx /= len; wz /= len;
                int col = s.firing() ? EcsUi.WARN : EcsUi.TEXT;
                boolean steep = Math.abs(wz) > Math.abs(wx);
                for (int o = -1; o <= 0; o++)
                    EcsUi.line(g, sx + (int) Math.round(wx * (BADGE_R - 1)) + (steep ? o : 0), sy + (int) Math.round(wz * (BADGE_R - 1)) + (steep ? 0 : o),
                            sx + (int) Math.round(wx * (BADGE_R + 9)) + (steep ? o : 0), sy + (int) Math.round(wz * (BADGE_R + 9)) + (steep ? 0 : o), col);
            }
        }
        disc(g, sx, sy, BADGE_R, 0xF0050C08);
        EcsUi.circle(g, sx, sy, BADGE_R, focus ? EcsUi.TEXT : c);
        EcsUi.circle(g, sx, sy, BADGE_R - 1, EcsUi.alpha(c, focus ? 0xC0 : 0x60));
        if (!EcsWeaponIcons.draw(g, s, sx - 8, sy - 8)) EcsUi.chip(g, font, sx - 4, sy - 4, s.kind(), s.enabled() && s.ready() > 0);
        if (!s.enabled() || s.health() <= 0) {
            disc(g, sx, sy, BADGE_R - 1, 0x90000000);
            EcsUi.line(g, sx - 6, sy - 6, sx + 6, sy + 6, EcsUi.WARN);
        } else if (s.ready() <= 0) {
            disc(g, sx + 7, sy - 7, 2, EcsUi.AMBER);
        } else if (s.firing()) {
            disc(g, sx + 7, sy - 7, 2, EcsUi.WARN);
        }
        String num = group.size() > 1 ? "×" + group.size() : Integer.toString(s.index() + 1);
        int tw = font.width(num) + 3;
        g.fill(sx + 5, sy + 4, sx + 5 + tw, sy + 13, 0xF0020805);
        EcsUi.frame(g, sx + 5, sy + 4, tw, 9, c);
        g.drawString(font, num, sx + 7, sy + 5, c, false);
        return new long[]{s.key(), sx, sy};
    }

    private static void info(GuiGraphics g, Font font, EcsPlanProj p, EcsShooterState s, boolean[] mask) {
        int sx = p.sx(s.x(), s.z()), sy = p.sy(s.x(), s.z());
        int masked = 0;
        if (mask != null) for (boolean b : mask) if (b) masked++;
        String l1 = "#" + (s.index() + 1) + " " + s.label() + "  " + (int) s.minRange() + "–" + EcsUi.range(s.maxRange());
        String l2 = (isGun(s) ? "弹 " + s.loaded() : "弹 " + s.ready() + "/" + s.loaded())
                + (mask == null ? "" : "  低空遮挡 " + masked * 360 / BEARINGS + "°");
        int tw = Math.max(font.width(l1), font.width(l2)) + 8;
        int tx = sx + BADGE_R + 8, ty = sy - 24;
        if (tx + tw > p.x + p.w - 2) tx = sx - BADGE_R - 8 - tw;
        ty = Math.max(p.y + 2, Math.min(ty, p.y + p.h - 26));
        g.fill(tx, ty, tx + tw, ty + 22, 0xF0020805);
        EcsUi.frame(g, tx, ty, tw, 22, EcsUi.kindColor(s.kind()));
        g.drawString(font, l1, tx + 4, ty + 2, EcsUi.TEXT, false);
        g.drawString(font, l2, tx + 4, ty + 12, masked > 0 ? EcsUi.AMBER : EcsUi.MUTED, false);
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.floor(Math.sqrt(r * r - dy * dy + 0.5));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    /** North arrow at (cx, cy): rotates with the view (the design plan keeps the bow to the right). */
    private static void northArrow(GuiGraphics g, Font font, EcsPlanProj p, int cx, int cy) {
        double r = p.dirRight(0, -1), d = p.dirDown(0, -1);
        EcsUi.circle(g, cx, cy, 9, EcsUi.alpha(EcsUi.PHOS_DIM, 0xA0));
        int tx = cx + (int) Math.round(r * 8), ty = cy + (int) Math.round(d * 8);
        EcsUi.line(g, cx - (int) Math.round(r * 5), cy - (int) Math.round(d * 5), tx, ty, EcsUi.PHOS);
        EcsUi.line(g, tx, ty, tx - (int) Math.round(r * 3 - d * 3), ty - (int) Math.round(d * 3 + r * 3), EcsUi.PHOS);
        EcsUi.line(g, tx, ty, tx - (int) Math.round(r * 3 + d * 3), ty - (int) Math.round(d * 3 - r * 3), EcsUi.PHOS);
        g.drawString(font, "N", cx - 2 - (int) Math.round(r * 15), cy - 4 - (int) Math.round(d * 15), EcsUi.PHOS_DIM, false);
    }

    private static void scaleBar(GuiGraphics g, Font font, int x, int y, double scale) {
        double m = nice(48 / scale);
        int w = (int) Math.round(m * scale);
        g.fill(x, y + 7, x + w, y + 8, EcsUi.PHOS);
        g.fill(x, y + 4, x + 1, y + 8, EcsUi.PHOS);
        g.fill(x + w / 2, y + 5, x + w / 2 + 1, y + 8, EcsUi.PHOS_DIM);
        g.fill(x + w - 1, y + 4, x + w, y + 8, EcsUi.PHOS);
        g.drawString(font, EcsUi.range(m), x + w + 4, y + 1, EcsUi.MUTED, false);
    }

    static double nice(double v) {
        if (!(v > 0)) return 1;
        double e = Math.pow(10, Math.floor(Math.log10(v))), f = v / e;
        return (f < 1.5 ? 1 : f < 3.5 ? 2.5 : f < 7.5 ? 5 : 10) * e;
    }
}
