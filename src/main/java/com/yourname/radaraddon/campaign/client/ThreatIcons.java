package com.yourname.radaraddon.campaign.client;

/**
 * Style-A recognition silhouettes with their 3-second identify animations (icon units, viewBox 48x30).
 * Ported 1:1 from the approved HUD demo; every motion is a pure function of t (seconds since the alert began).
 */
public final class ThreatIcons {
    private ThreatIcons() {}

    static final String JET = "M24 1.2 C24.9 3.4 25.3 6 25.4 8.6 L25.7 12.2 L28.4 13.6 L39.6 19.4 L39.6 21 L26.3 19.8 L26.1 22.8 L31.4 26.4 L31.4 27.8 L25.6 26.5 L24 28.4 L22.4 26.5 L16.6 27.8 L16.6 26.4 L21.9 22.8 L21.7 19.8 L8.4 21 L8.4 19.4 L19.6 13.6 L22.3 12.2 L22.6 8.6 C22.7 6 23.1 3.4 24 1.2 Z";
    private static final String BOMBER = "M24 .8 C24.7 2.4 25 4 25 6 L25.1 11.4 L45.4 21.6 L45.4 23.2 L25.1 18.4 L25 24.6 L30.4 27.8 L30.4 29 L24 28 L17.6 29 L17.6 27.8 L23 24.6 L22.9 18.4 L2.6 23.2 L2.6 21.6 L22.9 11.4 L23 6 C23 4 23.3 2.4 24 .8 Z";
    private static final double D2R = Math.PI / 180;

    static double seg(double t, double a, double b) { return Math.max(0, Math.min(1, (t - a) / (b - a))); }
    static double ease(double x) { return x < .5 ? 2 * x * x : 1 - Math.pow(-2 * x + 2, 2) / 2; }
    private static boolean blink(double t, double rate) { return ((int) Math.floor(t * rate)) % 2 == 1; }

    public static void draw(ThreatCanvas c, int code, double t) {
        switch (code) {
            case 1 -> pac(c, t);
            case 2 -> rdr(c, t);
            case 3 -> ftr(c, t);
            case 4 -> bmr(c, t);
            case 5 -> nav(c, t);
            case 6 -> asm(c, t);
            case 7 -> lck(c, t);
            case 8 -> hel(c, t);
            default -> det(c, t);
        }
    }

    /** Lock brackets closing in and the scan line; drawn outside the reveal clip. */
    public static void frame(ThreatCanvas c, double t) {
        double k = seg(t, 0, .55), s = 1.45 - .45 * (1 - Math.pow(1 - k, 3));
        c.push(); c.alpha *= (float) k;
        c.translate(24, 15); c.scale(s); c.translate(-24, -15);
        c.dl("M3 6 V2.6 H7 M41 2.6 H45 V6 M3 24 V27.4 H7 M41 27.4 H45 V24", 1f);
        c.pop();
        double sc = seg(t, .2, 1.2);
        if (sc > 0 && sc < 1) c.line(2, 2 + 26 * sc, 46, 2 + 26 * sc, .6, (float) (sc < .92 ? 1 : (1 - sc) / .08));
    }

    private static void puff(ThreatCanvas c, double x, double y, double s, double r0, double r1) {
        if (s <= 0 || s >= 1) return;
        c.ring(x, y, r0 + (r1 - r0) * s, .5, (float) (.8 * (1 - s)));
    }

