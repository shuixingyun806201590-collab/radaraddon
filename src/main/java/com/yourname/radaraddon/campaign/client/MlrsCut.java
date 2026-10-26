package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Side-mission cut-in "支线任务 · 摧毁敌方火箭炮" (MLRS-1; user 10-26 "重做 有点蠢…没什么特写", "还不行 你反复迭代一会儿", then "可以了" on the
 * third version of the preview docs/ai/previews/campaign-contest-hud.html, drawMlrs), started by ContestHud.mlrs when the server opens
 * the Smerch-battery side mission. Three shots in the 390 x 92 band at dusk:
 * <ol>
 * <li>low in the grass, the near BM-30 side-on against the last red of the sunset, its pack at 50 degrees rippling twelve rounds top
 * row first, each kicking the picture and lighting the ground orange, the smoke rolling out of both ends of the tubes;</li>
 * <li>locked alongside one rocket as it climbs (the frame rolled 32 degrees), its flame tongue and smoke trail, the fields falling
 * away beneath, air streaking past;</li>
 * <li>our drone's white-hot thermal from high off: the battery in its own smoke, the reticle slewing across, amber brackets locking
 * on all three launchers (TGT 01-03, TARGETS MARKED).</li>
 * </ol>
 * The trucks and rockets are flat cel-shaded meshes (the strike cut's style: a tube is one hull per section pair, a highlight where the
 * light falls, a warm rim; depth-sorted). Top-level class; no lambdas on the render path.
 */
