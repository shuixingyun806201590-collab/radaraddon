package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Second-wave cut-in "敌方空中打击群出动" (user 10-26, many rounds in the preview docs/ai/previews/campaign-contest-hud.html, drawStrike,
 * accepted with "ok 开始做下一个新动画"), started by ContestHud.strike. One camera flying with the strike group over a sunset cloud sea:
 * <ul>
 * <li>two loose vics of three Tu-22M3s, the left nearer and lower, the right well ahead and higher, each bomber wandering in its
 * slot, contrails streaming back; the cut opens off the left vic's left wingman and cranes up and out over the vics' left flank;</li>
 * <li>a Su-35 pair roars in from behind the lens on afterburner as it shakes, the frame punching wide: the lead rips by low on the
 * right into a hard climbing turn left; the wingman, already pulling into a barrel roll before it enters the frame, corkscrews
 * through and rolls out into a climbing turn the other way, wingtip vapour in the pull, the two splitting into the distance.</li>
 * </ul>
 * The fighters fly: only bank, pull and throttle are given and path and attitude are integrated (JETS, 240 Hz); the bombers'
 * attitude comes from their motion (lift = gravity + acceleration); the camera's aim and zoom run through a critically damped spring
 * (CAMS, 240 Hz). Aircraft are CutMesh flat cel meshes. Top-level class; no lambdas on the render path.
 */
final class StrikeCut {
    static final double D = 7.2, Y = 56, BW = 390, BH = 92;
    static final double V = 230, DECK = -130;   // the group's speed (m/s); the cloud tops (m, group frame)
    static final double[] SUN = {-38, 10};   // the sun's bearing and elevation (deg), low ahead on the left
    /** The two vics' leads (group frame, m): the left one nearer and lower, the right one well ahead and higher. */
    static final double[][] GRP = {{-60, 0, 80}, {115, 22, 340}};
    /** Each vic's slots (lateral, up, along) - loose, and not mirror images. */
    static final double[][][] SLOT = {{{0, 0, 0}, {-40, -4, -56}, {44, -7, -47}}, {{0, 0, 0}, {-46, -3, -62}, {38, -5, -50}}};
    static final double PASS = 4.4, RIP = 150;   // when the pair roars by the lens (s); how much faster than the bombers they come in (m/s)
    /** Where each jet is at the pass, from the lens (m): the lead close by it low on the right, the wingman further out and behind. */
    static final double[][] JSLOT = {{5, -3, 0}, {16, -4.5, -14}};
    static final double[] LIGHT = {Math.sin(Math.toRadians(SUN[0])) * Math.cos(Math.toRadians(16)), Math.sin(Math.toRadians(16)), Math.cos(Math.toRadians(SUN[0])) * Math.cos(Math.toRadians(16))};
    static final int HAZE = 0xB8A0B4;
    static final int SU = 0, SUD = 1, GLASS = 2, TU = 3, TUB = 4, TUD = 5, TUR = 6;
    static final int[][] PAL = {{0x2A3038, 0x9EACBC}, {0x1C2228, 0x56606A}, {0x0A1018, 0x4A6280}, {0x4A5058, 0xF2ECE0}, {0x3C424A, 0xD8D4CC}, {0x1A1E22, 0x4A5058}, {0x3A4048, 0xB4B2AA}};
    static final CutPart[] SU35 = su35(), TU22 = tu22();
    static final double SIM_HZ = 240;
    /** The fighters' flight, from PASS - .6 s: per jet, per 1/240 s {x, y, z, nose x, y, z, wing-up x, y, z, pull g}. */
    static final double[][][] JETS = jets();
    /** The camera's sprung aim per 1/240 s {yaw, pitch, zoom}. */
    static final double[][] CAMS = cams();
    static final double F = ContestHud.ZONE_F;

    private StrikeCut() {}