    /* PAC: jacks down, triple launcher raised to 34 deg with settle, cover pops, two missiles leave and climb. */
    private static void pac(ThreatCanvas c, double t) {
        c.sil("M5 21.2 H33.6 L35.4 19.6 H41.2 L42.6 21 V22.8 H5 Z");
        c.rectSil(35.8, 16.4, 5, 3.2, false);
        c.dl("M36.8 17.4 H39.8 M36.8 18.5 H39.8");
        c.hotDot(40.2, 16.9, .45, t > .5 && blink(t, 4) ? 1f : .1f);
        for (double x : new double[]{10.6, 15.2}) { c.circleSil(x, 25, 2); c.dot(x, 25, .55); }
        double j = ease(seg(t, .85, 1.25)) * 3.6;
        c.line(6.2, 22.8, 6.2, 22.8 + j, 1.15, 1f); c.line(5.2, 22.8 + j, 7.2, 22.8 + j, 1.15, 1f);
        c.line(31, 22.8, 31, 22.8 + j, 1.15, 1f); c.line(30, 22.8 + j, 32, 22.8 + j, 1.15, 1f);
        final double px = 9.2, py = 20.4, L = 20, H = 6.9, MAX = 34;
        double e = seg(t, 1.25, 1.95), a = MAX * (ease(e) + .06 * Math.sin(e * Math.PI) * (e > .7 ? 1 : 0));
        double[][] launches = {{0, 2.05, 1.95}, {1, 2.5, 2.4}};   // canister, fire time, cover time
        for (double[] l : launches) { double k = t - l[1]; if (k > 0 && k < .18) a += 1.4 * Math.sin(k * 70) * (1 - k / .18); }
        c.push(); c.translate(px, py); c.rotate(-a);
        c.rectSil(-.6, -.8, L + 1.4, .8, false);
        for (int i = 0; i < 3; i++) c.rectSil(0, -(.8 + H) + i * H / 3, L, H / 3, false);
        for (double rx : new double[]{5, 10, 15}) c.line(rx, -.8 - H, rx, -.8, .5, .95f);
        c.pop();
        double r = -a * D2R, cs = Math.cos(r), sn = Math.sin(r);
        java.util.function.DoubleBinaryOperator wx = (lx, ly) -> px + lx * cs - ly * sn, wy = (lx, ly) -> py + lx * sn + ly * cs;
        double atx = wx.applyAsDouble(12, -.8), aty = wy.applyAsDouble(12, -.8), bx = 21.6, by = 21.2;
        c.line(bx, by, bx + (atx - bx) * .55, by + (aty - by) * .55, 1.15, 1f);
        c.line(bx, by, atx, aty, .5, .95f);
        double ux = Math.cos(a * D2R), uy = -Math.sin(a * D2R);
        for (int i = 0; i < 3; i++) {
            double mid = -(.8 + H) + i * H / 3, s = 0;
            for (double[] l : launches) if ((int) l[0] == i) s = seg(t, l[2], l[2] + .35);
            double ox = wx.applyAsDouble(L, mid) + ux * s * 6, oy = wy.applyAsDouble(L, mid) + uy * s * 6 + s * s * 5;
            c.push(); c.translate(ox, oy); c.rotate(-a + s * 220); c.alpha *= (float) (1 - s);
            c.rectSil(0, 0, .8, H / 3, true);
            c.pop();
        }
        for (double[] l : launches) {
            double s = seg(t, l[1], l[1] + .55), my = -(.8 + H) + l[0] * H / 3 + H / 6;
            double mx = wx.applyAsDouble(L + .9, my), mmy = wy.applyAsDouble(L + .9, my);
            if (s > 0 && s < 1) {
                double d = 1 + ease(s) * 16, pitch = s * s * 9 * D2R, vx = Math.cos(a * D2R + pitch), vy = -Math.sin(a * D2R + pitch);
                double hx = mx + ux * d + (vx - ux) * d * .5, hy = mmy + uy * d + (vy - uy) * d * .5;
                double tx = hx - vx * 2.6, ty = hy - vy * 2.6, qx = (mx + hx) / 2 + ux, qy = (mmy + hy) / 2 + uy;
                double[] trail = new double[18];
                for (int k = 0; k <= 8; k++) { double u = k / 8.0, v = 1 - u; trail[2 * k] = v * v * mx + 2 * v * u * qx + u * u * tx; trail[2 * k + 1] = v * v * mmy + 2 * v * u * qy + u * u * ty; }
                c.stroke(trail, false, .9, c.ink, (float) (.9 - s * .55));
                c.line(tx, ty, hx, hy, 1.15, 1f);
                c.hotDot(mx, mmy, 2.4 * (1 - s) + .2, (float) Math.max(0, 1 - s * 1.6));
                c.hotDot(hx - vx * 3, hy - vy * 3, .5 + .35 * Math.abs(Math.sin(t * 50)), 1f);
            }
            for (int q = 0; q < 2; q++) puff(c, mx - ux * (1 + q * 2), mmy - uy * (1 + q * 2) + q, seg(t, l[1] + q * .06, l[1] + .7), .4, 2.6 + q);
        }
        for (int q = 0; q < 4; q++) { double t0 = launches[q >> 1][1]; puff(c, 8 + q * 5, 23.6, seg(t, t0 + .04 * q, t0 + .75), .3, 2.4); }
    }

