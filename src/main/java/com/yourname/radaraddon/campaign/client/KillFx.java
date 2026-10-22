package com.yourname.radaraddon.campaign.client;

import java.util.TreeSet;
import java.util.function.DoubleFunction;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Kill-notice icon animations (approved preview 10-22): the incoming missile, the lock brackets, then one destruction
 * per unit class, in 48 x 30 icon units with the threat-HUD vector style. Times are seconds since the notice appeared;
 * the hit lands at {@link #hitT}, and each kind keeps moving until the notice fades.
 */
final class KillFx {
    static final int JET = 0, BOMBER = 1, HELI = 2, SHIP = 3, GROUND = 4, BATTLESHIP = 5, TANK = 6, COUNT = 7;
    static final double DEFAULT_HIT = .5;
    private static final String BRACKETS = "M3 6 V2.6 H7 M41 2.6 H45 V6 M3 24 V27.4 H7 M41 27.4 H45 V24";
    private static final double[] FULL = {-8, -8, 56, 40};
    private static final double[][] BMR_ENG = {{31.4, 19}, {37.4, 22}, {16.6, 19}, {10.6, 22}};

    private KillFx() {}

    static double hitT(int v) { return v == JET ? 1.15 : v == BATTLESHIP ? .9 : v == TANK ? .75 : DEFAULT_HIT; }
    static double life(int v) { return v == JET ? 3.6 : 4.2; }

    /* ---------------- whole icon: brackets, scan, incoming missile, reveal / destruction, hit burst ---------------- */
    static void icon(ThreatCanvas c, CampaignKillEntry e, double t, int ink, int flame) {
        double h = e.hitT, big = e.assist ? .7 : 1;
        c.ink = ink; c.flame = flame; c.fillA = .2f;
        boolean flash = t >= h && t < h + .16;
        // lock brackets close in, snap tight on the hit, then dim with the wreck
        double k = seg(t, 0, .3), snap = Math.sin(Math.PI * seg(t, h, h + .2)) * .1, s = 1.45 - .45 * (1 - Math.pow(1 - k, 3)) - snap;
        c.push(); c.alpha *= (float) (k * (1 - .45 * seg(t, h + .5, h + 1.1)));
        if (flash) c.ink = flame;
        c.translate(24, 15); c.scale(s); c.translate(-24, -15); c.dl(BRACKETS, 1f);
        c.pop(); c.ink = ink;
        double scn = seg(t, .08, .45);
        if (scn > 0 && scn < 1) c.line(2, 2 + 26 * scn, 46, 2 + 26 * scn, .6, (float) (scn < .92 ? 1 : (1 - scn) / .08));
        incoming(c, e, t);
        double brk = h + .03;
        if (t < brk) {   // silhouette revealed top-down in 20 steps
            double rv = Math.floor(seg(t, .08, .45) * 20) / 20;
            if (rv > 0) {
                c.push(); c.clipRect(-8, -8, 56, 30 * rv + (rv >= 1 ? 8 : 0));
                if (flash) { c.ink = flame; c.fillA = .6f; }
                pre(c, e, t);
                c.pop(); c.ink = ink;
            }
        } else {
            c.push(); c.alpha *= (float) (1 - .4 * seg(t - brk, .6, 3.2));
            if (flash) { c.ink = flame; c.fillA = .6f; }
            draw(c, e, t - brk);
            c.pop(); c.ink = ink;
        }
        // hit flash core, two shock rings and sparks at the point that was hit
        double[] hp = hitPoint(e);
        double f = seg(t, h, h + .18);
        if (f > 0 && f < 1) c.hotDot(hp[0], hp[1], 6 * big * (1 - f) + 1, (float) ((1 - f) * .85));
        double r1 = seg(t, h, h + .55), r2 = seg(t, h + .08, h + .7);
        if (r1 > 0 && r1 < 1) c.ring(hp[0], hp[1], (3 + 16 * r1) * big, .8, (float) (1 - r1));
        if (r2 > 0 && r2 < 1) c.ring(hp[0], hp[1], (2 + 10 * r2) * big, .4, (float) (.7 * (1 - r2)));
        int n = e.assist ? 5 : 8;
        for (int i = 0; i < n; i++) {
            double s2 = seg(t, h, h + .45 + .1 * (i % 3));
            if (s2 <= 0 || s2 >= 1) continue;
            double a = i * Math.PI * 2 / n + .35 * Math.sin(i * 7 + e.seed), d = (8 + 6 * (i % 2)) * big * (1 - (1 - s2) * (1 - s2));
            double x = hp[0] + Math.cos(a) * d, y = hp[1] + Math.sin(a) * d * .8 + 6 * s2 * s2;
            double pd = d * .8, px = hp[0] + Math.cos(a) * pd, py = hp[1] + Math.sin(a) * pd * .8 + 6 * s2 * s2 * .8;
            c.line(px, py, x, y, .45, flame, (float) (.55 * (1 - s2)));
            c.hotDot(x, y, .9 * (1 - s2) + .2, (float) (1 - s2));
        }
    }

    private static double[] hitPoint(CampaignKillEntry e) {
        int s = e.side;
        return switch (e.visual) {
            case JET -> new double[]{s > 0 ? 33 : 15, 17};
            case BOMBER -> new double[]{s > 0 ? 34 : 14, 13};
            case HELI -> new double[]{24, 11};
            case SHIP -> new double[]{27, 16.5};
            case BATTLESHIP -> new double[]{32, 16.8};
            case TANK -> new double[]{21.5, 11.2};
            default -> new double[]{17, 12};
        };
    }

    /** The missile coming in from the side (aircraft, battleship) or diving from above (ground). */
    private static void incoming(ThreatCanvas c, CampaignKillEntry e, double t) {
        int s = e.side;
        double[] p;
        double from;
        switch (e.visual) {
            case JET -> { p = new double[]{s > 0 ? 54 : -6, 32, s > 0 ? 33 : 15, 17}; from = .4; }
            case BOMBER -> { p = new double[]{s > 0 ? 56 : -8, 30, s > 0 ? 34 : 14, 13}; from = .15; }
            case BATTLESHIP -> { p = new double[]{s > 0 ? 58 : -10, 21.4, 32, 16.8}; from = .2; }
            case GROUND -> { p = new double[]{s > 0 ? 50 : -4, -14, 17, 12}; from = .15; }
            case TANK -> { p = new double[]{s > 0 ? 40 : 8, -18, 21.5, 11.2}; from = .15; }   // top attack onto the turret roof
            default -> { return; }
        }
        double u = seg(t, from, e.hitT);
        if (u <= 0 || u >= 1) return;
        double a = Math.atan2(p[3] - p[1], p[2] - p[0]), ca = Math.cos(a), sa = Math.sin(a);
        double x = p[0] + (p[2] - p[0]) * u, y = p[1] + (p[3] - p[1]) * u;
        for (int k = 1; k <= 6; k++) {
            double uk = u - k * .07;
            if (uk < 0) break;
            puff(c, p[0] + (p[2] - p[0]) * uk, p[1] + (p[3] - p[1]) * uk, Math.min(.95, k * .15), 1.2, .5);
        }
        c.line(x - ca * 3.4, y - sa * 3.4, x, y, .9, 1f);
        c.hotDot(x - ca * 3.9, y - sa * 3.9, .8, 1f);
    }

    private static void pre(ThreatCanvas c, CampaignKillEntry e, double t) {
        switch (e.visual) {
            case JET -> jetPre(c, e, t);
            case BOMBER -> { for (int i = 0; i < 4; i++) engineRun(c, BMR_ENG[i][0], BMR_ENG[i][1], t, i, 1); bomber(c); }
            case HELI -> heli(c);
            case SHIP -> { water(c, t); ship(c); }
            case BATTLESHIP -> { water(c, t); battleship(c, false); }
            case TANK -> tankPre(c, t);
            default -> { groundChassis(c); groundLauncher(c, 30); }
        }
    }

    private static void draw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        switch (e.visual) {
            case JET -> jetDraw(c, e, tt);
            case BOMBER -> bomberDraw(c, e, tt);
            case HELI -> heliDraw(c, e, tt);
            case SHIP -> shipDraw(c, e, tt);
            case BATTLESHIP -> battleshipDraw(c, e, tt);
            case TANK -> tankDraw(c, e, tt);
            default -> groundDraw(c, e, tt);
        }
    }

    /* ---------------- shared pieces ---------------- */
    private static double out(double x) { return 1 - (1 - x) * (1 - x); }   // fast start, slow finish
    private static double[] rot(double x, double y, double deg) { double r = Math.toRadians(deg), cs = Math.cos(r), sn = Math.sin(r); return new double[]{x * cs - y * sn, x * sn + y * cs}; }
    /** Body pose {x, y, angle deg, roll scale, size}; returns where a body-local point is now. */
    private static double[] at(double[] p, double px, double py) { double[] r = rot((px - 24) * p[4] * p[3], (py - 15) * p[4], p[2]); return new double[]{p[0] + r[0], p[1] + r[1]}; }
    private static void puff(ThreatCanvas c, double x, double y, double ph, double r, double al) { if (ph > 0 && ph < 1) c.ring(x, y, .6 + r * ph, .45, (float) (al * Math.sin(Math.PI * ph))); }
    /** Smoke left behind a moving point: each puff stays where it was emitted. */
    private static void trail(ThreatCanvas c, double tt, DoubleFunction<double[]> pos, int n, double r, double al) {
        for (int q = 0; q < n; q++) {
            double ph = (tt * 1.3 + (double) q / n) % 1, tau = tt - ph * .75;
            if (tau < 0) continue;
            double[] p = pos.apply(tau);
            puff(c, p[0], p[1] - ph * 2.5, ph, r, al * seg(tt, 0, .2));
        }
    }
    private static void column(ThreatCanvas c, double tt, double x, double y, double h, double r, double al) {
        for (int q = 0; q < 5; q++) { double ph = (tt * .8 + q / 5.0) % 1; puff(c, x + ph * 3, y - ph * h, ph, r, al * seg(tt, 0, .3)); }
    }
    private static void flicker(ThreatCanvas c, double x, double y, double r, double tt, double al) {
        c.hotDot(x, y, r * (.75 + .25 * Math.sin(tt * 37 + x)), (float) (al * (.7 + .3 * Math.sin(tt * 23 + y))));
    }
    /** A flame tongue standing on (x, y), flickering. */
    private static void tongue(ThreatCanvas c, double x, double y, double h, double tt, double al, double ph) {
        if (h <= 0 || al <= 0) return;
        double hh = h * (.7 + .3 * Math.sin(tt * 19 + x * 3 + ph)), tipX = x + .3 * Math.sin(tt * 11 + x + ph), tipY = y - hh;
        double[] pts = new double[2 * 13];
        int k = 0;
        for (int i = 0; i <= 6; i++) {   // left flank: (x-1.1, y) -> tip via (x-.4, y-.6hh)
            double u = i / 6.0, v = 1 - u;
            pts[k++] = v * v * (x - 1.1) + 2 * v * u * (x - .4) + u * u * tipX;
            pts[k++] = v * v * y + 2 * v * u * (y - hh * .6) + u * u * tipY;
        }
        for (int i = 1; i <= 6; i++) {   // right flank: tip -> (x+1.1, y) via (x+.4, y-.6hh)
            double u = i / 6.0, v = 1 - u;
            pts[k++] = v * v * tipX + 2 * v * u * (x + .4) + u * u * (x + 1.1);
            pts[k++] = v * v * tipY + 2 * v * u * (y - hh * .6) + u * u * y;
        }
        c.fill(pts, c.flame, (float) al);
    }
    /** Flame streaming backwards (down the icon) from a burning point. */
    private static void backFlame(ThreatCanvas c, double x, double y, double h, double tt, double al) {
        c.push(); c.translate(x, y); c.scale(1, -1); tongue(c, 0, 0, h, tt, al, x * 3); c.pop();
    }
    private static void water(ThreatCanvas c, double t) {
        c.dashed(0, 22.6, 48, 22.6, 1.8, 1.2, t * 5, .5, .95f);
        c.dashed(3, 24.4, 45, 24.4, 1, 2.2, t * 3, .5, .6f);
    }
    /** A running engine: a thin exhaust line streaming back and a pulsing nozzle. */
    private static void engineRun(ThreatCanvas c, double x, double y, double t, int i, double al) {
        if (al <= 0) return;
        c.line(x, y, x, y + 5.5 + .8 * Math.sin(t * 21 + i * 2), .4, (float) (.6 * al));
        c.hotDot(x, y - .2, .5, (float) (al * (.45 + .55 * Math.abs(Math.sin(t * 9 + i)))));
    }
    /** Secondary explosion: flash, ring, three sparks upward. */
    private static void pop2(ThreatCanvas c, double tt, double t0, double x, double y, double r) {
        double v = seg(tt, t0, t0 + .35);
        if (v <= 0 || v >= 1) return;
        c.ring(x, y, .5 + r * v, .5, (float) (1 - v));
        c.hotDot(x, y, 1.4 * (1 - v), (float) (1 - v));
        for (int k = 0; k < 3; k++) {
            double a = Math.toRadians(-90 + (k - 1) * 40);
            c.line(x + Math.cos(a) * 3 * v, y + Math.sin(a) * 3 * v, x + Math.cos(a) * 5 * v, y + Math.sin(a) * 5 * v, .45, c.flame, (float) (1 - v));
        }
    }
    /** Water thrown up and falling back. */
    private static void splash(ThreatCanvas c, double x0, int n, double gap, double sp, double hMax) {
        if (sp <= 0 || sp >= 1) return;
        for (int j = 0; j < n; j++) {
            double x = x0 + j * gap, h = hMax * Math.sin(Math.PI * sp) * (.6 + .4 * ((j * 7) % 3) / 2.0);
            c.fill(ThreatCanvas.circle(x + (j - (n - 1) / 2.0) * sp, 22.4 - h, .45, .45), c.ink, (float) (1 - sp));
        }
    }
    /** Draw everything outside the holes (local rects x0, y0, x1, y1): the icon minus the pieces that came off. */
    private static void except(ThreatCanvas c, double[][] holes, Runnable art) {
        TreeSet<Double> xs = new TreeSet<>(), ys = new TreeSet<>();
        xs.add(FULL[0]); xs.add(FULL[2]); ys.add(FULL[1]); ys.add(FULL[3]);
        for (double[] h : holes) {
            xs.add(Math.max(FULL[0], Math.min(FULL[2], h[0]))); xs.add(Math.max(FULL[0], Math.min(FULL[2], h[2])));
            ys.add(Math.max(FULL[1], Math.min(FULL[3], h[1]))); ys.add(Math.max(FULL[1], Math.min(FULL[3], h[3])));
        }
        Double[] gx = xs.toArray(new Double[0]), gy = ys.toArray(new Double[0]);
        for (int j = 0; j + 1 < gy.length; j++) {
            int start = -1;
            for (int i = 0; i <= gx.length - 1; i++) {
                boolean keep = false;
                if (i + 1 < gx.length) {
                    double cx = (gx[i] + gx[i + 1]) / 2, cy = (gy[j] + gy[j + 1]) / 2;
                    keep = true;
                    for (double[] h : holes) if (cx > h[0] && cx < h[2] && cy > h[1] && cy < h[3]) { keep = false; break; }
                }
                if (keep && start < 0) start = i;
                if (!keep && start >= 0) {   // flush the run of kept cells in this row
                    c.push(); c.clipRect(gx[start], gy[j], gx[i], gy[j + 1]); art.run(); c.pop();
                    start = -1;
                }
            }
        }
    }

    /* ---------------- silhouettes ---------------- */
    private static void jet(ThreatCanvas c) {
        c.sil(ThreatIcons.JET);
        c.dl("M24 4.4 C24.6 5.4 24.7 7 24 8.6 C23.3 7 23.4 5.4 24 4.4 Z M22.5 12.4 L22.2 19.6 M25.5 12.4 L25.8 19.6");
    }
    private static void bomber(ThreatCanvas c) {
        c.sil(ThreatIcons.BOMBER);
        c.rectSil(30.6, 14.6, 1.6, 4.2, false); c.rectSil(36.6, 17.6, 1.6, 4.2, false);
        c.rectSil(15.8, 14.6, 1.6, 4.2, false); c.rectSil(9.8, 17.6, 1.6, 4.2, false);
    }
    private static void heliBody(ThreatCanvas c) {
        c.rectSil(23.35, 18.4, 1.3, 8.8, false); c.rectSil(21, 24.4, 6, 1.1, false); c.rectSil(16.4, 11.4, 15.2, 1.8, false);
        c.rectSil(16.2, 9.8, 1.3, 4.4, true); c.rectSil(30.5, 9.8, 1.3, 4.4, true);
        c.sil(ThreatIcons.HELI); c.dl("M22.6 6.2 C23.4 5.4 24.6 5.4 25.4 6.2");
    }
    private static void heli(ThreatCanvas c) {
        heliBody(c);
        c.push(); c.translate(24, 11); c.rotate(30);
        for (int i = 0; i < 4; i++) { c.rotate(90); c.line(0, 0, 13, 0, .8, .7f); }
        c.pop(); c.dot(24, 11, .9);
    }
    private static void ship(ThreatCanvas c) {
        c.sil("M2.4 18.8 H39.6 L45.6 16.6 L42 23.6 H5.4 Z");
        c.sil("M12 18.8 V14.2 H27 V18.8 Z"); c.sil("M19.6 14.2 V10.4 H26 V14.2 Z");
        c.sil("M13.4 14.2 V11 H16.4 V14.2 Z"); c.sil("M32 18.8 V17.2 H35.4 V18.8 Z");
        c.dl("M23 10.4 V4.2 M20.8 6.4 H25.2 M28.4 18.8 V17.6 H31");
        c.rectSil(21, 3, 4, 1.1, false);
        c.line(35.4, 17.9, 39.6, 16.4, 1.15, 1f);
    }
    /** Battleship, side view, bow to the right: A and B forward (B superfiring), Y aft. */
    private static void battleship(ThreatCanvas c, boolean noB) {
        c.sil("M1 19.4 H40 L46.6 17.4 L44 23.4 H3.6 L1 21 Z");
        c.sil("M17.6 19.4 V15.6 H29 V19.4 Z"); c.sil("M23.6 15.6 V10.6 H27.4 V15.6 Z"); c.sil("M24.2 10.6 V8.6 H26.8 V10.6 Z");
        c.sil("M19.2 15.6 L19.8 11.8 H22.4 V15.6 Z");
        c.dl("M25.5 8.6 V4.4 M23.9 5.8 H27.1 M14.6 19.4 V13.2 M13.2 14.6 H16 M3 21.2 H43");
        c.rectSil(34.4, 18.2, 4.2, 1.2, false); c.line(38.6, 18.7, 42.6, 18.3, .7, 1f);
        c.rectSil(29.8, 17.4, 1.2, 2, true);
        if (!noB) turretB(c);
        c.rectSil(7.6, 18.2, 4.2, 1.2, false); c.line(7.6, 18.7, 3.4, 18.3, .7, 1f);
    }
    private static void turretB(ThreatCanvas c) { c.rectSil(30, 16.2, 4.2, 1.3, false); c.line(34.2, 16.8, 38.6, 16.3, .7, 1f); }
    private static void groundChassis(ThreatCanvas c) {
        c.sil("M5 21.2 H33.6 L35.4 19.6 H41.2 L42.6 21 V22.8 H5 Z");
        c.rectSil(35.8, 16.4, 5, 3.2, false); c.dl("M36.8 17.4 H39.8 M36.8 18.5 H39.8");
        for (double x : new double[]{10.6, 15.2, 34.4}) { c.circleSil(x, 25, 2); c.dot(x, 25, .55); }
        c.line(21.6, 21.2, 17, 13.6, 1.15, 1f);
    }
    /** Tank, side view, gun to the right: track run, road wheels, hull with sloped glacis. */
    private static void tankHull(ThreatCanvas c) {
        c.sil("M5.6 21 H42 C44 21 45 22.6 44.2 24.2 L42.6 26.2 H7.2 L5 24.2 C4.2 22.6 4.2 21 5.6 21 Z");
        for (double x : new double[]{10.6, 15.6, 20.6, 25.6, 30.6, 35.6}) { c.circleSil(x, 23.7, 1.5); c.dot(x, 23.7, .4); }
        c.sil("M6.6 21 V18.8 L9.4 16.6 H38.4 L43.6 19.4 L42.6 21 Z");
        c.rectSil(6.6, 17.2, 2.6, 1.4, true);   // fuel drums on the rear
    }
    /** Turret with gun; ring centre (23, 14.2). */
    private static void tankTurret(ThreatCanvas c) {
        c.sil("M14.6 16.6 L16.2 12.8 C16.8 11.8 17.8 11.2 19 11.2 H27.2 L31.6 13.2 L32.2 16.6 Z");
        c.rectSil(18.6, 9.8, 3.4, 1.4, false);
        c.rectSil(32, 13.3, 11.4, 1.1, false); c.rectSil(43.4, 13, 1.8, 1.7, false);
        c.line(16.4, 11.6, 14.6, 5.6, .4, .8f);
    }
    private static void groundLauncher(ThreatCanvas c, double ang) {
        c.push(); c.translate(9.2, 20.4); c.rotate(-ang);
        c.rectSil(-.6, -.8, 21.4, .8, false);
        for (int i = 0; i < 3; i++) c.rectSil(0, -(.8 + 6.9) + i * 2.3, 20, 2.3, false);
        c.pop();
    }

    /* ---------------- fighter: jinks and pumps flares, loses a wing, rolls ever faster into a spiral ---------------- */
    private static void jetPre(ThreatCanvas c, CampaignKillEntry e, double t) {
        int s = e.side;
        double j = seg(t, .1, .3), x = 24 - s * 1.6 * Math.sin(t * 9) * j, a = -s * 14 * Math.sin(t * 9) * j;
        double rl = 1 - .3 * Math.pow(Math.sin(t * 9), 2) * j, len = 2.2 + 1.6 * Math.abs(Math.sin(t * 41));
        for (int i = 0; i < 9; i++) {   // flares popping out behind both wings until the hit
            double f = seg(t, .15 + i * .1, .6 + i * .1), side = i % 2 == 1 ? 1 : -1;
            if (f <= 0 || f >= 1) continue;
            double fx = 24 + side * (4 + f * 7), fy = 24 + f * 8 + f * f * 4;
            c.line(fx - side * 1.4, fy - 2.2, fx, fy, .5, c.flame, (float) (.6 * (1 - f)));
            c.hotDot(fx, fy, 1.3 - .6 * f, (float) (1 - f * .8));
        }
        c.push(); c.translate(x, 15); c.rotate(a); c.scale(rl, 1); c.translate(-24, -15);
        c.fill(new double[]{22.9, 27.6, 24, 28.4 + len, 25.1, 27.6}, c.flame, 1f);
        jet(c);
        c.pop();
    }
    private static double[] jetBody(int s, double tau) {
        double q = seg(tau, 0, 2.2), kick = out(seg(tau, 0, .25)), sp = seg(tau, .15, .7);
        double cr = Math.cos(Math.toRadians(90 * tau + 300 * tau * tau));   // roll rate only ever increases
        return new double[]{24 - s * 2.5 * kick - s * 3 * q + 3 * Math.sin(tau * 5) * sp, 15 + 1.2 * kick + 10 * q * q + 1.2 * Math.sin(tau * 3.8) * sp,
                s * (18 * kick + 25 * q) + 12 * Math.sin(tau * 5 + 1) * sp, (cr < 0 ? -1 : 1) * Math.max(.14, Math.abs(cr)), 1 - .5 * ease(q)};
    }
    private static void jetDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double rx = s > 0 ? 28.6 : 19.4, ry = 14.4;
        double[] wing = s > 0 ? new double[]{29, 9, 48, 23.5} : new double[]{0, 9, 19, 23.5};
        trail(c, tt, tau -> at(jetBody(s, tau), rx, ry), 8, 2.6, .45);
        for (int i = 0; i < 4; i++) {   // sparks shed from the burning stub
            double t0 = .2 + i * .45 + .1 * Math.sin(i * 3 + e.seed), m = tt - t0;
            if (m <= 0 || m > .55) continue;
            double[] p = at(jetBody(s, t0), rx, ry);
            double f = m / .55;
            c.hotDot(p[0] + Math.sin(i * 5) * 3 * f, p[1] + 4 * f + 3 * f * f, .55 * (1 - f) + .1, (float) (1 - f));
        }
        // the broken wing tumbles away on its own, irregularly
        double u = seg(tt, 0, 2.2), wx = s > 0 ? 34 : 14, wy = 16.5, fl = Math.cos(tt * 9 + 2 * Math.sin(tt * 3));
        c.push(); c.alpha *= (float) (1 - .8 * u);
        c.translate(wx + s * (3 + 13 * out(u)) + 1.5 * Math.sin(tt * 5), wy + 3 * out(u) + 12 * u * u);
        c.rotate(s * (520 * u + 60 * Math.sin(tt * 5)));
        c.scale((fl < 0 ? -1 : 1) * Math.max(.2, Math.abs(fl)) * (1 - .45 * u), 1 - .45 * u); c.translate(-wx, -wy);
        c.clipRect(wing[0], wing[1], wing[2], wing[3]);
        jet(c); flicker(c, rx + s * 1.2, ry + .6, .9, tt, 1 - seg(tt, .3, 1.2));
        c.pop();
        double[] p = jetBody(s, tt);
        c.push(); c.translate(p[0], p[1]); c.rotate(p[2]); c.scale(p[4] * p[3], p[4]); c.translate(-24, -15);
        except(c, new double[][]{wing}, () -> jet(c));
        backFlame(c, rx, ry + 1, 2.5 + 2 * seg(tt, 0, .4), tt, .9); flicker(c, rx, ry, 1.2, tt, 1);
        c.fill(new double[]{22.9, 27.6, 24, 28.4 + 1.5 + Math.abs(Math.sin(tt * 37)), 25.1, 27.6}, c.flame, (float) (1 - seg(tt, 0, .8)));   // engine winding down
        c.pop();
    }

    /* ---------------- bomber: shakes, all four engines burn, comes apart piece by piece ---------------- */
    private static double bomberDelay(int s, int i) { return (((i < 2) == (s > 0)) ? 0 : .3) + (i % 2 == 1 ? .13 : 0); }
    private static double[] bomberBody(int s, double tau) {
        double q = seg(tau, 0, 3.6), sh = .3 + .7 * (1 - seg(tau, 0, 1.4));
        return new double[]{24 - s * 3 * q + Math.sin(tau * 47) * .7 * sh, 15 + 9 * q * q + Math.cos(tau * 39) * .5 * sh, -s * 22 * ease(q) + 6 * Math.sin(tau * 13) * sh, 1, 1 - .35 * q};
    }
    /** {x0, y0, x1, y1, break time, centre x, centre y, drift x, drift y, engine carried}. */
    private static double[][] bomberPieces(int s) {
        double[] r = {35.5, 10, 56, 27}, l = {-8, 10, 12.5, 27}, near = s > 0 ? r : l, far = s > 0 ? l : r;
        return new double[][]{
                {near[0], near[1], near[2], near[3], 1.0, s > 0 ? 41 : 7, 20, s, .3, s > 0 ? 1 : 3},
                {12.5, 23.5, 35.5, 40, 1.6, 24, 26, 0, 1, -1},
                {far[0], far[1], far[2], far[3], 2.2, s > 0 ? 7 : 41, 20, -s, .3, s > 0 ? 3 : 1},
                {12.5, -8, 35.5, 5.5, 2.8, 24, 3, 0, -1, -1}};
    }
    private static void burn(ThreatCanvas c, int s, int i, double tt, double al) {
        double d = bomberDelay(s, i), f = seg(tt, d, d + .15);
        if (f <= 0 || al <= 0) return;
        double x = BMR_ENG[i][0], y = BMR_ENG[i][1];
        backFlame(c, x, y + .4, 3.6 + 3.4 * seg(tt, d, d + .5), tt, .95 * f * al);
        backFlame(c, x + .9, y + .2, 2.4 + 2 * seg(tt, d, d + .5), tt + .3, .7 * f * al);
        flicker(c, x, y - .3, 1.7, tt, f * al);
    }
    private static void bomberDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double[][] pieces = bomberPieces(s);
        double[] gone = {99, 99, 99, 99};
        for (double[] pc : pieces) if (pc[9] >= 0 && tt > pc[4]) gone[(int) pc[9]] = pc[4];
        for (int i = 0; i < 4; i++) {
            double d = bomberDelay(s, i);
            if (tt <= d) continue;
            double ex = BMR_ENG[i][0], ey = BMR_ENG[i][1];
            trail(c, tt - d, tau -> at(bomberBody(s, tau + d), ex, ey), 6, 3.8, .6 * (1 - seg(tt, gone[i], gone[i] + .5)));
        }
        double[] p = bomberBody(s, tt);
        c.push(); c.translate(p[0], p[1]); c.rotate(p[2]); c.scale(p[4]); c.translate(-24, -15);
        int off = 0;
        for (double[] pc : pieces) if (tt > pc[4]) off++;
        double[][] holes = new double[off][];
        off = 0;
        for (double[] pc : pieces) if (tt > pc[4]) holes[off++] = pc;
        if (holes.length > 0) except(c, holes, () -> bomber(c)); else bomber(c);
        for (int i = 0; i < 4; i++) {
            if (tt <= gone[i]) burn(c, s, i, tt, 1);
            double d = bomberDelay(s, i);
            if (tt < d + .15) engineRun(c, BMR_ENG[i][0], BMR_ENG[i][1], tt + e.hitT, i, 1 - seg(tt, d, d + .15));
        }
        for (double[] pc : pieces) {
            if (tt <= pc[4]) continue;
            double u = seg(tt, pc[4], 3.8), cx = pc[5], cy = pc[6], dx = pc[7], dy = pc[8];
            c.push(); c.alpha *= (float) (1 - .75 * u);
            c.translate(cx + dx * 7 * out(u), cy + dy * 3 * out(u) + 4 * out(u) + 10 * u * u);
            c.rotate((dx != 0 ? dx : (dy > 0 ? s : -s)) * 300 * u); c.scale(1 - .3 * u); c.translate(-cx, -cy);
            c.clipRect(pc[0], pc[1], pc[2], pc[3]);
            bomber(c);
            if (pc[9] >= 0) burn(c, s, (int) pc[9], tt, 1 - u);
            c.pop();
            pop2(c, tt, pc[4], cx, cy, 4);
        }
        c.pop();
    }

    /* ---------------- helicopter: blades fly off, the airframe spins up and drops ---------------- */
    private static void heliDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double b = seg(tt, 0, 2.4);
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(30 + 90 * (i + 1) + 160 * out(b)), d = 6.5 + 19 * out(b) * (.75 + .25 * (i % 2));
            c.push(); c.alpha *= (float) (1 - b);
            c.translate(24 + Math.cos(a) * d, 11 + Math.sin(a) * d + 4 * b * b); c.rotate(Math.toDegrees(a + (i % 2 == 1 ? 1 : -1) * 14 * b));
            c.line(-6.5, 0, 6.5, 0, .8, .7f);
            c.pop();
        }
        trail(c, tt, tau -> { double g = seg(tau, 0, 3.6); return new double[]{24, 12 + 10 * g * g}; }, 5, 2.4, .45);
        double g = seg(tt, 0, 3.6);
        c.push(); c.translate(24, 13 + 10 * g * g); c.rotate(s * (150 * g + 1000 * g * g)); c.scale(1 - .3 * g); c.translate(-24, -13);
        heliBody(c); c.dot(24, 11, .9); flicker(c, 24, 13.5, 1.2, tt, 1);
        pop2(c, tt, 1.6, 30.5, 12, 3);   // stub-wing rockets cook off
        c.pop();
    }

    /* ---------------- ship: deck fires, lists and settles below the waterline ---------------- */
    private static void shipDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double u = seg(tt, .2, 3.6);
        column(c, tt, 26, 14, 14, 3.4, .45);
        c.push(); c.clipRect(-8, -20, 56, 22.4);
        c.push(); c.translate(24, 20 + 2 * out(u) + 9 * u * u); c.rotate(s * 14 * out(u)); c.translate(-24, -20);
        ship(c);
        tongue(c, 21, 14.2, 3.4, tt, .9, 0); tongue(c, 28.5, 18.8, 2.8, tt, .85, 0); tongue(c, 14.6, 11, 2.2 * seg(tt, .4, .7), tt, .8, 0);
        pop2(c, tt, 1.5, 15, 12, 4); pop2(c, tt, 2.6, 31, 16, 3.5);   // magazine, then the after mount
        c.pop(); c.pop();
        water(c, tt + e.hitT);
        splash(c, 21, 6, 2.2, seg(tt, 0, .7), 6);
    }

    /* ---------------- battleship: magazine detonation, B turret thrown up, hull breaks in two ---------------- */
    private static void battleshipDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double det = .45, u1 = seg(tt, det, 2.7), u2 = seg(tt, det + .1, 3.7);
        boolean gone = tt > det;
        column(c, tt, 30, 13, 18, 5, .55);
        c.push(); c.clipRect(-8, -30, 56, 22.4);
        c.push(); c.translate(30, 22 + 2 * out(u2) + 7 * u2 * u2); c.rotate(18 * out(u2)); c.translate(-30, -22);   // stern settles, stern lifts
        c.clipRect(-8, -30, 30, 40);
        battleship(c, gone);
        tongue(c, 21, 15.6, 3.2 * seg(tt, det, det + .3), tt, .9, 0); tongue(c, 25.5, 10.6, 2.4 * seg(tt, det + .2, det + .6), tt, .85, 0); tongue(c, 13, 19.4, 2.6 * seg(tt, 1.1, 1.5), tt, .85, 0);
        pop2(c, tt, 1.5, 21, 14, 4); pop2(c, tt, 2.3, 9.7, 17, 5.5);
        c.pop();
        c.push(); c.translate(30, 22 + 3 * out(u1) + 9 * u1 * u1); c.rotate(-30 * out(u1)); c.translate(-30, -22);   // bow plunges broken end first
        c.clipRect(30, -30, 60, 40);
        battleship(c, gone);
        tongue(c, 36.5, 18.2, 2.6 * seg(tt, det, det + .3), tt, .85, 0);
        c.pop();
        c.pop();
        if (tt < det + .08) { tongue(c, 32, 16.2, 2 + 4 * seg(tt, 0, det), tt, .95, 0); flicker(c, 32, 16, 1.2, tt, 1); }
        // magazine detonation: white flash, shock rings, a fireball climbing on a burning stem
        double v = seg(tt, det, det + .3);
        if (v > 0 && v < 1) { c.hotDot(31, 16, 10 * (1 - v) + 1, (float) (1 - v)); c.ring(31, 16, 4 + 26 * v, 1, (float) (1 - v)); c.ring(31, 16, 2 + 15 * v, .5, (float) (.7 * (1 - v))); }
        double f = seg(tt, det, det + 1.5);
        if (f > 0 && f < 1) {
            double fy = 14 - 13 * out(f), fr = 2.5 + 6 * out(f);
            c.line(31, 19, 31, fy + fr * .8, .8 + 1.8 * (1 - f), c.flame, (float) (.8 * (1 - f)));
            c.hotDot(31, fy, fr, (float) (.9 * (1 - f))); c.ring(31, fy, fr + .7, .8, (float) (1 - f)); c.ring(31, fy, fr * 1.7, .45, (float) (.5 * (1 - f)));
        }
        // B turret thrown up, tumbling, splashing down
        double m = tt - det, tx = 32.1 - s * 6 * m, ty = 16.8 - 20 * m + 18 * m * m, land = 1.33;
        if (m > 0 && ty < 22.4) {
            c.push(); c.translate(tx, ty); c.rotate(-s * 420 * m);
            c.rectSil(-2.1, -.65, 4.2, 1.3, false); c.line(2.1, 0, 6.5, -.5, .7, 1f);
            c.pop();
        }
        splash(c, 32.1 - s * 6 * land - 2.5, 4, 1.6, seg(tt, det + land, det + land + .6), 5);
        splash(c, 27, 6, 1.6, seg(tt, det, det + .8), 7);
        water(c, tt + e.hitT);
        if (tt > 1.2) for (double x : new double[]{25.5, 29, 32.5}) tongue(c, x, 22.4, 1.8 * seg(tt, 1.2, 1.6), tt, .7, 0);   // oil burning on the water
    }

    /* ---------------- ground: launcher box goes up, canisters thrown, chassis burns ---------------- */
    private static void groundDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double sag = out(seg(tt, .1, .6));
        column(c, tt, 19, 12, 16, 4.2, .5);
        c.push(); c.translate(24, 25 + 1.2 * sag); c.rotate(-s * 4 * sag); c.translate(-24, -25);
        groundChassis(c);
        double[][] fires = {{9, 3.4, .2}, {14, 5, .1}, {19.5, 6, 0}, {25.5, 4.2, .25}, {31, 3, .5}, {38, 3.2, 1.1}};
        for (double[] fi : fires) tongue(c, fi[0], 21.2, fi[1] * seg(tt, fi[2], fi[2] + .4), tt, .92, 0);
        c.pop();
        // canisters thrown out of the launcher, tumbling, fading as they fall away
        double r = Math.toRadians(-30);
        for (int i = 0; i < 3; i++) {
            double lx = 10, ly = -7.7 + i * 2.3 + 1.15, sign = i == 1 ? -1 : 1;
            double cx = 9.2 + lx * Math.cos(r) - ly * Math.sin(r), cy = 20.4 + lx * Math.sin(r) + ly * Math.cos(r);
            double vx = s * (4 + 5 * i) * sign, vy = -(15 + 5 * i);
            c.push(); c.alpha *= (float) (1 - seg(tt, .9 + .2 * i, 1.9 + .2 * i));
            c.translate(cx + vx * tt, cy + vy * tt + 13 * tt * tt); c.rotate(-30 + s * sign * (240 + 120 * i) * tt); c.scale(.9);
            c.rectSil(-10, -1.15, 20, 2.3, false); flicker(c, -9.5, 0, .8, tt + i, 1);
            c.pop();
        }
        // rising fireball on a burning stem, turning into the smoke column
        double f = seg(tt, 0, 1.4);
        if (f < 1) {
            double fy = 14 - 11 * out(f), fr = 2 + 5 * out(f);
            c.line(18, 20, 18, fy + fr * .8, .6 + 1.4 * (1 - f), c.flame, (float) (.8 * (1 - f)));
            c.hotDot(18, fy, fr, (float) (.9 * (1 - f))); c.ring(18, fy, fr + .6, .7, (float) (1 - f)); c.ring(18, fy, fr * 1.8, .4, (float) (.5 * (1 - f)));
        }
        // debris raining back down
        for (int i = 0; i < 9; i++) {
            double m = tt - (.1 + .05 * i);
            if (m <= 0 || m > 1.6) continue;
            double vx = Math.sin(i * 2.3 + e.seed) * 9, vy = -(10 + 6 * ((i * 5) % 3)), rr = .45 * (1 - seg(m, 1.1, 1.6));
            if (rr > 0) c.dot(18 + vx * m, 13 + vy * m + 14 * m * m, rr);
        }
        double[][] pops = {{1.4, 27, 18}, {2.0, 12, 19}, {2.6, 33, 18}, {3.2, 20, 18}};
        for (double[] p : pops) pop2(c, tt, p[0], p[1], p[2], 3.5);
    }

    /* ---------------- tank: top-attack hit, ammunition cook-off throws the turret, the hull burns ---------------- */
    private static void tankPre(ThreatCanvas c, double t) {
        c.push(); c.translate(0, .25 * Math.sin(t * 14));
        c.dashed(7.4, 26.2, 42.4, 26.2, 1.4, 1, t * 6, .5, .9f);   // track links running
        tankHull(c); tankTurret(c);
        c.pop();
        for (int q = 0; q < 3; q++) { double ph = (t * 1.6 + q / 3.0) % 1; puff(c, 5 - ph * 4, 17.6 - ph * 2, ph, 1.6, .5); }   // exhaust
    }
    private static void tankDraw(ThreatCanvas c, CampaignKillEntry e, double tt) {
        int s = e.side;
        double pop = .32, land = 1.72, sag = out(seg(tt, 0, .4));
        column(c, tt, 23, 12, 18, 4.6, .55);
        c.push(); c.translate(24, 26 + .8 * sag); c.rotate(s * 2.5 * sag); c.translate(-24, -26);
        tankHull(c);
        if (tt < pop) { tankTurret(c); tongue(c, 20.3, 9.8, 2 + 3 * seg(tt, 0, pop), tt, .95, 0); flicker(c, 20.3, 10, 1, tt, 1); }   // fire out of the hatch
        double[][] fires = {{17, 3.6, .9}, {21, 4.4, .8}, {25, 3.8, 1}, {29, 3, 1.3}, {37, 2.4, 1.8}};
        for (double[] fi : fires) tongue(c, fi[0], 16.6, fi[1] * seg(tt, fi[2], fi[2] + .4), tt, .9, 0);
        c.pop();
        // cook-off: flash and shock at the turret ring, then a blowtorch jet out of the open ring
        double v = seg(tt, pop, pop + .3);
        if (v > 0 && v < 1) { c.hotDot(23, 15, 9 * (1 - v) + 1, (float) (1 - v)); c.ring(23, 15, 3 + 22 * v, 1, (float) (1 - v)); c.ring(23, 15, 2 + 12 * v, .5, (float) (.7 * (1 - v))); }
        double j = seg(tt, pop, pop + .12) * (1 - seg(tt, pop + .9, pop + 1.5));
        if (j > 0) for (double[] jt : new double[][]{{19, 15}, {23, 20}, {27, 14}}) tongue(c, jt[0], 16.6, jt[1] * j, tt, .95, jt[0]);
        // turret thrown up, spinning, landing beside the hull barrel up and rocking to rest
        double m = tt - pop;
        if (m > 0) {
            double mm = Math.min(m, land), k = mm / land, rest = m - land;
            double tx = 23 + s * 25 * k, ty = 14.2 - 46 * mm + 28 * mm * mm;
            double ang = k * (-90 - s * 360) + (rest > 0 ? 7 * Math.exp(-6 * rest) * Math.sin(18 * rest) : 0);
            c.push(); c.translate(tx, ty); c.rotate(ang); c.translate(-23, -14.2);
            tankTurret(c); if (rest < 0) flicker(c, 23, 16, 1.1, tt, 1);
            c.pop();
            if (rest > 0) {
                double d = seg(rest, 0, .5);
                if (d < 1) for (int q = 0; q < 3; q++) c.ring(tx + (q - 1) * 3 * d, 26 - 1.5 * d, .6 + 2.4 * d, .45, (float) (1 - d));   // dust where it lands
                column(c, rest, tx, 18, 8, 2, .35);
            }
        }
        // fragments flung out by the cook-off
        for (int i = 0; i < 8; i++) {
            double q = tt - (pop + .03 * i);
            if (q <= 0 || q > 1.4) continue;
            double vx = Math.sin(i * 2.1 + e.seed) * 10, vy = -(12 + 5 * ((i * 5) % 3)), rr = .45 * (1 - seg(q, 1, 1.4));
            if (rr > 0) c.dot(23 + vx * q, 14 + vy * q + 14 * q * q, rr);
        }
        double[][] pops = {{1.3, 20, 15}, {2.1, 27, 15}, {2.9, 23, 14}};
        for (double[] p : pops) pop2(c, tt, p[0], p[1], p[2], 3.5);
    }
}