    /** Draws the cut at t s after it started; the band's bottom (0 when not showing). */
    static int draw(GuiGraphics g, Font font, double t, int w, float minPx) {
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bh = BH, y = Y, mid = y + bh / 2, bw = BW, gd = DECK;
        double open = ContestHud.outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) ContestHud.flicker(t, D - .4, D);
        double[] cam = camAt(t);
        CutMesh.lens(cam, cx, mid);
        double fz = cam[5];
        double roar = Math.exp(-sq((t - PASS - .08) / .22)) + .7 * Math.exp(-sq((t - PASS - .2) / .22));   // the scene (not the text) shakes as they rip past
        double amp = .1 + 2.6 * roar, shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy);
        c.rotate(-1.5 + 2.5 * ease(seg(t, 1.2, 3.9)) - 1.5 * ease(seg(t, 4.2, 6.5)) + 1.4 * roar * Math.sin(t * 29));
        c.translate(-cx, -mid);
        // the sky: deep blue overhead to a burning horizon, hotter toward the sun
        double yw = Math.toRadians(cam[3]), hzS = CutMesh.pr(cam[0] + Math.sin(yw) * 40000, gd, cam[2] + Math.cos(yw) * 40000)[1];
        double sb = Math.toRadians(SUN[0]), se = Math.toRadians(SUN[1]);
        double[] sun = CutMesh.pr(cam[0] + Math.sin(sb) * Math.cos(se) * 9000, cam[1] + Math.sin(se) * 9000, cam[2] + Math.cos(sb) * Math.cos(se) * 9000);
        double sk = 46 * fz * 1.6;
        c.fill(ContestHud.rect(cx - 270, hzS - 2000, 540, 2000), 0x0C1A3A, 1f);
        CutMesh.grad(c, cx - 270, hzS - sk * 3, 540, sk * 3 + 1, new double[]{0, .4, .72, .9, 1}, new int[]{0x0C1A3A, 0x24427A, 0x6A7AA8, 0xD89A78, 0xFFC890});
        boolean sunIn = sun[2] > 0;
        if (sunIn) CutMesh.glow(c, sun[0], sun[1], 260, new double[]{0, .25, 1}, new double[]{.75, .3, 0}, new int[]{0xFFD696, 0xFFAA64, 0xFF8C50}, 12);
        for (int i = 0; i < 9; i++) {   // far cloud towers on the horizon, their tops lit gold on the sun side
            double bx = (ContestHud.fHash(i + 40) - .5) * 26000, bz = 9000 + 16000 * ContestHud.fHash(i + 50) - V * t;
            double[] base = CutMesh.pr(bx, gd, bz);
            if (base[2] < 100) continue;
            double k = F * fz / base[2], H = 250 + 450 * ContestHud.fHash(i + 60), W = H * (1.1 + .6 * ContestHud.fHash(i + 70));
            int lit = ContestHud.mix(0xE0B0A8, 0xFFE0B8, Math.max(0, .5 + .5 * Math.cos(Math.atan2(bx - cam[0], bz - cam[2]) - sb)));
            for (int j = 0; j < 4; j++) {
                double r = W * (.5 - j * .09) * k, yy = base[1] - H * k * (j / 3.2);
                CutMesh.ellipse(c, base[0] + (ContestHud.fHash(i * 7 + j) - .5) * W * .5 * k, yy, r, r * .55, j < 2 ? 0xB898A8 : lit, .7f);
            }
        }
        // the cloud sea: a lit floor to the horizon, its tops streaming back under the lens at the group's speed
        CutMesh.grad(c, cx - 270, hzS, 540, 160 * fz, new double[]{0, .25, 1}, new int[]{0xF0C8A8, 0xC8A8B0, 0x6A6A8A});
        c.fill(ContestHud.rect(cx - 270, hzS + 160 * fz - .3, 540, Math.max(0, 600 - 160 * fz) + .3), 0x6A6A8A, 1f);
        if (sunIn) CutMesh.ellipse(c, sun[0], hzS + 3, 160, 5, 0xFFE8C8, .35f);   // the sun's road on the cloud sea
        List<double[]> puffs = new ArrayList<>();   // {screen x, y, depth, radius m, bearing}
        for (int i = 0; i < 140; i++) {
            double per = 3200, zr = cam[2] - 200 + ((ContestHud.fHash(i + 200) * per - V * t) % per + per) % per, x = cam[0] + (ContestHud.fHash(i + 300) - .5) * 2600, yy = gd - 6 + 14 * ContestHud.fHash(i + 400);
            double[] q = CutMesh.pr(x, yy, zr);
            if (q[2] > 30) puffs.add(new double[]{q[2], q[0], q[1], 110 + 120 * ContestHud.fHash(i + 500), Math.atan2(x - cam[0], zr - cam[2])});
        }
        sortFar(puffs);
        for (double[] p : puffs) {
            double k = F * fz / p[0], r = p[3], warm = Math.max(0, .5 + .5 * Math.cos(p[4] - sb));
            CutMesh.ellipse(c, p[1], p[2] + .16 * r * k, r * k * 1.1, .26 * r * k, 0x8A7E9A, .32f);
            CutMesh.ellipse(c, p[1], p[2], r * k, .3 * r * k, ContestHud.mix(0xD8C4CC, 0xFFD8B0, warm), .6f);
        }
        // the strike group, far to near: six Tu-22M3s with their contrails, the Su-35 pair
        List<double[]> ac = new ArrayList<>();   // {depth, kind 0 bomber / 1 lead / 2 wingman, index}
        for (int i = 0; i < 6; i++) ac.add(new double[]{CutMesh.pr(bomb(i, t))[2], 0, i});
        for (int k = 0; k < 2; k++) { double[] j = jet(k, t); ac.add(new double[]{CutMesh.pr(j[0], j[1], j[2])[2], 1 + k, k}); }
        sortFar(ac);
        for (double[] a : ac) {
            double dep = a[0];
            if (dep < 2) continue;
            double haze = Math.max(0, Math.min(.6, (dep - 250) / 2600));
            if (a[1] == 0) {
                double[][] pb = bombPose((int) a[2], t);
                for (int sd = -1; sd <= 1; sd += 2) trail(c, pb[0], 1.95 * sd, -.1, 34, 1600, t, haze, .9, fz);
                CutMesh.mesh(c, pb[0], pb[1], pb[2], TU22, LIGHT, PAL, haze, HAZE);
            } else fighter(c, (int) a[2], t, haze, fz);
        }
        c.pop();
        if (sunIn) {   // the sun's streak and a few flare ghosts across the lens
            CutMesh.ellipse(c, sun[0] + shx, sun[1] + shy, 220, 1.2, 0xFFE8C8, .2f);
            int[] ghost = {0xFFD090, 0xA0C8FF, 0xFFB0D0};
            for (int k = 1; k <= 3; k++) CutMesh.disc(c, cx + (cx - sun[0]) * k * .35, mid + (mid - sun[1]) * k * .35, 2 + k * 1.5, ghost[k - 1], .06f);
        }
        c.fill(ContestHud.rect(cx - bw / 2, top, bw, h), 0xFFE8C8, (float) (.13 * roar));   // the afterburners' flash
        c.end();
        if (t > .3) ContestHud.text(g, font, ContestHud.decode("WAVE 02", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, ContestHud.W, al, 0, 1.2);
        if (t > .5) ContestHud.text(g, font, ContestHud.decode("STRIKE PACKAGE", t - .5, .3), cx - 188 + shx, y + 20 + shy, 6, ContestHud.HOS, al, 0, 1.2);
        if (t > 2.4) ContestHud.text(g, font, ContestHud.decode("TU-22M3  ×6", t - 2.4, .3), cx + 104 + shx, y + 70 + shy, 6, ContestHud.W2, al, 0, 1.2);
        if (t > 4.4) ContestHud.text(g, font, ContestHud.decode("SU-35  ×2", t - 4.4, .3), cx + 104 + shx, y + 78 + shy, 6, ContestHud.W2, al, 0, 1.2);
        if (t > 5.5) ContestHud.text(g, font, ContestHud.decode("INBOUND", t - 5.5, .3), cx + 104 + shx, y + 86 + shy, 6, ContestHud.HOS, al, 0, 1.2);
        ContestHud.cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "ENEMY STRIKE PACKAGE INBOUND", "敌方空中打击群出动");
        return (int) Math.ceil(y + bh);
    }

    /** A Su-35: wingtip vapour in the pull, the mesh, the afterburner plumes with shock diamonds. */
    private static void fighter(ThreatCanvas c, int k, double t, double haze, double fz) {
        double[] J = jet(k, t), P = {J[0], J[1], J[2]}, fw = {J[3], J[4], J[5]}, upw = {J[6], J[7], J[8]};
        double[] s = cross(fw, upw);
        for (int tip = -1; tip <= 1; tip += 2) {   // a thin ribbon left in the air, falling back at the group's speed, widening and fading
            double[] prev = null;
            for (int n = 0; n <= 24; n++) {
                double tk = t - n * .03;
                double[] Jk = jet(k, tk), fq = {Jk[3], Jk[4], Jk[5]}, sq = cross(fq, new double[]{Jk[6], Jk[7], Jk[8]});
                double s2 = seg(Jk[9], 2.4, 4);
                double[] q = CutMesh.pr(Jk[0] + sq[0] * 7.7 * tip - fq[0] * 5, Jk[1] + sq[1] * 7.7 * tip - fq[1] * 5, Jk[2] + sq[2] * 7.7 * tip - fq[2] * 5 - V * n * .03);
                if (q[2] > 3 && prev != null && (s2 > .01 || prev[3] > .01))
                    c.line(prev[0], prev[1], q[0], q[1], Math.min(2.5, Math.max(.35, (.25 + n * .04) * F * fz / q[2])), 0xFFFFFF, (float) (.45 * (1 - n / 25.0) * Math.max(s2, prev[3]) * Math.min(1, q[2] / 60)));
                prev = q[2] > 3 ? new double[]{q[0], q[1], q[2], s2} : null;
            }
        }
        CutMesh.mesh(c, P, fw, upw, SU35, LIGHT, PAL, haze, HAZE);
        for (int sd = -1; sd <= 1; sd += 2) {   // on afterburner all the way up
            double[] n = CutMesh.pr(P[0] - fw[0] * 10.9 + s[0] * 1.38 * sd - upw[0] * .2, P[1] - fw[1] * 10.9 + s[1] * 1.38 * sd - upw[1] * .2, P[2] - fw[2] * 10.9 + s[2] * 1.38 * sd - upw[2] * .2);
            if (n[2] < 2) continue;
            double kz = F * fz / n[2], r = Math.min(5, Math.max(.4, .45 * kz)), L = 6 + 1.5 * Math.sin(t * 43 + sd);
            double[] e = CutMesh.pr(P[0] - fw[0] * (10.9 + L) + s[0] * 1.38 * sd, P[1] - fw[1] * (10.9 + L) + s[1] * 1.38 * sd, P[2] - fw[2] * (10.9 + L) + s[2] * 1.38 * sd);
            if (e[2] > 1) {
                CutMesh.disc(c, n[0], n[1], r * 2.6, 0xFF9A40, .22f);
                c.line(n[0], n[1], e[0], e[1], Math.max(.6, r * 1.2), 0xFFB050, .6f);
                c.line(n[0], n[1], (n[0] + e[0]) / 2, (n[1] + e[1]) / 2, Math.max(.35, r * .55), 0xFFF0C0, .9f);
                for (int m = 1; m <= 3; m++) CutMesh.disc(c, n[0] + (e[0] - n[0]) * m / 4, n[1] + (e[1] - n[1]) * m / 4, Math.max(.25, r * .32), 0xFFF6DC, .7f);
            }
            CutMesh.disc(c, n[0], n[1], r * .85, 0xFFF6DC, 1f);
        }
    }

    /** A contrail from a point behind an engine: a ribbon widening back, its puffs streaming back with the air. */
    private static void trail(ThreatCanvas c, double[] P, double b, double cc, double back0, double len, double t, double haze, double wid, double fz) {
        double[] prev = null;
        int rib = ContestHud.mix(0xFFF8F0, HAZE, haze * .6), puff = ContestHud.mix(0xFFFFFF, HAZE, haze * .6);
        for (int k = 0; k <= 18; k++) {
            double d = back0 + len * Math.pow(k / 18.0, 1.6), w = wid * (1 + d / 90);
            double[] q = CutMesh.pr(P[0] + b + 3 * Math.sin(d * .004 + b), P[1] + cc + 2 * Math.sin(d * .006), P[2] - d);
            if (q[2] < 4) { prev = null; continue; }
            if (prev != null) c.line(prev[0], prev[1], q[0], q[1], Math.min(12, Math.max(.35, w * F * fz / q[2])), rib, (float) (.5 * Math.min(1, (d - back0) / 40 + .2) * (1 - k / 19.0) * Math.min(1, q[2] / 200)));
            prev = q;
        }
        for (int k = 0; k < 14; k++) {   // the turbulent puffs near the aircraft
            double d = back0 + ((k * 23 + V * t) % 322);
            double[] q = CutMesh.pr(P[0] + b + .5 * Math.sin(k * 2.1), P[1] + cc + .4 * Math.cos(k * 1.7), P[2] - d);
            if (q[2] < 4) continue;
            CutMesh.disc(c, q[0], q[1], Math.max(.3, wid * (1.1 + d / 80) * F * fz / q[2]), puff, (float) (.22 * Math.min(1, (d - back0) / 50) * (1 - (d - back0) / 330)));
        }
    }

    /* ---------------- the group ---------------- */

    /** Bomber i (0-2 the left vic, 3-5 the right) wandering a little in its slot (group frame, m). */
    static double[] bomb(int i, double t) {
        double[] G = GRP[i / 3], o = SLOT[i / 3][i % 3];
        return new double[]{G[0] + o[0] + 2.5 * Math.sin(t * .37 + i * 1.7), G[1] + o[1] + 1.4 * Math.sin(t * .53 + i * 2.3), G[2] + o[2] + 3 * Math.sin(t * .29 + i * .9)};
    }

    /** Bomber i's {position, nose, wing-up} from its motion: world velocity = the group's plus its own; lift = gravity + acceleration. */
    static double[][] bombPose(int i, double t) {
        double hh = .1;
        double[] P = bomb(i, t), A = bomb(i, t - hh), B = bomb(i, t + hh);
        double[] v = {(B[0] - A[0]) / (2 * hh), (B[1] - A[1]) / (2 * hh), (B[2] - A[2]) / (2 * hh) + V};
        double[] acc = new double[3];
        for (int j = 0; j < 3; j++) acc[j] = (B[j] - 2 * P[j] + A[j]) / (hh * hh);
        double[] f = CutMesh.unit(v[0], v[1], v[2]);
        double[] up = {acc[0], acc[1] + 9.8, 0};   // speeding up or easing off along the run is the engines' business, not the wings'
        double d = up[0] * f[0] + up[1] * f[1] + up[2] * f[2];
        for (int j = 0; j < 3; j++) up[j] -= f[j] * d;
        double ul = Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]);
        if (ul < 1e-12) ul = 1;
        return new double[][]{P, f, {up[0] / ul, up[1] / ul, up[2] / ul}};
    }

    /** The lens: off the left vic's left wingman, then craning up and out to above the vics' left flank. */
    static double[] camPos(double t) {
        double d = .5 - .5 * Math.cos(Math.PI * seg(t, 1.2, 3.9));
        return new double[]{-160 + 8 * d + .5 * Math.sin(t * .6), -9 + 25 * d, 40 - 5 * t - 60 * d};
    }

    private static double smooth(double x) { return x * x * (3 - 2 * x); }

    /** Jet k's controls u s after the pass: {bank (rad, + = left), pull (g), thrust (m/s2)} - every input eases in and out. */
    static double[] ctl(int k, double u) {
        double buf = .012 * Math.sin(u * 2.1 + k * 2);   // a slow, slight sway in the air, no twitching
        if (k == 0) return new double[]{Math.toRadians(55) * smooth(seg(u, .15, .9)) + buf, 1 + 3.2 * smooth(seg(u, .15, .9)) - .6 * smooth(seg(u, 1.6, 2.6)), 28 * smooth(seg(u, 0, .6))};
        double r = seg(u, -.5, 1.2), roll = (2 * Math.PI + Math.toRadians(50)) * (r - Math.sin(2 * Math.PI * r) / (2 * Math.PI));   // the barrel roll right round and on into a 50-degree bank, in one movement
        return new double[]{-roll + buf, 1 + 4 * smooth(seg(u, -.75, -.1)) - smooth(seg(u, 1.0, 1.9)), 28 * smooth(seg(u, 0, .6))};
    }

    /** The fighters flown from their controls (lift along wing-up, gravity, thrust along the nose), from PASS - .6 s. */
    private static double[][][] jets() {
        double[] A = camPos(PASS);
        double t0 = PASS - .6, dt = 1 / SIM_HZ;
        double[][][] out = new double[2][][];
        for (int j = 0; j < 2; j++) {
            double[] s0 = JSLOT[j];
            double[] p = {A[0] + s0[0], A[1] + s0[1], A[2] + s0[2] + RIP * (t0 - PASS)}, v = {0, 0, V + RIP};   // relative position, world velocity
            List<double[]> tab = new ArrayList<>();
            for (int i = 0; t0 + i * dt <= D + .5; i++) {
                double[] cu = ctl(j, t0 + i * dt - PASS);
                double bk = cu[0], n = cu[1], th = cu[2];
                double[] d = CutMesh.unit(v[0], v[1], v[2]);
                double[] ul = CutMesh.unit(-d[0] * d[1], 1 - d[1] * d[1], -d[2] * d[1]);   // level wing-up: the world up, square to the nose
                double[] wv = cross(d, ul), up = new double[3];
                for (int q = 0; q < 3; q++) up[q] = ul[q] * Math.cos(bk) + wv[q] * Math.sin(bk);
                tab.add(new double[]{p[0], p[1], p[2], d[0], d[1], d[2], up[0], up[1], up[2], n});
                for (int q = 0; q < 3; q++) {
                    double acc = n * 9.8 * up[q] + th * d[q] - (q == 1 ? 9.8 : 0);
                    v[q] += acc * dt;
                    p[q] += (v[q] - (q == 2 ? V : 0)) * dt;
                }
            }
            out[j] = tab.toArray(new double[0][]);
        }
        return out;
    }

    /** Jet k at t: {x, y, z (group frame, m), nose, wing-up, pull g} - straight and level before the sim starts, then from JETS. */
    static double[] jet(int k, double t) {
        double t0 = PASS - .6;
        if (t <= t0) {
            double[] A = camPos(PASS), sl = JSLOT[k];
            return new double[]{A[0] + sl[0], A[1] + sl[1], A[2] + sl[2] + RIP * (t - PASS), 0, 0, 1, 0, 1, 0, 1};
        }
        double[][] tab = JETS[k];
        double x = Math.min(tab.length - 1.001, (t - t0) * SIM_HZ), f = x - Math.floor(x);
        double[] a = tab[(int) Math.floor(x)], b = tab[(int) Math.floor(x) + 1], o = new double[10];
        for (int q = 0; q < 10; q++) o[q] = a[q] + (b[q] - a[q]) * f;
        return o;
    }

    /** Where the camera wants to look {yaw, pitch, zoom} before the spring smooths it. */
    static double[] aimRaw(double t) {
        double[] C = camPos(t), B = bomb(1, t), near = {B[0] + 4, B[1] + 2.5, B[2] + 2};   // the first bomber
        double tp = t + .15;
        double[] j0 = jet(0, tp), j1 = jet(1, tp), mid = {30, 6, 260};
        double wr = .5 + .25 * Math.sin(Math.PI * seg(t, PASS - .2, PASS + 1.2));   // the pair, leaning on the rolling wingman (a beat ahead, so the spring's lag leaves them centred)
        double wS = .5 - .5 * Math.cos(Math.PI * seg(t, 1.2, 3.9)), wF = .85 * ease(seg(t, PASS + .05, PASS + .6)) - .2 * ease(seg(t, 5.8, 6.8));   // round onto the vics; then after the pair, easing back
        double[] a = new double[3];
        for (int j = 0; j < 3; j++) {
            double fm = j0[j] + (j1[j] - j0[j]) * wr, x = near[j] + (mid[j] - near[j]) * wS;
            a[j] = x + (fm - x) * wF;
        }
        double dx = a[0] - C[0], dy = a[1] - C[1], dz = a[2] - C[2];
        double punch = Math.exp(-sq((t - PASS - .15) / .35));   // the frame punches wide as they rip by
        double zoom = 1.12 - .17 * ease(seg(t, 1.2, 3.6)) - .2 * punch + .1 * ease(seg(t, 5, 7.1));
        double pitch = Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) + Math.toDegrees(Math.atan(16 / (F * zoom)));   // the subject a little low, under the title
        double cap = Math.toDegrees(Math.atan(46 / (F * zoom))) - 1.4 + 4 * (1 - ease(seg(t, 1.2, 3))) + 20 * ease(seg(t, PASS, PASS + .8));   // the cloud horizon stays in the band
        return new double[]{Math.toDegrees(Math.atan2(dx, dz)), Math.min(cap, pitch), zoom};
    }

    /** The raw aim through a critically damped spring (settles in ~0.3 s), tabled at 240 Hz. */
    private static double[][] cams() {
        int n = (int) Math.ceil(D * SIM_HZ) + 2;
        double w = 16, dt = 1 / SIM_HZ;
        double[][] tab = new double[n][];
        double[] x = aimRaw(0), v = new double[3];
        for (int i = 0; i < n; i++) {
            tab[i] = x.clone();
            double[] gl = aimRaw((i + 1) * dt);
            for (int j = 0; j < 3; j++) { v[j] += (w * w * (gl[j] - x[j]) - 2 * w * v[j]) * dt; x[j] += v[j] * dt; }
        }
        return tab;
    }

    /** {x, y, z, yaw deg, pitch deg, zoom}. */
    static double[] camAt(double t) {
        double u = Math.max(0, Math.min(CAMS.length - 1.001, t * SIM_HZ)), k = u - Math.floor(u);
        double[] A = CAMS[(int) Math.floor(u)], B = CAMS[(int) Math.floor(u) + 1], C = camPos(t);
        return new double[]{C[0], C[1], C[2], A[0] + (B[0] - A[0]) * k, A[1] + (B[1] - A[1]) * k, A[2] + (B[2] - A[2]) * k};
    }

    /* ---------------- helpers ---------------- */

    private static double sq(double v) { return v * v; }

    private static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    /** Far to near by depth (element 0); insertion sort, no comparator class on the render path. */
    private static void sortFar(List<double[]> items) {
        for (int i = 1; i < items.size(); i++) {
            double[] v = items.get(i);
            int j = i;
            while (j > 0 && items.get(j - 1)[0] < v[0]) { items.set(j, items.get(j - 1)); j--; }
            items.set(j, v);
        }
    }

    /* ---------------- the aircraft ---------------- */

    private static CutPart tube(double[][] st, int col, int cap0, int cap1, boolean mir, double bias, boolean half) { return new CutPart(st, null, col, cap0, cap1, mir, null, null, bias, half, 1); }

    private static CutPart flat(double[][] q, int col, boolean mir, int sub) { return new CutPart(null, q, col, -1, -1, mir, null, null, 0, false, sub); }

    /** Su-35: a nose, forward fuselage, flat centre body and stinger; canopy bubble; wide-set engines; LERX, wings, stabilators, fins, pods. */
    private static CutPart[] su35() {
        return new CutPart[]{
                tube(new double[][]{{11, .02, .02, .3}, {10.6, .3, .28, .3}, {10, .5, .47, .3}, {9, .68, .64, .32}, {8, .78, .74, .33}, {7, .86, .8, .35}, {6, .92, .86, .36}, {5, .98, .9, .37}, {4, 1.02, .9, .38}, {3, 1.05, .86, .4},
                        {1.5, 1.05, .78, .4}, {-2, .98, .62, .42}, {-6, .88, .56, .42}, {-9, .7, .5, .4}, {-10.2, .45, .4, .36}, {-11.2, .3, .28, .32}, {-11.9, .1, .1, .3}}, SU, -1, -1, false, 0, false),
                tube(new double[][]{{7, .05, .03, 1.08}, {6.3, .3, .26, 1.14}, {5.5, .42, .36, 1.18}, {4.5, .45, .38, 1.18}, {3.6, .38, .3, 1.14}, {2.9, .18, .1, 1.08}}, GLASS, -1, -1, false, -.2, true),
                tube(new double[][]{{3.8, .55, .6, -.36, 1.38}, {3, .62, .68, -.36, 1.38}, {0, .66, .7, -.32, 1.38}, {-5, .66, .68, -.26, 1.38}, {-8.5, .6, .6, -.22, 1.38}, {-9.8, .55, .55, -.2, 1.38}}, SU, SUD, -1, true, 0, false),
                tube(new double[][]{{-9.8, .55, .55, -.2, 1.38}, {-10.8, .5, .5, -.2, 1.38}}, SUD, -1, SUD, true, 0, false),
                flat(new double[][]{{8.2, .55, .3}, {2.8, 2.0, .05}, {1.4, 2.0, .05}, {2.6, .75, .3}}, SU, true, 1),
                flat(new double[][]{{2.8, 2.0, .02}, {-4.2, 7.3, -.12}, {-5.6, 7.65, -.12}, {-6.4, 2.0, .02}}, SU, true, 3),
                flat(new double[][]{{-7.4, 2.1, -.14}, {-10.1, 5.0, -.18}, {-11.1, 5.0, -.18}, {-10.8, 2.1, -.14}}, SU, true, 2),
                flat(new double[][]{{-5.2, 1.62, .34}, {-8.8, 1.72, 3.75}, {-9.9, 1.72, 3.75}, {-9.6, 1.62, .34}}, SU, true, 2),
                tube(new double[][]{{-3.6, .13, .13, -.12, 7.7}, {-4.2, .14, .14, -.12, 7.7}, {-6.4, .12, .12, -.12, 7.7}}, SUD, -1, -1, true, 0, false)};
    }

    /** Tu-22M3: radome, fuselage, stepped cockpit glazing, great intakes and ducts, nozzles, tail turret, glove, swept outer wings, tail. */
    private static CutPart[] tu22() {
        return new CutPart[]{
                tube(new double[][]{{21.4, .03, .03, .05}, {20.6, .45, .45, .05}, {19.2, .82, .84, .08}}, TUR, -1, -1, false, 0, false),
                tube(new double[][]{{19.2, .82, .84, .08}, {17.2, 1.12, 1.18, .12}, {15, 1.32, 1.42, .16}, {13, 1.44, 1.56, .2}, {10, 1.5, 1.64, .2}, {0, 1.5, 1.64, .2}, {-10, 1.46, 1.6, .22}, {-15, 1.3, 1.5, .3}, {-18, 1.0, 1.24, .45}, {-20.4, .58, .76, .58}}, TU, -1, -1, false, 0, false),
                tube(new double[][]{{16.2, .05, .03, 1.36}, {15.2, .7, .32, 1.46}, {14, .9, .44, 1.58}, {12.8, .88, .42, 1.66}, {11.8, .55, .22, 1.7}}, GLASS, -1, -1, false, -.3, true),
                tube(new double[][]{{9.6, .72, 1.18, -.12, 1.95}, {8, .84, 1.3, -.12, 1.95}, {-12, .84, 1.24, -.16, 1.95}, {-17, .8, 1.0, -.1, 1.95}, {-19.4, .74, .84, -.06, 1.95}}, TUB, TUD, -1, true, 0, false),
                tube(new double[][]{{-19.4, .72, .8, -.06, 1.95}, {-20.5, .68, .74, -.06, 1.95}}, TUD, -1, TUD, true, 0, false),
                tube(new double[][]{{-20.3, .44, .44, .58}, {-21.4, .34, .34, .58}, {-21.9, .08, .08, .58}}, TUD, -1, -1, false, 0, false),
                flat(new double[][]{{8.6, 2.6, .25}, {0, 7.6, .3}, {-6.6, 7.6, .3}, {-10.2, 2.6, .22}}, TU, true, 3),
                flat(new double[][]{{-.4, 7.5, .3}, {-9.2, 11.65, .1}, {-11.2, 11.65, .1}, {-6.3, 7.5, .3}}, TU, true, 3),
                flat(new double[][]{{-14.4, 1.25, .62}, {-19.2, 7.6, .62}, {-21, 7.6, .62}, {-20.6, 1.25, .62}}, TU, true, 2),
                flat(new double[][]{{-6, 0, 1.6}, {-12, 0, 4.8}, {-13, 0, 4.8}, {-13, 0, 1.6}}, TU, false, 2),
                flat(new double[][]{{-12.5, 0, 1.7}, {-17.6, 0, 10.4}, {-20.3, 0, 10.4}, {-20.9, 0, 1.6}}, TU, false, 3)};
    }
}