    /* RDR: antenna spins up (edge-on narrows, back darkens), beam fan and pulses when facing out, lamps blink. */
    private static void rdr(ThreatCanvas c, double t) {
        c.sil("M33.4 17.2 H38.6 L41.4 20.2 V23.2 H33.4 Z");
        c.dl("M35 18.4 H38.2 L39.8 20.2 H35 Z");
        c.rectSil(8, 15.2, 24.6, 8, false);
        c.dl("M8 17.4 H32.6 M24 15.2 V23.2");
        c.dl("M6.8 23.2 H42");
        for (double x : new double[]{12, 16.8, 37.2}) { c.circleSil(x, 25.2, 2); c.dot(x, 25.2, .55); }
        c.rectSil(19.4, 9.4, 1.6, 5.8, false);
        c.hotDot(40.4, 16.6, .55, blink(t, 3) ? 1f : .15f);
        for (int i = 0; i < 4; i++) c.hotRect(9.6 + i * 1.6, 19, .9, .9, ((int) Math.floor(t * 7 + i * 1.7)) % 3 == 0 ? 1f : .12f);
        double w = 2 * Math.PI / 1.2, ang = t < .8 ? w * t * t / 1.6 : w * (t - .4), cc = Math.cos(ang), sx = Math.max(Math.abs(cc), .05);
        double facing = cc > .35 && t > 1 ? 1 : 0, spread = 1.2 + 4 * cc;
        if (facing > 0) c.fill(new double[]{31.4, 5.8, 47, 5.8 - spread, 47, 5.8 + spread}, c.ink, (float) (.18 * cc));
        c.push(); c.translate(20.2, 5.8); c.scale(sx, 1); c.translate(-20.2, -5.8);
        c.rectSil(9.2, 3.2, 22, 5.2, cc < 0);
        c.dl("M12.9 3.2 V8.4 M16.6 3.2 V8.4 M20.2 3.2 V8.4 M23.8 3.2 V8.4 M27.5 3.2 V8.4 M9.2 5.8 H31.2", cc >= 0 ? .95f : .25f);
        c.pop();
        c.dl("M20.2 8.4 V9.4 M17.6 9.4 H22.8");
        for (int k = 0; k < 3; k++) {
            double ph = ((t * 1.5) + k / 3.0) % 1;
            c.push(); c.translate(32.4 + ph * 11, 5.8); c.scale(1, .6 + ph * 1.1);
            c.dl("M0 -3 Q2.4 0 0 3", (float) (facing * (1 - ph)));
            c.pop();
        }
    }