final class MlrsCut {
    static final double D = 6.6, Y = 56, BW = 390, BH = 92;
    static final double[] CUTS = {2.35, 4.05};   // when shot 2 and shot 3 begin (s)
    /** The battery: x, z (m), heading (rad, from +z toward +x), first round (s), interval (s). */
    static final double[][] LAUNCHERS = {{4, 24, .95, .55, .2}, {-15.5, 61.6, .93, 3.9, .16}, {-2.9, -17.7, .97, 4.15, .15}};
    static final int CHASE = 3;   // which of the near launcher's rounds the camera rides with in shot 2
    static final double[] LIGHT = unit(-.45, .3, .78);   // the afterglow, low in the west
    static final double[] THERM_LIGHT = {0, 1, 0};
    static final int GRN = 0, GRND = 1, TYRE = 2, HUB = 3, GLASS = 4, TUBE = 5, MOUTH = 6, RK = 7, RKD = 8, LAMP = 9;
    static final int[][] NIGHT = {{0x0C100A, 0x2C3424}, {0x080A07, 0x1C2218}, {0x050606, 0x141616}, {0x10140C, 0x2A3020}, {0x06080A, 0x1C2834},
            {0x0A0E08, 0x262E1E}, {0x020202, 0x040404}, {0x3A3C34, 0xA8A690}, {0x1A1C18, 0x4C4E44}, {0x2A2618, 0x6A6448}};
    static final int[][] THERM = {{0x6A6E6E, 0x8E9292}, {0x7A7E7E, 0x9EA2A2}, {0x8A8E8E, 0xA8ACAC}, {0x9A9E9E, 0xBABEBE}, {0x4A4E4E, 0x5A5E5E},
            {0x9A9E9E, 0xC8CCCC}, {0xE8ECEC, 0xFFFFFF}, {0xD8DCDC, 0xFFFFFF}, {0xB8BCBC, 0xE0E4E4}, {0xC8CCCC, 0xFFFFFF}};
    static final int RIM = 0xFFD0A0;
    static final double[][] RZ = {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}};   // a body of revolution along a, turned to lie along b (a wheel on its axle)
    static final double ELEV = Math.toRadians(50);   // the pack's elevation in the cut
    static final double[][] RP = {{Math.cos(ELEV), 0, -Math.sin(ELEV)}, {0, 1, 0}, {Math.sin(ELEV), 0, Math.cos(ELEV)}};
    static final double[] PIV = {-4.9, 0, 2.2};   // the pack's trunnions at the rear
    static final double[] ROWS = {.32, .74, 1.16}, COLS = {-.63, -.21, .21, .63};
    static final double PL = 7.8;   // the pack's length (m)
    static final int[][] ORDER = {{2, 0}, {2, 3}, {2, 1}, {2, 2}, {1, 0}, {1, 3}, {1, 1}, {1, 2}, {0, 0}, {0, 3}, {0, 1}, {0, 2}};   // top row first, outside in
    static final MlrsPart[] SMERCH = smerch(), ROCKET = rocketMesh();
    static final double F = ContestHud.ZONE_F;

    // the frame being drawn (render thread only)
    private static double[] cam;
    private static double pcx, pcy;

    private MlrsCut() {}

    /** Draws the cut at t s after it started; the band's bottom (0 when not showing). count launchers, limitSec the mission's clock. */
    static int draw(GuiGraphics g, Font font, double t, int w, float minPx, int count, int limitSec) {
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bh = BH, y = Y, mid = y + bh / 2, bw = BW;
        double open = ContestHud.outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        int shot = t < CUTS[0] ? 0 : t < CUTS[1] ? 1 : 2;
        boolean therm = shot == 2;
        float al = (float) ContestHud.flicker(t, D - .4, D);
        cam = camAt(t);
        pcx = cx;
        pcy = mid;
        double fz = cam[5];
        double amp = shot == 1 ? .5 : .08;   // the chase rattles; every round kicks the picture, the near launcher's hardest
        if (shot == 0) for (int k = 0; k < 12; k++) { double a = t - LAUNCHERS[0][3] - k * LAUNCHERS[0][4]; if (a > 0 && a < .4) amp += 2.2 * Math.exp(-a / .07); }
        for (double cu : CUTS) if (t > cu && t < cu + .18) amp += 1.6 * (1 - (t - cu) / .18);
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy); c.rotate(shot == 0 ? -3 : shot == 1 ? 32 : 0); c.translate(-cx, -mid);   // the chase leans with the climb
        double yw = Math.toRadians(cam[3]);
        double hz = pr(cam[0] + Math.sin(yw) * 30000, 0, cam[2] + Math.cos(yw) * 30000)[1];
        double fl0 = flash(0, t);
        if (!therm) {
            // night falling: a last red band low in the west, deep blue above
            c.fill(ContestHud.rect(cx - 300, hz - 3000, 600, 3000), 0x05080F, 1f);
            grad(c, cx - 300, hz - 200 * fz, 600, 200 * fz, new double[]{0, .6, .88, 1}, new int[]{0x05080F, 0x0E1426, 0x3A2234, 0xA8482A});
            for (int i = 0; i < 40; i++) {   // the first stars
                double[] q = pr(cam[0] + (ContestHud.fHash(i + 40) - .5) * 20000, 800 + 4000 * ContestHud.fHash(i + 50), cam[2] + 9000);
                if (q[2] > 0 && q[1] < hz - 30) c.fill(ThreatCanvas.circle(q[0], q[1], .5, .5), 0xC8D0E0, (float) (.5 * ContestHud.fHash(i + 60)));
            }
            double[] prevT = null, prevB = null;   // the far tree line in the west
            for (int x = -3000; x <= 3000; x += 40) {
                double[] qt = pr(x, 10 + 8 * ContestHud.fHash(x * .37 + 3) + 4 * Math.sin(x * .013), -500), qb = pr(x, 0, -500);
                if (qt[2] <= 1) { prevT = null; continue; }
                if (prevT != null) c.fill(new double[]{prevT[0], prevT[1], qt[0], qt[1], qb[0], qb[1] + 3, prevB[0], prevB[1] + 3}, 0x06080A, 1f);
                prevT = qt;
                prevB = qb;
            }
            grad(c, cx - 300, hz, 600, 120 * fz, new double[]{0, .4, 1}, new int[]{0x1A1418, 0x0C0C0C, 0x060606});
            c.fill(ContestHud.rect(cx - 300, hz + 120 * fz - .3, 600, 1200), 0x060606, 1f);
            if (shot == 1) for (int i = 0; i < 26; i++) field(c, i, 1400, 90, 200, 25, 40, 15, i % 3 == 0 ? 0x100F0E : i % 3 == 1 ? 0x141210 : 0x0A0A09);   // the fields far below
        } else {
            // our drone's thermal picture: cool dark ground, field patches and a track
            c.fill(ContestHud.rect(cx - 300, y - 200, 600, 600), 0x1E2121, 1f);
            for (int i = 0; i < 14; i++) field(c, i, 900, 80, 160, 20, 30, 10, i % 3 == 0 ? 0x232727 : i % 3 == 1 ? 0x282C2C : 0x1B1E1E);
            double[] tr = new double[122];
            int n = 0;
            for (int s = -600; s <= 600; s += 20) {
                double[] q = pr(s, 0, 26 - 70 + .15 * s + 30 * Math.sin(s * .01));
                if (q[2] > 1) { tr[n++] = q[0]; tr[n++] = q[1]; }
            }
            if (n >= 4) c.stroke(java.util.Arrays.copyOf(tr, n), false, fz, 0x323737, 1f);
        }
        for (int i = 0; i < 3; i++) {   // each round lights the ground round its launcher (white-hot scorch in the thermal)
            double[] L = LAUNCHERS[i], q = pr(L[0], 0, L[1]);
            if (q[2] < 2) continue;
            double fl = flash(i, t), r = Math.min(600, (therm ? 14 : 45) * F * fz / q[2]);
            if (therm) { if (t > L[3]) soft(c, q[0], q[1], r, 0x8A8E8E, .6); }
            else if (fl > .02) for (int k = 1; k <= 6; k++) disc(c, q[0], q[1], r * k / 6, 0xFFA046, (float) (.7 * fl / 6));
        }
        if (!therm) for (int i = 0; i < 260; i++) {   // grass tufts, lit by the flashes
            double gx = (ContestHud.fHash(i + 700) - .5) * 160, gz = -40 + 160 * ContestHud.fHash(i + 800);
            double[] q = pr(gx, 0, gz);
            if (q[2] < 1.5 || q[2] > 220) continue;
            double k = F * fz / q[2], hgt = (.3 + .45 * ContestHud.fHash(i + 900)) * k;
            if (hgt > 40) continue;
            int col = ContestHud.mix(0x0A0C08, 0xA0602C, fl0 * Math.max(0, 1 - Math.hypot(gx - 4, gz - 24) / 50));
            for (int b = -1; b <= 1; b++)
                c.line(q[0] + b * .25 * k, q[1], q[0] + b * .45 * k + .1 * k * Math.sin(t * 2 + i), q[1] - hgt * (1 - .2 * Math.abs(b)), Math.max(.3, .05 * k), col, .9f);
        }
        if (shot == 1) {   // thin haze round the rocket's path, streaking past (its speed over a frame or two)
            double[] R = round(0, CHASE, t), fr0 = frame(0);
            double tau = R[3], v = 30 + 220 * tau;
            for (int i = 0; i < 70; i++) {
                double along = 40 + 1400 * ContestHud.fHash(i + 1300), side = -15 + 70 * ContestHud.fHash(i + 1400), upo = (ContestHud.fHash(i + 1500) - .5) * 60;
                double px = R[4] + R[7] * along + fr0[6] * side, py = R[5] + R[8] * along + upo, pz = R[6] + R[9] * along + fr0[8] * side;
                double[] q = pr(px, py, pz), qb = pr(px - R[7] * v * .05, py - R[8] * v * .05, pz - R[9] * v * .05);
                if (q[2] < 2 || qb[2] < 2) continue;
                c.line(q[0], q[1], qb[0], qb[1], Math.min(6, Math.max(.4, 1.2 * F * fz / q[2])), 0x8A90A8, .22f);
            }
        }
        // the launchers, their smoke and their rockets in among them, far to near: {depth, kind 0 puff / 1 launcher / 2 rocket, ...}
        List<double[]> items = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            double[] L = LAUNCHERS[i], fr = frame(i), d = axis(i);
            double dep = pr(fr[0], fr[1], fr[2])[2];
            if (dep > 1) items.add(new double[]{dep, 1, i});   // a launcher behind the lens still has its smoke and rockets in front
            for (int k = 0; k < 12; k++) {
                double a = t - L[3] - k * L[4];
                if (a < 0) continue;
                for (int j = 0; j < 11; j++) {
                    double[] p = puff(i, k, j, a, d), q = pr(p[0], p[1], p[2]);
                    if (q[2] > 2) items.add(new double[]{q[2], 0, q[0], q[1], p[3] * F * fz / q[2], p[4], Math.exp(-a / 3.2) * (1 - Math.exp(-a * 30))});
                }
                double[] R = round(i, k, t);
                if (R != null) items.add(new double[]{Math.max(.7, pr(R[0], R[1], R[2])[2]), 2, i, k});
            }
        }
        sortFar(items);
        for (double[] it : items) {
            if (it[1] == 0) {   // a smoke puff, soft-edged: fire-lit at first, then grey (in the thermal, warm grey going cool)
                double rc = Math.min(120, it[4]), lit = it[5], a = it[6];
                if (therm) soft(c, it[2], it[3], rc, ContestHud.mix(0x4A4E4E, 0xE8ECEC, lit), .7 * a);
                else {
                    soft(c, it[2], it[3], rc, ContestHud.mix(ContestHud.mix(0x1C1A1A, 0x4A423A, Math.min(1, fl0 * 2)), 0xD86A30, lit), .6 * a);
                    if (lit > .4) soft(c, it[2], it[3], rc * .4, 0xFFD090, .5 * a * lit);
                }
            } else if (it[1] == 1) launcher(c, (int) it[2], t, therm, fz);
            else rocket(c, (int) it[2], (int) it[3], t, therm, fz);
        }
        c.pop();
        for (double cu : CUTS) if (t > cu && t < cu + .12) c.fill(ContestHud.rect(cx - bw / 2, top, bw, h), 0xFFF4E0, (float) (.8 * (1 - (t - cu) / .12)));   // the cut's flash
        if (shot == 0) c.fill(ContestHud.rect(cx - bw / 2, top, bw, h), 0xFFC890, (float) (.12 * fl0));   // each round lights the whole frame
        double u = t - CUTS[1];
        double[][] tgt = new double[3][];
        if (therm) {
            for (int i = 0; i < 3; i++) { double ly = y + ((t * 37 + i * 31) % bh); c.fill(ContestHud.rect(cx - bw / 2, ly, bw, 1), 0xFFFFFF, .05f); }
            // the drone's symbology: the crosshair slewing then holding on the battery; brackets lock on in turn
            double[] c0 = pr(4, 2, 26);
            double sl = ease(seg(u, 0, .7)), ax = cx + (c0[0] - cx) * sl + (1 - sl) * 60, ay = mid + (c0[1] - mid) * sl;
            c.line(ax - 30, ay, ax - 8, ay, .7, ContestHud.W, .9f);
            c.line(ax + 8, ay, ax + 30, ay, .7, ContestHud.W, .9f);
            c.line(ax, ay - 14, ax, ay - 6, .7, ContestHud.W, .9f);
            c.line(ax, ay + 6, ax, ay + 20, .7, ContestHud.W, .9f);
            for (int q = 0; q < 4; q++) {
                double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1, qx = cx + sx * (bw / 2 - 26), qy = y + (sy < 0 ? 6 : bh - 6);
                c.line(qx, qy, qx - sx * 10, qy, .6, ContestHud.W2, .7f);
                c.line(qx, qy, qx, qy - sy * 8, .6, ContestHud.W2, .7f);
            }
            for (int i = 0; i < 3; i++) {
                double[] q = pr(LAUNCHERS[i][0], 2.5, LAUNCHERS[i][1]);
                if (q[2] < 2) continue;
                double a = ease(seg(u, .8 + i * .3, 1.1 + i * .3)), r = 9 * (1.8 - .8 * a);
                boolean lock = u > 1.1 + i * .3;
                brackets(c, q[0], q[1], r, lock ? ContestHud.AMB : ContestHud.W, (float) (al * a));
                if (lock) tgt[i] = new double[]{q[0], q[1] - r - 3};
            }
        }
        c.end();
        for (int i = 0; i < 3; i++) if (tgt[i] != null) ContestHud.text(g, font, "TGT 0" + (i + 1), tgt[i][0], tgt[i][1], 5, ContestHud.AMB, al * (Math.floorMod((int) Math.floor(t * 6), 2) == 1 ? 1f : .6f), 1, 1.2);
        if (therm) {
            if (u > .1) ContestHud.text(g, font, ContestHud.decode("DRONE  WHT", u - .1, .3), cx - 188, y + 36, 5.5, ContestHud.W2, al, 0, 1.2);
            if (u > .2) ContestHud.text(g, font, ContestHud.decode("NFOV  x12", u - .2, .3), cx - 188, y + 44, 5.5, ContestHud.W2, al, 0, 1.2);
        }
        double rx = shx * .3, ry = shy * .3;
        if (t > .3) ContestHud.text(g, font, ContestHud.decode("SIDE MISSION", t - .3, .3), cx - 188 + rx, y + 12 + ry, 6, ContestHud.AMB, al, 0, 1.2);
        if (t > .5) ContestHud.text(g, font, ContestHud.decode("MLRS BATTERY", t - .5, .3), cx - 188 + rx, y + 20 + ry, 6, ContestHud.W2, al, 0, 1.2);
        if (t > .7) {   // the server's clock on it, as the air-defence zones cut shows its own
            int left = (int) Math.max(0, Math.floor(limitSec - (t - .7)));
            ContestHud.text(g, font, ContestHud.decode(String.format(Locale.ROOT, "TIME LIMIT %d:%02d", left / 60, left % 60), t - .7, .3), cx - 188 + rx, y + 28 + ry, 6, ContestHud.W2, al, 0, 1.2);
        }
        if (t > 1.0) ContestHud.text(g, font, ContestHud.decode("BM-30 SMERCH  ×" + count, t - 1.0, .3), cx + 104 + rx, y + 70 + ry, 6, ContestHud.W2, al, 0, 1.2);
        if (t > 2.4) ContestHud.text(g, font, ContestHud.decode("9M55K  300 MM ×12", t - 2.4, .3), cx + 104 + rx, y + 78 + ry, 6, ContestHud.W2, al, 0, 1.2);
        if (t > 4.6) ContestHud.text(g, font, ContestHud.decode(therm && u > 1.8 ? "TARGETS MARKED" : "DESTROY", t - 4.6, .3), cx + 104 + rx, y + 86 + ry, 6, ContestHud.AMB, al, 0, 1.2);
        ContestHud.cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION · DESTROY THE ENEMY MLRS", "支线任务 · 摧毁敌方火箭炮", ContestHud.AMB);
        return (int) Math.ceil(y + bh);
    }

    /* ---------------- the scene ---------------- */

    /** A launcher, lit by its own rounds; white-hot engine in the thermal; the muzzle and back flashes as each round goes. */
    private static void launcher(ThreatCanvas c, int i, double t, boolean therm, double fz) {
        double[] L = LAUNCHERS[i], fr = frame(i);
        double fl = flash(i, t);
        mesh(c, new double[]{fr[0], fr[1], fr[2]}, new double[]{fr[3], fr[4], fr[5]}, new double[]{0, 1, 0}, SMERCH, therm ? THERM_LIGHT : LIGHT, therm ? THERM : lit(NIGHT, fl));
        if (therm) {
            double[] e = local(i, 5.2, 0, 1.8), q = pr(e[0], e[1], e[2]);
            if (q[2] > 1) soft(c, q[0], q[1], 2.2 * F * fz / q[2], 0xFFFFFF, .8);   // the engine, white-hot
        }
        for (int k = 0; k < 12; k++) {
            double a = t - L[3] - k * L[4];
            if (a < 0 || a > .2) continue;
            int[] rc = ORDER[k];
            double e = 1 - a / .2;
            for (int end = 0; end < 2; end++) {   // out of the muzzle and out of the back of the tube
                double[] p = pack(i, end == 0 ? PL + .3 : -.5, COLS[rc[1]], ROWS[rc[0]]), q = pr(p[0], p[1], p[2]);
                if (q[2] <= 1) continue;
                double kz = F * fz / q[2];
                soft(c, q[0], q[1], Math.min(36, 1.5 * kz), therm ? 0xFFFFFF : 0xFF8A30, .9 * e);
                disc(c, q[0], q[1], Math.min(8, .45 * kz), 0xFFF6DC, (float) e);
            }
        }
    }

    /** One rocket in flight: its smoke trail, its flame, its body (whole when close enough to see), its white-hot throat. */
    private static void rocket(ThreatCanvas c, int i, int k, double t, boolean therm, double fz) {
        double[] R = round(i, k, t);
        if (R == null) return;
        double tau = R[3];
        double[] prev = null;
        for (int s = 0; s <= 18; s++) {
            double ts = tau * s / 18, age = tau - ts, ds = Math.max(0, fly(ts) - 8);
            double[] q = pr(R[4] + R[7] * ds + 2.2 * age, R[5] + R[8] * ds - 1.2 * ts * ts + .4 * age, R[6] + R[9] * ds + .8 * age);
            if (q[2] < 1.2) { prev = null; continue; }
            if (prev != null) c.line(prev[0], prev[1], q[0], q[1], Math.min(therm ? 5 : 12, Math.max(.5, (.5 + 1.2 * age) * F * fz / q[2])),
                    therm ? 0xC8CCCC : ContestHud.mix(0x4A4440, 0xFFB070, Math.exp(-age * 4)), (float) ((therm ? .45 : .35) * Math.exp(-age / 3) * Math.min(1, ds / 5)));
            prev = q;
        }
        double[] d = {R[7], R[8], R[9]}, nose = {R[0], R[1], R[2]};
        double[] tail = {nose[0] - d[0] * 7.6, nose[1] - d[1] * 7.6, nose[2] - d[2] * 7.6};
        double[] qt = pr(tail[0], tail[1], tail[2]), qf = pr(tail[0] - d[0] * 12, tail[1] - d[1] * 12, tail[2] - d[2] * 12), qn = pr(nose[0], nose[1], nose[2]);
        if (qt[2] < 1.2) return;
        double kz = F * fz / qt[2];
        soft(c, qt[0], qt[1], Math.min(16, Math.max(2, 1.6 * kz)), therm ? 0xFFFFFF : 0xFF9A40, .5);   // the motor's glow
        if (kz > 6) flame(c, tail, d, t, k, therm);
        else if (qf[2] > 1.2) {
            c.line(qt[0], qt[1], qf[0], qf[1], Math.min(16, Math.max(.8, .6 * kz)), therm ? 0xFFFFFF : 0xFF9A40, .55f);
            c.line(qt[0], qt[1], qt[0] + (qf[0] - qt[0]) * .6, qt[1] + (qf[1] - qt[1]) * .6, Math.min(8, Math.max(.5, .3 * kz)), 0xFFF6DC, 1f);
        }
        if (qn[2] > 1.2 && Math.hypot(qn[0] - qt[0], qn[1] - qt[1]) > 12) {   // close enough to see it whole, lit by its own flame
            double[] up0 = Math.abs(d[1]) < .9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0};
            double[] sv = unit(d[1] * up0[2] - d[2] * up0[1], d[2] * up0[0] - d[0] * up0[2], d[0] * up0[1] - d[1] * up0[0]);
            double[] uv = {sv[1] * d[2] - sv[2] * d[1], sv[2] * d[0] - sv[0] * d[2], sv[0] * d[1] - sv[1] * d[0]};
            double tx = cam[0] - nose[0], ty = cam[1] - nose[1], tz = cam[2] - nose[2], tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
            double[] lr = {-.5 * d[0] + .85 * tx / tl, -.5 * d[1] + .85 * ty / tl, -.5 * d[2] + .85 * tz / tl};
            mesh(c, nose, d, uv, ROCKET, therm ? THERM_LIGHT : lr, therm ? THERM : lit(NIGHT, .6));
        } else if (qn[2] > 1.2) c.line(qt[0], qt[1], qn[0], qn[1], Math.min(4, Math.max(.5, .3 * kz)), therm ? 0xFFFFFF : 0x3A3630, 1f);
        disc(c, qt[0], qt[1], Math.min(4, Math.max(.8, .25 * kz)), 0xFFFAF0, 1f);
    }

    /** The motor's flame: a tapered tongue out of the nozzle, flickering, white at the core. */
    private static void flame(ThreatCanvas c, double[] tail, double[] d, double t, int k, boolean therm) {
        double tx = cam[0] - tail[0], ty = cam[1] - tail[1], tz = cam[2] - tail[2];
        double[] sv = unit(d[1] * tz - d[2] * ty, d[2] * tx - d[0] * tz, d[0] * ty - d[1] * tx);
        double len0 = 13 + 2 * Math.sin(t * 37 + k);
        double[][] layers = {{len0, .75, therm ? 0xD8DCDC : 0xFF7A28, .55}, {len0 * .62, .42, therm ? 0xFFFFFF : 0xFFB050, .85}, {len0 * .3, .2, 0xFFF8E4, 1}};
        double[][] at = {{0, .5}, {.18, 1}, {.55, .6}, {1, 0}, {.55, -.6}, {.18, -1}, {0, -.5}};   // {along, across} as fractions of the layer's length and width
        for (double[] ly : layers) {
            double[] pts = new double[14];
            boolean ok = true;
            for (int m = 0; m < 7; m++) {
                double u = ly[0] * at[m][0], r = ly[1] * at[m][1];
                double[] q = pr(tail[0] - d[0] * u + sv[0] * r, tail[1] - d[1] * u + sv[1] * r, tail[2] - d[2] * u + sv[2] * r);
                if (q[2] <= 1) { ok = false; break; }
                pts[2 * m] = q[0];
                pts[2 * m + 1] = q[1];
            }
            if (ok) c.fill(pts, (int) ly[2], (float) ly[3]);
        }
    }

    /** A field patch on the ground (shot 2's fields far below, the thermal's patches). */
    private static void field(ThreatCanvas c, int i, double span, double w0, double wv, double dz, double back, double lead, int col) {
        double x0 = (ContestHud.fHash(i + 3) - .5) * span, z0 = (ContestHud.fHash(i + 9) - .5) * span + 26, w = w0 + wv * ContestHud.fHash(i + 11);
        double[] a = pr(x0, 0, z0), b = pr(x0 + w, 0, z0 + dz), e = pr(x0 + w - back, 0, z0 + w * .8), f = pr(x0 - lead, 0, z0 + w * .7);
        if (a[2] > 1 && b[2] > 1 && e[2] > 1 && f[2] > 1) c.fill(new double[]{a[0], a[1], b[0], b[1], e[0], e[1], f[0], f[1]}, col, 1f);
    }

    /* ---------------- the battery ---------------- */

    /** Launcher i: {ground x, y, z, nose x, y, z, across x, y, z} (up is +y). */
    static double[] frame(int i) {
        double[] L = LAUNCHERS[i];
        double fx = Math.sin(L[2]), fz = Math.cos(L[2]);
        return new double[]{L[0], 0, L[1], fx, 0, fz, -fz, 0, fx};
    }

    /** A point a forward, b across, c up of launcher i's ground position, in the world. */
    static double[] local(int i, double a, double b, double c) {
        double[] f = frame(i);
        return new double[]{f[0] + f[3] * a + f[6] * b, c, f[2] + f[5] * a + f[8] * b};
    }

    /** A point on launcher i's pack (its own frame: a along the tubes from the trunnions, b across, c up) in the world. */
    static double[] pack(int i, double a, double b, double c) {
        return local(i, PIV[0] + a * RP[0][0] + c * RP[0][2], b, PIV[2] + a * RP[2][0] + c * RP[2][2]);
    }

    /** Launcher i's tube axis in the world. */
    static double[] axis(int i) {
        double[] f = frame(i);
        double ce = Math.cos(ELEV), se = Math.sin(ELEV);
        return new double[]{f[3] * ce, se, f[5] * ce};
    }

    /** How far a round has gone along its axis tau s after it leaves (m). */
    static double fly(double tau) { return 30 * tau + 110 * tau * tau; }

    /** Launcher i's k-th rocket at t: null before it fires, else {nose x, y, z, flown s, muzzle x, y, z, axis x, y, z}. */
    static double[] round(int i, int k, double t) {
        double[] L = LAUNCHERS[i];
        double tau = t - L[3] - k * L[4];
        if (tau < 0) return null;
        double[] m = pack(i, PL, COLS[ORDER[k][1]], ROWS[ORDER[k][0]]), d = axis(i);
        double s = fly(tau);
        return new double[]{m[0] + d[0] * s, m[1] + d[1] * s - 1.2 * tau * tau, m[2] + d[2] * s, tau, m[0], m[1], m[2], d[0], d[1], d[2]};
    }

    /** How brightly launcher i's last round lights it (0..1). */
    static double flash(int i, double t) {
        double[] L = LAUNCHERS[i];
        double f = 0;
        for (int k = 0; k < 12; k++) { double a = t - L[3] - k * L[4]; if (a >= 0) f += Math.exp(-a / .07); }
        return Math.min(1, f);
    }

    /** One puff of a launch's smoke {x, y, z, radius m, fire-lit 0..1}: out of the muzzle (j < 3), out of the back (j < 7), along the ground. */
    static double[] puff(int i, int k, int j, double a, double[] d) {
        double h = ContestHud.fHash(i * 131 + k * 17 + j * 3), h2 = ContestHud.fHash(i * 71 + k * 29 + j * 7 + 5), g = 1 - Math.exp(-a * 1.6);
        int[] rc = ORDER[k];
        if (j < 3) {
            double[] m = pack(i, PL + .4 + (1 + 3 * h) * g, COLS[rc[1]] + (h2 - .5) * 2 * g, ROWS[rc[0]] + (h - .5) * 1.5 * g);
            double s = (2 + 5 * h) * g;
            return new double[]{m[0] + d[0] * s, m[1] + d[1] * s + .6 * a, m[2] + d[2] * s, .5 + 1.4 * g * (.6 + h), Math.exp(-a * 5)};
        }
        if (j < 7) {
            double[] m = pack(i, -1 - (2 + 4 * h) * g, COLS[rc[1]] + (h2 - .5) * 3 * g, ROWS[rc[0]]);
            return new double[]{m[0], Math.max(.6, m[1] - 1.5 * g) + .5 * a, m[2], .6 + 1.8 * g * (.6 + h), Math.exp(-a * 4)};
        }
        double[] f = frame(i), b = local(i, -5.5, 0, 0);
        double ang = (h - .5) * 2.4, dist = 4 + 10 * g * (.5 + h2);
        return new double[]{b[0] - f[3] * Math.cos(ang) * dist + f[6] * Math.sin(ang) * dist, .6 + 1.6 * g + .4 * a,
                b[2] - f[5] * Math.cos(ang) * dist + f[8] * Math.sin(ang) * dist, .7 + 1.6 * g * (.6 + h), Math.exp(-a * 3)};
    }

    /* ---------------- the camera ---------------- */

    /** The three shots: {x, y, z, yaw deg, pitch deg, zoom}. */
    static double[] camAt(double t) {
        double gb = Math.atan2(LIGHT[0], LIGHT[2]), gx = Math.sin(gb), gz = Math.cos(gb);
        if (t < CUTS[0]) {   // 1: low, the launcher side-on against the afterglow, sky above it for the rounds to streak up through, creeping in
            double e = ease(seg(t, 0, CUTS[0]));
            double[] p = local(0, 2.5, 0, 0);
            double dist = 36 - 6 * e;
            return look(p[0] - gx * dist, .5 + .2 * e, p[2] - gz * dist, p[0], 1.6, p[2], .78 + .12 * e, 26);
        }
        if (t < CUTS[1]) {   // 2: square to one rocket's path, level with it, toward the afterglow
            double[] R = round(0, CHASE, t), s = frame(0);
            double u = t - CUTS[0], off = 22 - 3 * u;
            double mx = R[0] - R[7] * 9, my = R[1] - R[8] * 9, mz = R[2] - R[9] * 9;
            return look(mx - s[6] * off - R[7] * 1.5 * u, my - 1, mz - s[8] * off - R[9] * 1.5 * u, mx, my, mz, 1.0, 14);
        }
        double u = seg(t, CUTS[1], D), ang = Math.atan2(-Math.sin(LAUNCHERS[0][2]), -Math.cos(LAUNCHERS[0][2])) + .15 - .12 * u;   // 3: our drone, high and far off, orbiting slowly, closing its lens
        return look(4 + Math.sin(ang) * 520, 300, 26 + Math.cos(ang) * 520, 4 + 20 * (1 - u), 0, 26, 3.3 + .8 * ease(u), 10);
    }

    /** A camera at (x, y, z) looking at (ax, ay, az), the subject dy px under the centre. */
    static double[] look(double x, double y, double z, double ax, double ay, double az, double zoom, double dy) {
        double dx = ax - x, dyy = ay - y, dz = az - z;
        return new double[]{x, y, z, Math.toDegrees(Math.atan2(dx, dz)), Math.toDegrees(Math.atan2(dyy, Math.hypot(dx, dz))) + Math.toDegrees(Math.atan(dy / (F * zoom))), zoom};
    }

    private static double[] pr(double x, double y, double z) { return ContestHud.frontProj(cam, pcx, pcy, x, y, z); }

    /* ---------------- the mesh painter ---------------- */

    /**
     * One body at P (nose f, up up) in the cut's flat style: each part's sections and tiles in one flat tone, a cel highlight where
     * the light falls and the lens sees it, depth-sorted; the silhouette nudged toward the light in a warm rim under it.
     */
    static void mesh(ThreatCanvas c, double[] P, double[] f, double[] up, MlrsPart[] parts, double[] light, int[][] pal) {
        double[] c0 = pr(P[0], P[1], P[2]);
        if (c0[2] < 2) return;
        double[] s = {f[1] * up[2] - f[2] * up[1], f[2] * up[0] - f[0] * up[2], f[0] * up[1] - f[1] * up[0]};
        double kz = F * cam[5] / c0[2];
        int nk = kz > 2.5 ? 16 : 10;
        List<double[]> polys = new ArrayList<>();
        List<double[]> keys = new ArrayList<>();   // {depth, colour}
        for (MlrsPart pt : parts) {
            int base = ContestHud.mix(pal[pt.col][0], pal[pt.col][1], .42), hi = pal[pt.col][1];
            for (int side = pt.mir ? -1 : 1; side <= 1; side += 2) {
                if (pt.tube != null) {
                    int ns = pt.tube.length;
                    double[][] wx = new double[ns][], nx = new double[ns][], sx = new double[ns][];   // per section: world points, normals, screen {x, y, depth}
                    for (int i = 0; i < ns; i++) {
                        double[] st = pt.tube[i];
                        double bb = st.length > 4 ? st[4] : 0;
                        wx[i] = new double[3 * nk];
                        nx[i] = new double[3 * nk];
                        sx[i] = new double[3 * nk];
                        for (int k = 0; k < nk; k++) {
                            double q = k * Math.PI * 2 / nk, cq = Math.cos(q), sq = Math.sin(q);
                            double[] w = world(P, f, s, up, xf(pt, side, st[0], bb + st[1] * cq, st[3] + st[2] * sq, true));
                            double[] n = dir(f, s, up, xf(pt, side, 0, cq / Math.max(.05, st[1]), sq / Math.max(.05, st[2]), false));
                            double[] p = pr(w[0], w[1], w[2]);
                            System.arraycopy(w, 0, wx[i], 3 * k, 3);
                            System.arraycopy(n, 0, nx[i], 3 * k, 3);
                            System.arraycopy(p, 0, sx[i], 3 * k, 3);
                        }
                    }
                    double ds = 0;
                    int dn = 0;
                    List<double[]> body = new ArrayList<>(), lit = new ArrayList<>();
                    for (int i = 0; i + 1 < ns; i++) {   // one hull per section pair; the whole body is one depth (no seams, nothing slips between)
                        boolean near = false;
                        for (int k = 0; k < nk && !near; k++) near = sx[i][3 * k + 2] < .8 || sx[i + 1][3 * k + 2] < .8;
                        if (near) continue;
                        double[] all = new double[4 * nk], hp = new double[4 * nk];
                        int nh = 0;
                        for (int r = 0; r < 2; r++) for (int k = 0; k < nk; k++) {
                            double[] S = sx[i + r], N = nx[i + r], Wp = wx[i + r];
                            all[2 * (r * nk + k)] = S[3 * k];
                            all[2 * (r * nk + k) + 1] = S[3 * k + 1];
                            ds += S[3 * k + 2];
                            dn++;
                            if (dot(N, 3 * k, light) > .2 && sees(N, 3 * k, Wp)) { hp[nh++] = S[3 * k]; hp[nh++] = S[3 * k + 1]; }
                        }
                        body.add(ContestHud.frontHull(all));
                        if (nh >= 6) lit.add(ContestHud.frontHull(java.util.Arrays.copyOf(hp, nh)));
                    }
                    if (dn > 0) {
                        double dep = ds / dn + pt.bias;
                        for (double[] p : body) { polys.add(p); keys.add(new double[]{dep, base}); }
                        for (double[] p : lit) { polys.add(p); keys.add(new double[]{dep - 1e-3, hi}); }
                    }
                    for (int end = 0; end < 2; end++) {   // an open tube mouth or a hub
                        int cap = end == 0 ? pt.cap0 : pt.cap1, ri = end == 0 ? 0 : ns - 1;
                        if (cap < 0) continue;
                        double[] cn = dir(f, s, up, xf(pt, side, end == 0 ? 1 : -1, 0, 0, false));
                        if (!sees(cn, 0, wx[ri])) continue;
                        double[] ring = new double[2 * nk];
                        double dep = 0;
                        boolean near = false;
                        for (int k = 0; k < nk; k++) { ring[2 * k] = sx[ri][3 * k]; ring[2 * k + 1] = sx[ri][3 * k + 1]; dep += sx[ri][3 * k + 2]; near |= sx[ri][3 * k + 2] < .8; }
                        if (near) continue;
                        polys.add(ring);
                        keys.add(new double[]{dep / nk + pt.bias - 2e-3, pal[cap][0]});
                    }
                } else {
                    double[][] gl = new double[4][], gw = new double[4][];
                    double[] q = new double[8];
                    double dep = 0;
                    boolean near = false;
                    for (int m = 0; m < 4; m++) {
                        gl[m] = xf(pt, side, pt.flat[m][0], pt.flat[m][1], pt.flat[m][2], true);
                        gw[m] = world(P, f, s, up, gl[m]);
                        double[] p = pr(gw[m][0], gw[m][1], gw[m][2]);
                        q[2 * m] = p[0];
                        q[2 * m + 1] = p[1];
                        dep += p[2];
                        near |= p[2] < .8;
                    }
                    if (near) continue;
                    double ax = gl[2][0] - gl[0][0], ay = gl[2][1] - gl[0][1], az = gl[2][2] - gl[0][2], bx = gl[3][0] - gl[1][0], by = gl[3][1] - gl[1][1], bz = gl[3][2] - gl[1][2];
                    double[] nw = dir(f, s, up, new double[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx});
                    double[] ctr = {(gw[0][0] + gw[1][0] + gw[2][0] + gw[3][0]) / 4, (gw[0][1] + gw[1][1] + gw[2][1] + gw[3][1]) / 4, (gw[0][2] + gw[1][2] + gw[2][2] + gw[3][2]) / 4};
                    if (!sees(nw, 0, ctr)) { nw[0] = -nw[0]; nw[1] = -nw[1]; nw[2] = -nw[2]; }   // a thin surface shows either face
                    polys.add(q);
                    keys.add(new double[]{dep / 4 + pt.bias, dot(nw, 0, light) > .2 ? hi : base});
                }
            }
        }
        int n = polys.size();
        int[] idx = new int[n];
        for (int i = 0; i < n; i++) {   // far to near (insertion sort: a few hundred tiles, no comparator class on the render path)
            int j = i;
            double di = keys.get(i)[0];
            while (j > 0 && keys.get(idx[j - 1])[0] < di) { idx[j] = idx[j - 1]; j--; }
            idx[j] = i;
        }
        double[] sp = pr(P[0] + light[0] * 4, P[1] + light[1] * 4, P[2] + light[2] * 4);
        if (sp[2] > .8) {   // the rim: the whole silhouette nudged toward the light in a warm tone, under the body
            double dx = sp[0] - c0[0], dy = sp[1] - c0[1], dl = Math.hypot(dx, dy), o = Math.min(1.6, Math.max(.4, .05 * kz));
            if (dl < 1e-9) dl = 1;
            c.push();
            c.translate(dx / dl * o, dy / dl * o);
            for (int i = 0; i < n; i++) c.fill(polys.get(idx[i]), RIM, .5f);
            c.pop();
        }
        for (int i = 0; i < n; i++) c.fill(polys.get(idx[i]), (int) keys.get(idx[i])[1], 1f);
    }

    /** A part's point (or direction) in the body frame: turned and moved, then mirrored across b = 0. */
    private static double[] xf(MlrsPart pt, int side, double a, double b, double cc, boolean point) {
        double x = a, y = b, z = cc;
        if (pt.r != null) {
            double[][] R = pt.r;
            x = R[0][0] * a + R[0][1] * b + R[0][2] * cc;
            y = R[1][0] * a + R[1][1] * b + R[1][2] * cc;
            z = R[2][0] * a + R[2][1] * b + R[2][2] * cc;
        }
        if (point) { x += pt.tr[0]; y += pt.tr[1]; z += pt.tr[2]; }
        return new double[]{x, side * y, z};
    }

    private static double[] world(double[] P, double[] f, double[] s, double[] up, double[] v) {
        return new double[]{P[0] + f[0] * v[0] + s[0] * v[1] + up[0] * v[2], P[1] + f[1] * v[0] + s[1] * v[1] + up[1] * v[2], P[2] + f[2] * v[0] + s[2] * v[1] + up[2] * v[2]};
    }

    private static double[] dir(double[] f, double[] s, double[] up, double[] v) {
        return unit(f[0] * v[0] + s[0] * v[1] + up[0] * v[2], f[1] * v[0] + s[1] * v[1] + up[1] * v[2], f[2] * v[0] + s[2] * v[1] + up[2] * v[2]);
    }

    private static double dot(double[] n, int o, double[] v) { return n[o] * v[0] + n[o + 1] * v[1] + n[o + 2] * v[2]; }

    /** The lens is on the side normal n (at n[o..]) faces, seen from the point w (at w[o..]). */
    private static boolean sees(double[] n, int o, double[] w) {
        return n[o] * (cam[0] - w[o]) + n[o + 1] * (cam[1] - w[o + 1]) + n[o + 2] * (cam[2] - w[o + 2]) > 0;
    }

    static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-12) l = 1;
        return new double[]{x / l, y / l, z / l};
    }

    /** A palette lit orange by a launch flash. */
    static int[][] lit(int[][] base, double fl) {
        if (fl < .02) return base;
        int[][] o = new int[base.length][];
        for (int k = 0; k < base.length; k++) o[k] = new int[]{ContestHud.mix(base[k][0], 0x7A3A1C, fl * .6), ContestHud.mix(base[k][1], 0xFFA860, fl * .8)};
        return o;
    }

    /* ---------------- drawing helpers ---------------- */

    /** A soft-edged blob: five stacked discs. */
    private static void soft(ThreatCanvas c, double x, double y, double r, int col, double a) {
        if (a < .01 || r < .2) return;
        for (int i = 0; i < 5; i++) disc(c, x, y, r * (1 - i * .17), col, (float) (a * .2));
    }

    /**
     * A filled disc with more corners as it grows (the big smoke and ground light would show a 16-gon), as a fan of convex quads
     * (centre and three rim points): ThreatCanvas splits those straight away, where a many-sided polygon goes through ear clipping -
     * a few thousand smoke discs a frame.
     */
    private static void disc(ThreatCanvas c, double x, double y, double r, int col, float al) {
        int n = r < 20 ? 16 : r < 80 ? 24 : 40;
        double step = Math.PI * 2 / n;
        for (int k = 0; k < n; k += 2) {
            double a0 = k * step, a1 = a0 + step, a2 = a1 + step;
            c.fill(new double[]{x, y, x + Math.cos(a0) * r, y + Math.sin(a0) * r, x + Math.cos(a1) * r, y + Math.sin(a1) * r, x + Math.cos(a2) * r, y + Math.sin(a2) * r}, col, al);
        }
    }

    /** A vertical gradient through colour stops at the given fractions. */
    private static void grad(ThreatCanvas c, double x, double y, double w, double h, double[] at, int[] cols) {
        int rows = 24;
        for (int r = 0; r < rows; r++) {
            double v = (r + .5) / rows;
            int k = 0;
            while (k < at.length - 2 && v > at[k + 1]) k++;
            c.fill(ContestHud.rect(x, y + h * r / rows, w, h / rows + .3), ContestHud.mix(cols[k], cols[k + 1], Math.max(0, Math.min(1, (v - at[k]) / (at[k + 1] - at[k])))), 1f);
        }
    }

    /** Four corner ticks round a point. */
    private static void brackets(ThreatCanvas c, double x, double y, double r, int col, float a) {
        double k = r * .5;
        for (int q = 0; q < 4; q++) {
            double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1;
            c.line(x + sx * r, y + sy * r, x + sx * (r - k), y + sy * r, .6, col, a);
            c.line(x + sx * r, y + sy * r, x + sx * r, y + sy * (r - k), .6, col, a);
        }
    }

    /** Far to near by depth (element 0); insertion sort, no comparator class on the render path. */
    private static void sortFar(List<double[]> items) {
        for (int i = 1; i < items.size(); i++) {
            double[] v = items.get(i);
            int j = i;
            while (j > 0 && items.get(j - 1)[0] < v[0]) { items.set(j, items.get(j - 1)); j--; }
            items.set(j, v);
        }
    }

    /* ---------------- the meshes ---------------- */

    private static void box(List<MlrsPart> l, double a0, double a1, double b0, double b1, double c0, double c1, int col, boolean mir, double[][] r, double[] tr) {
        double[][][] faces = {
                {{a0, b0, c1}, {a1, b0, c1}, {a1, b1, c1}, {a0, b1, c1}}, {{a0, b0, c0}, {a1, b0, c0}, {a1, b1, c0}, {a0, b1, c0}},
                {{a1, b0, c0}, {a1, b1, c0}, {a1, b1, c1}, {a1, b0, c1}}, {{a0, b0, c0}, {a0, b1, c0}, {a0, b1, c1}, {a0, b0, c1}},
                {{a0, b0, c0}, {a1, b0, c0}, {a1, b0, c1}, {a0, b0, c1}}, {{a0, b1, c0}, {a1, b1, c0}, {a1, b1, c1}, {a0, b1, c1}}};
        for (double[][] fc : faces) l.add(new MlrsPart(null, fc, col, -1, -1, mir, r, tr, 0));
    }

    private static void flat(List<MlrsPart> l, double[][] pts, int col, boolean mir, double bias) { l.add(new MlrsPart(null, pts, col, -1, -1, mir, null, null, bias)); }

    /** The BM-30 on its MAZ-543M: a forward, b across, c up (m), the ground at c = 0. */
    private static MlrsPart[] smerch() {
        List<MlrsPart> l = new ArrayList<>();
        for (double ax : new double[]{4.0, 2.3, -1.5, -3.2})   // eight big wheels
            l.add(new MlrsPart(new double[][]{{.29, .3, .3, 0}, {.25, .74, .74, 0}, {.12, .79, .79, 0}, {-.12, .79, .79, 0}, {-.25, .74, .74, 0}, {-.29, .3, .3, 0}}, null, TYRE, HUB, -1, true, RZ, new double[]{ax, 1.3, .79}, 0));
        box(l, -5.7, 4.7, -1.15, 1.15, 1.0, 1.45, GRND, false, null, null);   // the frame
        box(l, -4.2, -.6, 1.15, 1.62, 1.45, 1.58, GRN, true, null, null);   // the fenders
        box(l, 1.4, 4.8, 1.15, 1.62, 1.45, 1.58, GRN, true, null, null);
        box(l, 4.3, 5.6, .55, 1.55, 1.2, 2.95, GRN, true, null, null);   // the two cabs either side of the engine, their sloped noses and windscreens
        flat(l, new double[][]{{5.6, .55, 2.95}, {5.6, 1.55, 2.95}, {6.15, 1.55, 2.2}, {6.15, .55, 2.2}}, GLASS, true, 0);
        flat(l, new double[][]{{5.6, .55, 1.2}, {5.6, 1.55, 1.2}, {6.15, 1.55, 1.2}, {6.15, .55, 1.2}}, GRN, true, 0);
        flat(l, new double[][]{{6.15, .55, 1.2}, {6.15, 1.55, 1.2}, {6.15, 1.55, 2.2}, {6.15, .55, 2.2}}, GRN, true, 0);
        flat(l, new double[][]{{5.6, 1.55, 1.2}, {6.15, 1.55, 1.2}, {6.15, 1.55, 2.2}, {5.6, 1.55, 2.95}}, GRN, true, 0);
        flat(l, new double[][]{{4.55, 1.56, 2.2}, {5.45, 1.56, 2.2}, {5.45, 1.56, 2.8}, {4.55, 1.56, 2.8}}, GLASS, true, -.05);   // the side windows
        box(l, 4.3, 6.2, -.55, .55, 1.2, 2.3, GRN, false, null, null);   // the engine between them, its grille
        flat(l, new double[][]{{6.21, -.45, 1.35}, {6.21, .45, 1.35}, {6.21, .45, 2.1}, {6.21, -.45, 2.1}}, GRND, false, -.05);
        l.add(new MlrsPart(new double[][]{{6.17, .14, .14, 1.45, 1.05}, {6.05, .14, .14, 1.45, 1.05}}, null, LAMP, -1, -1, true, null, null, 0));   // the headlamps
        box(l, 6.15, 6.4, -1.5, 1.5, .85, 1.15, GRND, false, null, null);   // the bumper
        box(l, 2.6, 4.2, -1.15, 1.15, 1.45, 2.6, GRN, false, null, null);   // the crew box
        box(l, .2, 2.4, 1.15, 1.55, 1.45, 2.1, GRN, true, null, null);   // the side lockers
        box(l, -5.6, -2.0, -1.1, 1.1, 1.45, 2.0, GRND, false, null, null);   // the launcher's turntable
        box(l, -5.4, -4.4, .8, 1.05, 1.9, 2.6, GRND, true, null, null);   // the trunnion posts
        box(l, -5.85, -5.5, 1.0, 1.3, .05, 1.3, GRND, true, null, null);   // the stabiliser jacks, down
        box(l, -6.0, -5.35, .9, 1.45, 0, .08, GRND, true, null, null);
        box(l, 0, 7.7, .86, .93, .1, 1.45, GRND, true, RP, PIV);   // the pack's side plates
        for (double r : ROWS) for (double cc : COLS)   // the twelve tubes, open both ends
            l.add(new MlrsPart(new double[][]{{PL, .2, .2, r, cc}, {0, .2, .2, r, cc}}, null, TUBE, MOUTH, MOUTH, false, RP, PIV, 0));
        for (double x : new double[]{1.4, 4.0, 6.6}) box(l, x, x + .28, -.95, .95, .05, 1.48, GRN, false, RP, PIV);   // the bands round them
        return l.toArray(new MlrsPart[0]);
    }

    /** A 9M55 in flight: 7.6 m, 300 mm, ogive nose, the four fins sprung out at the tail. */
    private static MlrsPart[] rocketMesh() {
        List<MlrsPart> l = new ArrayList<>();
        l.add(new MlrsPart(new double[][]{{0, .02, .02, 0}, {-.35, .1, .1, 0}, {-.9, .15, .15, 0}, {-7.3, .15, .15, 0}, {-7.6, .13, .13, 0}}, null, RK, -1, MOUTH, false, null, null, 0));
        l.add(new MlrsPart(new double[][]{{-.9, .155, .155, 0}, {-1.05, .155, .155, 0}}, null, RKD, -1, -1, false, null, null, 0));
        l.add(new MlrsPart(new double[][]{{-6.6, .155, .155, 0}, {-6.75, .155, .155, 0}}, null, RKD, -1, -1, false, null, null, 0));
        flat(l, new double[][]{{-6.9, .15, 0}, {-7.55, .15, 0}, {-7.6, .52, 0}, {-7.15, .52, 0}}, RKD, true, 0);
        flat(l, new double[][]{{-6.9, 0, .15}, {-7.55, 0, .15}, {-7.6, 0, .52}, {-7.15, 0, .52}}, RKD, false, 0);
        flat(l, new double[][]{{-6.9, 0, -.15}, {-7.55, 0, -.15}, {-7.6, 0, -.52}, {-7.15, 0, -.52}}, RKD, false, 0);
        return l.toArray(new MlrsPart[0]);
    }
}