    /* FTR: approaches and banks, afterburner flickers, speed lines, two flares, then a missile off the wing. */
    private static void ftr(ThreatCanvas c, double t) {
        double[][] lines = {{3.5, 0}, {7, .45}, {41, .2}, {44.5, .7}};
        for (double[] l : lines) { double y = ((t * 32 + l[1] * 34) % 36) - 4; c.line(l[0], y, l[0], y + 4.5, .5, .55f); }
        for (int i = 0; i < 2; i++) {
            double s = seg(t, 1.55 + i * .12, 2.3 + i * .12);
            if (s <= 0 || s >= 1) continue;
            double side = i == 1 ? 1 : -1;
            c.hotDot(24 + side * (3 + s * 9), 22 + s * 9 + s * s * 4, .9 - .4 * s, (float) (1 - s));
        }
        double len = 2.2 + 1.6 * Math.abs(Math.sin(t * 41)) + .8 * Math.abs(Math.sin(t * 17));
        double sc = .55 + .45 * ease(seg(t, .15, 1.2)), roll = 1 - .16 * Math.sin(t * 2.4), rot = 6 * Math.sin(t * 2.4) * (1 - seg(t, 2, 2.9) * .6);
        c.push(); c.translate(24, 15); c.rotate(rot); c.scale(sc * roll, sc); c.translate(-24, -15);
        c.hotPoly(new double[]{22.9, 27.6, 24, 28.4 + len, 25.1, 27.6}, 1f);
        c.sil(JET);
        c.dl("M24 4.4 C24.6 5.4 24.7 7 24 8.6 C23.3 7 23.4 5.4 24 4.4 Z M22.5 12.4 L22.2 19.6 M25.5 12.4 L25.8 19.6");
        c.pop();
        double m = seg(t, 2.1, 2.85);
        if (m > 0 && m < 1) {
            double y0 = 17.5, y = y0 - ease(m) * 20, x = 31.5 + m * 1.5;
            c.line(31.5, y0 + 2, x, y + 2.4, .9, (float) (.85 - m * .5));
            c.line(x, y + 2.4, x, y, 1.15, 1f);
        }
    }

    /* BMR: contrails lengthen, engines pulse, bomb bay opens and a stick of bombs falls away. */
    private static void bmr(ThreatCanvas c, double t) {
        double L = Math.min(9, Math.max(0, (t - 1) * 7));
        double[][] tr = {{31.4, 18.8}, {37.4, 21.8}, {16.6, 18.8}, {10.6, 21.8}};
        for (double[] p : tr) c.line(p[0], p[1], p[0], p[1] + L, .5, .6f);
        for (int i = 0; i < 4; i++) {
            double s = seg(t, 1.8 + i * .22, 2.6 + i * .22);
            if (s <= 0 || s >= 1) continue;
            double sc = 1 - .6 * s;
            c.ellipseSil(24, 14 + s * 13, .55 * sc, 1.1 * sc, (float) (1 - s * .8));
        }
        c.sil(BOMBER);
        double[][] pods = {{30.6, 14.6}, {36.6, 17.6}, {15.8, 14.6}, {9.8, 17.6}};
        for (int i = 0; i < 4; i++) {
            c.rectSil(pods[i][0], pods[i][1], 1.6, 4.2, false);
            c.hotDot(pods[i][0] + .8, pods[i][1] + 4.4, .5, (float) (.45 + .55 * Math.abs(Math.sin(t * 9 + i))));
        }
        double o = ease(seg(t, 1.4, 1.75)) * 1.1;
        c.rectSil(23.1 - o, 12, .9, 5, true);
        c.rectSil(24 + o, 12, .9, 5, true);
    }

    /* NAV: sea and bow wave, mast radar turns, gun elevates and fires twice, a VLS round launches vertically. */
    private static void nav(ThreatCanvas c, double t) {
        c.sil("M2.4 18.8 H39.6 L45.6 16.6 L42 23.6 H5.4 Z");
        c.sil("M12 18.8 V14.2 H27 V18.8 Z"); c.sil("M19.6 14.2 V10.4 H26 V14.2 Z");
        c.sil("M13.4 14.2 V11 H16.4 V14.2 Z"); c.sil("M32 18.8 V17.2 H35.4 V18.8 Z");
        c.dl("M23 10.4 V4.2 M20.8 6.4 H25.2 M28.4 18.8 V17.6 H31");
        c.dashed(0, 25.8, 48, 25.8, 1.8, 1.2, t * 5, .5, .95f);
        c.dashed(3, 27.6, 45, 27.6, 1, 2.2, t * 3, .5, .6f);
        double sx = Math.max(Math.abs(Math.cos(t * 4.4)), .08);
        c.push(); c.translate(23, 3.5); c.scale(sx, 1); c.translate(-23, -3.5); c.rectSil(21, 3, 4, 1.1, false); c.pop();
        double el = (4 + 16 * ease(seg(t, .9, 1.4))) * D2R, rec = 0, fl = 0;
        for (double t0 : new double[]{1.6, 2.0}) {
            double k = t - t0;
            if (k > 0 && k < .12) rec = Math.max(rec, 1 - k / .12);
            if (k > 0 && k < .15) fl = Math.max(fl, 1 - k / .15);
        }
        double bl = 4.6 - rec * 1.2, gx = 35.4 + bl * Math.cos(el), gy = 17.9 - bl * Math.sin(el);
        c.line(35.4, 17.9, gx, gy, 1.15, 1f);
        c.hotDot(gx + Math.cos(el) * .8, gy - Math.sin(el) * .8, 1.6 * fl, (float) fl);
        for (int i = 0; i < 2; i++) {
            double s = seg(t, 1.6 + i * .4, 2.1 + i * .4);
            if (s <= 0 || s >= 1) continue;
            double d = s * 14, x = gx + Math.cos(el) * d, y = gy - Math.sin(el) * d;
            c.line(x - Math.cos(el) * 1.6, y + Math.sin(el) * 1.6, x, y, .5, (float) (1 - s));
        }
        double v = seg(t, 2.25, 2.95);
        if (v > 0 && v < 1) {
            double y = 18.6 - ease(v) * 20;
            c.line(29.6, 18.6, 29.6, y + 2.6, .9, (float) (.9 - v * .5));
            c.line(29.6, y + 2.6, 29.6, y, 1.15, 1f);
        }
        for (int q = 0; q < 2; q++) puff(c, 29.6 + (q == 1 ? 2 : -2), 18.4, seg(t, 2.25 + q * .05, 2.85), .4, 2.4);
        c.dl("M44.6 21.8 Q46.8 22.4 47.6 24.2", (float) (.4 + .6 * Math.abs(Math.sin(t * 5))));
    }

    /* ASM: launch flash on the coastal cliff, the missile climbs then skims the waves throwing spray,
       its seeker beam reaches your ship and lock brackets close, then the pop-up dive. */
    // One smooth Catmull-Rom path (launch arc -> sea skim -> pop-up -> dive), walked by arc length with a speed profile (same as the demo).
    private static final double[][] ASM_K = {{9, 13.2}, {11.6, 10.2}, {15, 9.4}, {19, 13.6}, {22.5, 19.6}, {26, 21.3}, {31, 21.4}, {35.4, 19.6}, {38.6, 16.8}, {41.2, 19}, {42.6, 21.6}};
    private static final int ASM_N = 240;
    private static final double[] ASM_LUT = new double[ASM_N + 1];
    static {
        double[] prev = asmSpline(0);
        for (int q = 1; q <= ASM_N; q++) { double[] cur = asmSpline(q / (double) ASM_N); ASM_LUT[q] = ASM_LUT[q - 1] + Math.hypot(cur[0] - prev[0], cur[1] - prev[1]); prev = cur; }
    }
    private static double[] asmSpline(double u) {
        int n = ASM_K.length - 1; double x = u * n; int i = Math.min(n - 1, (int) Math.floor(x)); double f = x - i, tt = f * f, ttt = tt * f;
        double[] p0 = ASM_K[Math.max(0, i - 1)], p1 = ASM_K[i], p2 = ASM_K[i + 1], p3 = ASM_K[Math.min(n, i + 2)], out = new double[2];
        for (int k = 0; k < 2; k++) out[k] = .5 * (2 * p1[k] + (-p0[k] + p2[k]) * f + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * tt + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * ttt);
        return out;
    }
    private static double[] asmByLength(double fr) {
        double L = fr * ASM_LUT[ASM_N]; int lo = 0, hi = ASM_N;
        while (hi - lo > 1) { int mid = (lo + hi) >> 1; if (ASM_LUT[mid] < L) lo = mid; else hi = mid; }
        double span = ASM_LUT[hi] - ASM_LUT[lo]; if (span <= 0) span = 1;
        return asmSpline((lo + (L - ASM_LUT[lo]) / span) / ASM_N);
    }
    /** Accelerates off the rail; fastest in the dive. */
    static double asmFrac(double t) { double x = Math.max(0, Math.min(1, (t - .35) / 2.6)); return x * (.7 + .3 * x); }
    static double[] asmAt(double t) { double[] p = asmByLength(asmFrac(t)); if (t > 1.05 && t < 2.25) p[1] += .18 * Math.sin(t * 9); return p; }
    private static double asmHeading(double t) { double[] a = asmAt(Math.max(.36, t - .09)), b = asmAt(t + .03); return Math.atan2(b[1] - a[1], b[0] - a[0]) / D2R; }
    private static void asm(ThreatCanvas c, double t) {
        c.dashed(12, 24, 48, 24, 1.8, 1.2, t * 5, .5, .95f);
        c.dashed(14, 26.4, 48, 26.4, 1, 2.2, t * 3, .5, .6f);
        c.sil("M0 30 V16.2 L3.2 14.6 L6.4 15.2 L9.6 14.4 L11.4 17 L12.6 24 V30 Z");
        c.push(); c.translate(7, 14.2); c.rotate(-30); c.translate(-7, -14.2); c.rectSil(6.4, 12.4, 4, 1.4, false); c.pop();
        c.sil("M38.6 22 H47.4 L46.6 24 H39.6 Z");
        c.dl("M41.4 22 V20.4 H44 V22 M42.6 20.4 V18.6");
        double lock = seg(t, 2.0, 2.3), bl = t > 2.2 ? (blink(t, 8) ? 1 : .35) : lock;
        if (bl > 0) c.dl("M37.4 18.4 V17.2 H38.6 M47.4 17.2 H48.6 V18.4 M37.4 25 V26.2 H38.6 M47.4 26.2 H48.6 V25", (float) bl);
        double lf = seg(t, .3, .6);
        if (t > .3) c.hotDot(9.6, 12.6, 2 * (1 - lf) + .2, (float) (1 - lf));
        for (int q = 0; q < 2; q++) puff(c, 8 + q * 2, 13 - q, seg(t, .32 + q * .08, 1.1), .4, 2.6);
        double bs = seg(t, .78, 1.4);
        if (bs > 0 && bs < 1) { double[] b0 = asmAt(.78); c.push(); c.translate(b0[0] - 2.5 - bs * 2, b0[1] + bs * bs * 9); c.rotate(bs * 260); c.alpha *= (float) (1 - bs); c.rectSil(-1.2, -.55, 2.4, 1.1, false); c.pop(); }
        if (t >= .35 && t < 2.95) {
            double[] p = asmAt(t);
            double ang = asmHeading(t) + (t > 1.05 && t < 2.25 ? 2 * Math.cos(t * 9) : 0), sc = .78 + .27 * asmFrac(t);
            double[] trail = new double[22];
            for (int q = 0; q <= 10; q++) { double[] w = asmAt(Math.max(.35, t - .7 + .7 * q / 10.0)); trail[2 * q] = w[0]; trail[2 * q + 1] = w[1]; }
            c.stroke(trail, false, .9, c.ink, .75f);
            c.push(); c.translate(p[0], p[1]); c.rotate(ang); c.scale(sc);
            c.hotPoly(new double[]{-4, -.4, -5.6 - 1.2 * Math.abs(Math.sin(t * 45)), 0, -4, .4}, 1f);
            c.sil("M-4 -.6 H2.4 L4.2 0 L2.4 .6 H-4 Z");
            c.sil("M-4 -.6 L-4.8 -2 H-3.7 L-2.8 -.6 Z M-4 .6 L-4.8 1.8 H-3.7 L-2.8 .6 Z M-1.2 .6 L-2.2 1.6 H-.5 L.4 .6 Z");
            c.pop();
        }
        if (t > 1.15 && t < 2.3) {
            double[] p = asmAt(Math.min(t, 2.25));
            for (int q = 0; q < 3; q++) { double ph = ((t * 3) + q / 3.0) % 1; c.dot(p[0] - 3 - ph * 4, 23.4 - ph * 1.2 + ph * ph * 1.4, .35 * (1 - ph)); }
        }
        if (t > 2.0 && t < 2.95) { double[] n = asmAt(t); c.dashed(n[0] + 4, n[1], 43, 22.4, .8, 1, -t * 6, .5, blink(t, 6) ? .9f : .4f); }
        double hb = seg(t, 2.9, 3.0);
        if (hb > 0) c.hotDot(42.6, 21.6, 2.6 * hb, (float) hb);
    }

    /* DET (red): wavefronts sweep toward your jet, it jinks, the lock box lags then tightens, a diamond locks on. */
    private static double jx(double t) { return 30 + 3.2 * Math.sin(t * 3.1) * seg(t, .6, 1.2); }
    private static double jy(double t) { return 15 + 1.2 * Math.sin(t * 4.7) * seg(t, .6, 1.2); }
    static final String HELI = "M24 3.6 C26.3 3.6 27.3 6.2 27.3 9.2 L27.3 14.8 C27.3 17.4 25.9 18.9 24 18.9 C22.1 18.9 20.7 17.4 20.7 14.8 L20.7 9.2 C20.7 6.2 21.7 3.6 24 3.6 Z";
    /** Main rotor angle (deg): spins up during the first second, then 3 turns a second. */
    public static double rotorDeg(double t) { return t < 1 ? 540 * t * t : 540 + 1080 * (t - 1); }
    /* HEL: attack helicopter (user 10-19): main rotor spins up with a faint disc, downwash ripples, tail rotor flicker,
       nose dips into the attack and an AGM leaves the right stub wing. */
    private static void hel(ThreatCanvas c, double t) {
        for (int k = 0; k < 2; k++) {   // downwash ripples
            double ph = ((t * .9) + k * .5) % 1;
            if (t > .4) c.ring(24, 11, 13 + ph * 6, .4, (float) (.35 * (1 - ph) * seg(t, .4, 1)));
        }
        double dip = 1 - .1 * ease(seg(t, 1.4, 1.9));   // nose down for the run: the top view foreshortens
        c.push(); c.translate(24, 15); c.scale(1, dip); c.translate(-24, -15);
        c.rectSil(23.35, 18.4, 1.3, 8.8, false);   // tail boom
        c.rectSil(21, 24.4, 6, 1.1, false);        // stabiliser
        c.line(25.7, 25 + (blink(t, 14) ? .6 : 0), 25.7, 28.4 - (blink(t, 14) ? 0 : .6), .5, .85f);   // tail rotor flicker
        c.rectSil(16.4, 11.4, 15.2, 1.8, false);   // stub wings
        boolean fired = t > 1.95;
        c.rectSil(16.2, 9.8, 1.3, 4.4, true);
        if (!fired) c.rectSil(30.5, 9.8, 1.3, 4.4, true);
        c.sil(HELI);
        c.dl("M22.6 6.2 C23.4 5.4 24.6 5.4 25.4 6.2");   // canopy frame
        c.pop();
        // main rotor: disc + four blades + hub
        double sp = seg(t, 0, 1);
        c.ring(24, 11, 13, .35, (float) (.25 * sp));
        c.push(); c.translate(24, 11); c.rotate(rotorDeg(t));
        for (int i = 0; i < 4; i++) { c.rotate(90); c.line(0, 0, 13, 0, .8, (float) (.95 - .45 * sp)); }
        c.pop();
        c.dot(24, 11, .9);
        // AGM off the right wing: smoke puff, flame dot, climbing away
        double m = seg(t, 1.95, 2.75);
        puff(c, 31.2, 12, m, .5, 3.2);
        if (m > 0 && m < 1) {
            double y = 12 - ease(m) * 13, x = 31.2 + m * 1.2;
            c.line(31.2, 12.5, x, y + 2.2, .7, (float) (.8 - m * .5));
            c.rectSil(x - .5, y - 1.6, 1, 3.4, true);
            c.hotDot(x, y + 2.2, .7, (float) (1 - m * .4));
        }
    }

    /* LCK: your jet in the middle, a reticle snapping shut on it, then the lock dot blinking fast. */
    private static void lck(ThreatCanvas c, double t) {
        c.push(); c.translate(24, 15); c.scale(.5); c.translate(-24, -15); c.sil(JET); c.pop();
        double k = ease(seg(t, 0, .6)), r = 14 - 7 * k;
        c.ring(24, 15, r, .8, 1f);
        c.line(24 - r - 3, 15, 24 - r + 2, 15, .8, 1f); c.line(24 + r - 2, 15, 24 + r + 3, 15, .8, 1f);
        c.line(24, 15 - r - 3, 24, 15 - r + 2, .8, 1f); c.line(24, 15 + r - 2, 24, 15 + r + 3, .8, 1f);
        if (t > .6) c.hotDot(24, 15, 1.1, blink(t, 10) ? 1f : .25f);
    }

    private static void det(ThreatCanvas c, double t) {
        double x = jx(t), y = jy(t), bx = jx(Math.max(0, t - .3)), by = jy(Math.max(0, t - .3));
        c.push(); c.translate(x, y); c.rotate(-14 * Math.cos(t * 3.1) * seg(t, .6, 1.2)); c.scale(.42); c.translate(-24, -15);
        c.sil(JET);
        c.pop();
        double s = 1.25 - .25 * ease(seg(t, .2, 1.1)) - (t > 1.6 ? .08 * ease(seg(t, 1.6, 2)) : 0);
        c.push(); c.translate(bx, by); c.scale(s);
        c.dl("M-7 -8 H-8.4 V-6.4 M7 -8 H8.4 V-6.4 M-7 8 H-8.4 V6.4 M7 8 H8.4 V6.4", t > 1.8 ? (blink(t, 8) ? 1f : .4f) : 1f);
        c.pop();
        double dz = seg(t, 1.6, 2.1);
        if (dz > 0) {
            c.push(); c.translate(bx, by); c.rotate(45 * (1 - ease(dz))); c.scale(1.6 - .6 * ease(dz));
            c.dl("M0 -5.2 L5.2 0 L0 5.2 L-5.2 0 Z", (float) dz);
            c.pop();
        }
        for (int k = 0; k < 3; k++) {
            double ph = ((t * 1.2) + k / 3.0) % 1;
            c.push(); c.translate(3 + ph * (bx - 12), by); c.scale(1.2 - ph * .55);
            c.dl("M0 -6 Q-2.6 0 0 6", (float) Math.sin(ph * Math.PI));
            c.pop();
        }
        c.dashed(3, by, bx - 9, by, .8, 1, -t * 6, .5, .95f);
    }
}
