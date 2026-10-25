package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * The nuke-intercept side mission's three cut-ins (CZ-1; user 10-25 "动画还不够", then "镜头太多 特写太少 质量不如我们之前的动画": the
 * house style of the contest cut-ins - a 390 x 92 band, at most one hard cut, the camera tight on one detail and moving, one rim light,
 * shake kicks on each event, readouts riding the shake, the title inside the band), as in the approved preview
 * (docs/ai/previews/campaign-nuke-intercept.html):
 * <ul>
 * <li>opening "敌方核弹机来袭" (OPEN_D): under the JH-17's belly on the flight line, the safety pin's streamer yanked off, the fuze going
 * red (ARMED); a crewman crossing the lens wipes to a dusk chase on the jet skimming the sea, pulling back from the store to the whole
 * aircraft until our radar locks it; the mission line under the band;</li>
 * <li>win "核弹机已击落" (WIN_D): one shot - a missile closing from behind through the flares, the hit, the airframe breaking in two, the
 * store ripped off and followed down into the sea, WEAPON SAFE; the title held until the hit;</li>
 * <li>failure "据点 #n 遭核打击" (FAIL_D): the falling store close up with IMPACT T-3..T-1, the detonation over the stronghold's skyline
 * (the tactical-weapons cut-in's art, the full band wide) with the white-out spilling over the whole screen, then the strike banner
 * with the rebuild countdown.</li>
 * </ul>
 * Started by NukeIntercept (openAt / winAt / failAt, ContestHud.now seconds); drawn by NukeInterceptHud. Top-level class.
 */
final class NukeInterceptCut {
    static final double OPEN_D = 6.8, WIN_D = 5.8, FAIL_D = 13;
    static final double CB_Y = 56, CB_W = 390, CB_H = 92;
    static final double OPEN_CUT = 2.9, PIN_PULL = .95, ARM_AT = 1.65, LOCK_AT = 2.25;
    static final double HIT = 1.5, RIP = 1.9, SPLASH = 4.1;
    static final double FALL_CUT = 1.8, DET_D = 7.4, BANNER_W = 440;
    static final int W = ContestHud.W, W2 = ContestHud.W2, AMB = ContestHud.AMB, HOS = ContestHud.HOS, SUB = NukeInterceptHud.SUB, GOLD = 0xF2C94C;
    static final String NUKE_STORE = "M-9 -2 C-4 -2.8 4 -2.8 8 -2 C10 -1.4 10.6 -.6 10.6 -.2 C10.6 .2 10 1 8 1.6 C4 2.4 -4 2.4 -9 1.6 Z";
    static final String STORE_FINS = "M-9 -2 L-12.4 -3.2 L-12.4 2.8 L-9 1.6 Z";
    /** The store's axis under the side-view jet (ContestHud.SIDE_JET units). */
    static final double STORE_Y = 5.4;
    /** The rebuild countdown's length when the banner first showed it, keyed by the failure it belongs to (the progress bar). */
    private static double rebuildFrom = -1, rebuildFor = -99;

    private NukeInterceptCut() {}

    /** Whichever cut-in is running; returns the lowest y it drew, or 0. */
    static int render(GuiGraphics g, Font font, double now, int w, float minPx) {
        int bottom = 0;
        double to = now - NukeIntercept.openAt, tw = now - NukeIntercept.winAt, tf = now - NukeIntercept.failAt;
        if (tf >= 0 && tf <= FAIL_D) bottom = Math.max(bottom, fail(g, font, tf, w, minPx));
        else if (tw >= 0 && tw <= WIN_D) bottom = Math.max(bottom, win(g, font, tw, w, minPx));
        else if (to >= 0 && to <= OPEN_D) bottom = Math.max(bottom, open(g, font, to, w, minPx));
        return bottom;
    }

    /* =====================================================================================
       OPENING "敌方核弹机来袭"
       ===================================================================================== */
    private static int open(GuiGraphics g, Font font, double t, int w, float minPx) {
        double D = OPEN_D, cx = w / 2.0, bw = CB_W, bh = CB_H, y = CB_Y, mid = y + bh / 2;
        double open = ContestHud.outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) ContestHud.flicker(t, D - .4, D);
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        double shx, shy;
        String[] r1, r2;
        double[] t1, t2;
        int[] c1, c2;
        double l1x = cx + 114, l1y = y + 40, l2x = cx - 186, l2y = y + 40;
        if (t < OPEN_CUT) {
            // ---- beat 1: under the belly, the store filling the frame ----
            double amp = .15 + .9 * Math.exp(-Math.pow((t - PIN_PULL) / .06, 2)) + 1.2 * Math.exp(-Math.pow((t - ARM_AT) / .08, 2));
            shx = shakeX(t, amp); shy = shakeY(t, amp);
            fadeFill(c, cx, y, bw, bh, new double[]{0, .55, .85, 1}, new int[]{0x07080B, 0x14151A, 0x2A2419, 0x4A3A24});
            double beacon = .5 + .5 * Math.cos(t * 5.5);
            c.fill(ContestHud.rect(cx - bw / 2, y, bw, bh), HOS, (float) (.07 * beacon));   // the red beacon sweeping the flight line
            double s5 = 5.4, zoom = 1.1 - .08 * ease(seg(t, 0, OPEN_CUT));
            double sx0 = cx + 26 - 46 * ease(seg(t, 0, OPEN_CUT)), sy0 = y + 61;   // the camera tracks along the store, nose to fins
            c.push();
            c.translate(cx + shx, mid + shy); c.scale(zoom); c.translate(-cx, -mid);
            // the apron far below: sodium pools on wet concrete, the store's warm reflection in them
            c.fill(ContestHud.rect(cx - 260, y + 82, 520, 30), 0x120F0C, 1f);
            for (int k = 0; k < 5; k++) c.fill(ThreatCanvas.circle(cx - 200 + k * 100 + 14 * Math.sin(k * 2.3), y + 88, 34, 3.2), 0xD98A4A, .16f);
            c.fill(ThreatCanvas.circle(sx0 + 5, y + 86, 46, 1.6), 0xFFB070, .12f);
            // the belly runs out of the top of frame, sodium light catching its lower edge
            c.fill(new double[]{cx - 260, y - 20, cx + 260, y - 20, cx + 260, y + 18, cx + 80, y + 24, cx - 120, y + 26, cx - 260, y + 22}, 0x0B0C10, 1f);
            c.fill(new double[]{cx - 260, y + 22, cx - 120, y + 26, cx + 80, y + 24, cx + 260, y + 18, cx + 260, y + 19.2, cx + 80, y + 25.2, cx - 120, y + 27.2, cx - 260, y + 23.2}, 0xD98A4A, .55f);
            for (int k = 0; k < 7; k++) c.line(cx - 220 + k * 70, y + 23 - k * .6, cx - 220 + k * 70, y + 10, .4, 0x3A3530, .25f);   // panel lines
            c.push();
            c.translate(sx0, sy0); c.scale(s5);
            c.fill(new double[]{-4, -5.9, 4, -5.9, 3, -2.6, -3, -2.6}, 0x101114, 1f);   // the pylon
            for (int lit = 0; lit < 2; lit++) {   // sodium rim, then the casing
                c.push(); c.translate(0, lit == 0 ? -.22 : 0);
                path(c, NUKE_STORE, lit == 0 ? 0xFFB070 : 0x191D24, lit == 0 ? .55f : 1f);
                path(c, STORE_FINS, lit == 0 ? 0xFFB070 : 0x191D24, lit == 0 ? .55f : 1f);
                c.pop();
            }
            c.line(-2, -2.6, -2, 2.2, .3, GOLD, .8f);
            c.line(-.6, -2.6, -.6, 2.2, .3, GOLD, .8f);
            boolean armed = t > ARM_AT;
            double flash = armed ? Math.max(0, 1 - (t - ARM_AT) / .2) : 0;
            NukeInterceptHud.trefoil(c, 3.2, -.2, 1.25, armed ? ContestHud.mix(GOLD, HOS, .6) : 0xC9A63A, armed ? (float) (.75 + .25 * Math.sin(t * 9)) : .7f, 0);   // the stencil, glowing once armed
            int fuze = armed ? HOS : AMB;
            float fz = armed ? (float) (.7 + .3 * Math.sin(t * 14)) : .8f;
            c.fill(ThreatCanvas.circle(10.1, -.2, .45, .45), fuze, fz);
            c.fill(ThreatCanvas.circle(10.1, -.2, 1.1, 1.1), fuze, .18f * fz);
            if (flash > 0) path(c, NUKE_STORE, 0xFFFFFF, (float) (.4 * flash));
            // the safety pin's streamer: fluttering, then yanked away down and back by its lanyard (the crewman off frame, lower left)
            double pull = seg(t, PIN_PULL, PIN_PULL + .35);
            if (pull < 1) {
                double ex = 5.2 - 18 * pull * pull, ey = 1.6 + 22 * pull * pull, sag = 3 * (1 - seg(t, PIN_PULL - .25, PIN_PULL)) + .4 * Math.sin(t * 9);
                double lx = ex, ly = ey;
                for (int k = 1; k <= 8; k++) {
                    double u = k / 8.0, nx = ex + (-16 - ex) * u, ny = ey + (20 - ey) * u + sag * Math.sin(Math.PI * u);
                    c.line(lx, ly, nx, ny, .18, 0x8A8F96, .8f);
                    lx = nx; ly = ny;
                }
                c.push(); c.translate(ex, ey); c.rotate(Math.toDegrees(.25 * Math.sin(t * 11) + 1.4 * pull));
                double fl = Math.sin(t * 17) * .6;
                c.fill(new double[]{0, 0, .9, 0, .9 + fl * .3, 6.5, fl * .3, 6.5}, 0xC4231A, 1f);
                c.fill(new double[]{-.12, 0, 0, 0, fl * .3, 6.5, fl * .3 - .12, 6.5}, 0xFF7A5A, .7f);
                for (int k = 1; k < 3; k++) c.line(fl * .1 * k, k * 2.2, .9 + fl * .1 * k, k * 2.2, .2, 0xE9E4DC, .9f);
                c.pop();
            }
            c.pop();
            // a crewman crossing close to the lens, out of focus: the wipe into the cut
            double wp = seg(t, OPEN_CUT - .6, OPEN_CUT + .05);
            if (wp > 0) {
                double wx = ContestHud.lerp(cx + bw / 2 + 70, cx - 40, wp * wp * (3 - 2 * wp));
                for (int k = 0; k < 3; k++) {
                    double ox = k == 0 ? -3 : k == 1 ? 3 : 0;
                    float a2 = k < 2 ? .35f : .95f;
                    c.fill(ThreatCanvas.circle(wx + ox, y + 30, 20, 20), 0x050506, a2);
                    c.fill(new double[]{wx + ox - 46, y + bh + 20, wx + ox - 34, y + 50, wx + ox + 34, y + 50, wx + ox + 46, y + bh + 20}, 0x050506, a2);
                }
                c.fill(ContestHud.rect(wx - 30, y + 64, 60, 3), 0xC9B24A, .35f);   // the reflective band on his vest
            }
            c.pop();
            // screen positions of the pin and the fuze (the zoom and shake applied)
            double px = cx + (sx0 + s5 * 5.8 - cx) * zoom + shx, py = mid + (sy0 + s5 * 4 - mid) * zoom + shy;
            double fx = cx + (sx0 + s5 * 10.1 - cx) * zoom + shx, fy = mid + (sy0 + s5 * -.2 - mid) * zoom + shy;
            if (t > .3 && t < PIN_PULL + .1) bracketsAt(c, px, py, 9 + 6 * (1 - ContestHud.outCubic(seg(t, .3, .5))), 14, W, .8f);
            if (t > ARM_AT) {
                double a = t - ARM_AT, r = 4 + 8 * (1 - ContestHud.outCubic(Math.min(1, a / .2)));
                bracketsAt(c, fx, fy, r, r, a < .2 ? W : HOS, .9f);
                c.line(fx + 6, fy - 2, cx + 112 + shx, y + 47 + shy, .5, W2, .6f);
            }
            r1 = new String[]{"TAC-NUC ×1", t < PIN_PULL ? "SAFETY PIN IN" : t < ARM_AT ? "PIN PULLED" : "ARMED"};
            t1 = new double[]{t - .15, t < PIN_PULL ? t - .3 : t < ARM_AT ? t - PIN_PULL : t - ARM_AT};
            c1 = new int[]{W, t < PIN_PULL ? W2 : t < ARM_AT ? AMB : HOS};
            r2 = new String[]{"FLIGHT LINE", "JH-17 #0471"};
            t2 = new double[]{t - .2, t - .4};
            c2 = new int[]{W2, W};
        } else {
            // ---- beat 2: dusk, a tight chase on the JH-17 skimming the sea ----
            double st = t - OPEN_CUT;
            boolean lock = st > LOCK_AT;
            double amp = .35 + (lock ? .5 * Math.exp(-(st - LOCK_AT) / .12) : 0);
            shx = shakeX(t, amp); shy = shakeY(t, amp);
            double hz = y + 50;
            fadeFill(c, cx, y, bw, bh, new double[]{0, .45, .56, .57, 1}, new int[]{0x120E1A, 0x3E1E26, 0xB0582E, 0x1A1416, 0x07090C});
            for (int i = 0; i < 70; i++) {   // the sea streaming past, faster nearer the lens
                double dep = (i % 9 + 1) / 9.0, wy = hz + 2 + dep * dep * (bh - 50 + 6), v = 120 + 900 * dep * dep, ln = 3 + 30 * dep;
                double wx = cx + bw / 2 + 40 - ((i * 83.7 + st * v) % (bw + 120));
                c.line(wx, wy, wx + ln, wy, .3 + .5 * dep, 0xC9805A, (float) (.12 + .3 * dep));
            }
            double js = ContestHud.lerp(4.4, 2.3, ease(seg(st, .1, 3.0))), roll = 1.5 * Math.sin(st * 1.1);
            double focus = ease(seg(st, .1, 3.0));   // from the store to the whole aircraft
            double ax = cx - 20 + shx, ay = y + 44 + 1.4 * Math.sin(st * 2.3) + shy;   // where the focus point sits on screen
            double fpx = ContestHud.lerp(0, 4, focus), fpy = ContestHud.lerp(STORE_Y, 0, focus);   // the focus point in jet units
            c.push();
            c.translate(ax, ay); c.rotate(roll); c.scale(js); c.translate(-fpx, -fpy);
            for (int k = 0; k < 8; k++) c.line(-31 - k * 3, -.2 + .25 * Math.sin(st * 30 + k), -33 - k * 3, -.2 + .25 * Math.sin(st * 30 + k + 1), .4, 0xFFD2A0, (float) (.3 * (1 - k / 8.0)));   // heat haze
            double fl = 6 + 3 * Math.abs(Math.sin(t * 41));
            c.fill(new double[]{-31, -1, -31 - fl, -.1, -31, 1}, 0xFFB15C, .85f);
            c.fill(new double[]{-31, -.5, -31 - fl * .5, -.1, -31, .5}, 0xFFF1C4, .9f);
            jet(c, 0xFF8A4A, .6f, .3);   // the low sun's rim from below, then the airframe
            path(c, ContestHud.SIDE_CANOPY, 0x2A2030, 1f);
            c.line(0, 2.4, 0, STORE_Y - 2.2, .5, 0x3A3D44, 1f);
            for (int lit = 0; lit < 2; lit++) {
                c.push(); c.translate(0, STORE_Y + (lit == 0 ? .25 : 0));
                path(c, NUKE_STORE, lit == 0 ? 0xFF8A4A : 0x1A1F26, lit == 0 ? .5f : 1f);
                path(c, STORE_FINS, lit == 0 ? 0xFF8A4A : 0x1A1F26, lit == 0 ? .5f : 1f);
                c.pop();
            }
            NukeInterceptHud.trefoil(c, 3.2, STORE_Y - .2, 1.25, HOS, (float) (.7 + .3 * Math.sin(t * 6)), 0);
            c.pop();
            for (int i = 0; i < 18; i++) {   // the rooster tail of spray thrown up behind it
                double k = (st * 2.2 + i / 18.0) % 1, px = ax - 20 - k * 150, py = hz + 3 - 14 * Math.sin(k * Math.PI) * (1 - focus * .5);
                c.fill(ThreatCanvas.circle(px, py, 1 + 4 * k, 1 + 4 * k), 0xE8D6C8, (float) (.28 * (1 - k)));
            }
            double kx = ax + (3 - fpx) * js, ky = ay + (-1 - fpy) * js, nx = ax + (0 - fpx) * js, ny = ay + (STORE_Y - fpy) * js;   // the canopy and the store on screen (the 1.5-degree roll left out)
            if (st < LOCK_AT) {
                bracketsAt(c, nx, ny, 12 * js / 4, 4 * js / 4, W, .7f);
                c.line(nx + 14 * js / 4, ny, cx + 110 + shx, y + 44 + shy, .5, W2, .55f);
            } else {
                double a = st - LOCK_AT, r = 46 + 60 * (1 - ContestHud.outCubic(Math.min(1, a / .25)));
                bracketsAt(c, kx, ky, r, r * .32, a < .2 ? W : HOS, .95f);
                if (a < .25) c.fill(ContestHud.rect(cx - bw / 2, y, bw, bh), HOS, (float) (.25 * (1 - a / .25)));
            }
            l1x = cx + 112;
            if (lock) {
                r1 = new String[]{"TRK 0471", "IFF HOSTILE", "NUC ×1 · ALT " + Math.round(Math.max(0, NukeIntercept.agl)) + " M"};
                t1 = new double[]{st - LOCK_AT, st - LOCK_AT - .15, st - LOCK_AT - .3};
                c1 = new int[]{HOS, HOS, AMB};
            } else {
                r1 = new String[]{"LOW LEVEL", "STORE  TAC-NUC"};
                t1 = new double[]{st - .3, st - .5};
                c1 = new int[]{W, W2};
            }
            r2 = new String[]{"TARGET", "据点 #" + NukeIntercept.site};
            t2 = new double[]{st - .8, st - 1};
            c2 = new int[]{W2, AMB};
        }
        c.end();
        rows(g, font, l1x + shx, l1y + shy, r1, t1, c1, al);
        rows(g, font, l2x + shx, l2y + shy, r2, t2, c2, al);
        ContestHud.cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "NUCLEAR STRIKE AIRCRAFT INBOUND", "敌方核弹机来袭", HOS);
        // the mission line under the band
        double tt = t - OPEN_CUT - 1.2, ty = y + bh + 8;
        if (tt <= 0) return (int) Math.ceil(y + bh);
        String chip = "支线任务", msg = "在 JH-17 抛投前将其击落";
        double cw = ContestHud.width(font, chip, 6.5, 0) + 8, mw = ContestHud.width(font, msg, 8, 0), x0 = cx - (cw + 6 + mw) / 2;
        c.begin();
        c.alpha = al;
        c.fill(ContestHud.rect(x0, ty + 1, cw * ContestHud.outCubic(seg(tt, 0, .2)), 11), AMB, .9f);
        c.end();
        ContestHud.text(g, font, chip, x0 + 4, ty + 2.5, 6.5, 0x1A1206, (float) (al * seg(tt, .15, .25)), 0, 0);
        ContestHud.text(g, font, ContestHud.decode(msg, tt - .1, .6), x0 + cw + 6, ty + 1.5, 8, W, al, 0, 0);
        return (int) Math.ceil(ty + 13);
    }

    /* =====================================================================================
       WIN "核弹机已击落"
       ===================================================================================== */
    private static int win(GuiGraphics g, Font font, double t, int w, float minPx) {
        double D = WIN_D, cx = w / 2.0, bw = CB_W, bh = CB_H, y = CB_Y, mid = y + bh / 2;
        double open = ContestHud.outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) ContestHud.flicker(t, D - .4, D);
        double a = t - HIT;
        double amp = .3 + (a > 0 ? 2.2 * Math.exp(-a / .15) : 0) + (t > SPLASH ? .8 * Math.exp(-(t - SPLASH) / .2) : 0);
        double shx = shakeX(t, amp), shy = shakeY(t, amp);
        // world: the jet flies right at the origin (scene units = jet units), the sea SEA units below; the camera follows the tail, then the store
        double sea = 70, fallT = Math.max(0, t - RIP);
        double fallX = Math.min(30, 9 * fallT), fallY = STORE_Y + 3 * fallT + 12 * fallT * fallT, fallR = fallT * 2.6;
        double follow = ease(seg(t, RIP, RIP + 1.1)), z = ContestHud.lerp(3.6, 2.6, ease(seg(t, 0, RIP))) * ContestHud.lerp(1, .85, follow);
        double fx = ContestHud.lerp(-16, fallX, follow), fy = ContestHud.lerp(0, Math.min(sea - 6, fallY), follow);
        double ax = cx - 8 + shx, ay = mid + 2 + shy, hzY = ay + (sea - fy) * z;
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        fadeFill(c, cx, y, bw, bh, new double[]{0, 1}, new int[]{0x141826, 0x6D3A26});
        if (hzY < y + bh + 10) {
            c.fill(ThreatCanvas.circle(cx + 40, hzY, 260, 14), 0xFF9A5A, .22f);   // the sun just down, glowing along the horizon
            c.fill(ContestHud.rect(cx - bw / 2, hzY, bw, y + bh + 20 - hzY), 0x0A0D12, 1f);
            c.fill(ContestHud.rect(cx - bw / 2, hzY - .5, bw, 1), 0xFFB07A, .5f);
            for (int i = 0; i < 60; i++) {   // the swell streaming past, faster nearer the lens
                double dep = (i % 8 + 1) / 8.0, wy = hzY + 1.5 + dep * dep * (y + bh + 10 - hzY), v = 60 + 500 * dep * dep, ln = 3 + 24 * dep;
                double wx = cx + bw / 2 + 40 - ((i * 83.7 + t * v) % (bw + 120));
                c.line(wx, wy, wx + ln, wy, .3 + .5 * dep, 0xC9805A, (float) (.1 + .28 * dep));
            }
        }
        for (int k = 0; k < 7; k++) ContestHud.puff(c, ((cx + 260 + k * 75 - 120 * t) % 540 + 540) % 540 + cx - 270, ay + (40 + (k % 3) * 9 - fy) * z, 12 + 4 * (k % 2), 0x7A5A5A, .35f, k + 50);
        c.push();
        c.translate(ax, ay); c.scale(z); c.translate(-fx, -fy);
        // flares popping (the decoy that fails)
        for (int i = 0; i < 5; i++) {
            double ft = t - .25 - i * .18;
            if (ft > 0 && ft < 1.6) { double r = .8 + ft * .6; c.fill(ThreatCanvas.circle(-20 - ft * 22, 3 + ft * 9 + ft * ft * 4, r, r), 0xFFF6C8, (float) (1 - ft / 1.6)); }
        }
        if (t < HIT) {
            // the missile from behind, its smoke trail
            double p = Math.pow(seg(t, 0, HIT), 1.6), mx = ContestHud.lerp(-150, -30, p), my = ContestHud.lerp(26, .5, p);
            for (int i = 0; i < 26; i++) {
                double k = i / 26.0, px = ContestHud.lerp(-200, mx, k), py = ContestHud.lerp(36, my, k) + Math.sin(i * 1.3 + t * 4) * .6, r = .6 + 2.2 * (1 - k);
                c.fill(ThreatCanvas.circle(px, py, r, r), 0xC9C3BB, (float) (.32 * k));
            }
            c.push(); c.translate(mx, my); c.rotate(Math.toDegrees(Math.atan2(-25.5, 120)));
            c.fill(ContestHud.rect(-5, -.5, 8, 1), 0xE8E8E8, 1f);
            c.fill(new double[]{3, -.5, 4.6, 0, 3, .5}, 0xFFFFFF, 1f);
            double fr = .9 + .4 * Math.random();
            c.fill(ThreatCanvas.circle(-5.6, 0, fr, fr), 0xFFD27A, 1f);
            c.pop();
            jet(c, 0xFF8A4A, .55f, .3);
            path(c, ContestHud.SIDE_CANOPY, 0x2A2030, 1f);
            c.line(0, 2.4, 0, STORE_Y - 2.2, .5, 0x3A3D44, 1f);
            store(c, 0, STORE_Y, 1, 1f, 0, 0xFF9A6A, 0, .3);
            double flm = 6 + 3 * Math.abs(Math.sin(t * 41));
            c.fill(new double[]{-31, -1, -31 - flm, -.1, -31, 1}, 0xFFB15C, .85f);
        } else {
            // the break: the front pitching down and away, the tail tumbling back, fire and smoke from the break
            double pitch = .25 * a + .08 * a * a;
            for (int part = 0; part < 2; part++) {
                boolean front = part == 0;
                double dx = front ? 6 * a : -10 * a, dy = front ? 4 * a + 5 * a * a : 2 * a + 7 * a * a, rot = front ? pitch : -1.6 * a;
                c.push(); c.translate(-12 + dx, dy); c.rotate(Math.toDegrees(rot)); c.translate(12, 0);
                if (front) c.clipRect(-12, -20, 48, 20); else c.clipRect(-60, -20, -12, 20);
                jet(c, 0xFF7A3A, .6f, .3);
                c.pop();
                for (int i = 0; i < 22; i++) {   // its plume: fire at the head, growing grey puffs behind
                    double k = i / 22.0, ta = a - k * .9;
                    if (ta < 0) continue;
                    double px = -12 + (front ? 6 : -10) * ta - k * 26 * (front ? 1 : -1), py = (front ? 4 * ta + 5 * ta * ta : 2 * ta + 7 * ta * ta) - k * 3;
                    double r = (i < 3 ? 2 : 1.4) + 4.6 * k;
                    int col = i < 3 ? ContestHud.mix(0xFFF1B8, 0xFF8A3A, i / 3.0) : ContestHud.mix(0x5A4A42, 0x2A2626, k);
                    c.fill(ThreatCanvas.circle(px + .8 * Math.sin(i * 2.7), py + .6 * Math.cos(i * 1.9), r, r), col, (float) ((1 - k) * (i < 3 ? .8 : .55)));
                }
            }
            // the store: on its pylon until RIP, then ripped away and tumbling down to the sea
            if (fallY < sea - 1) {
                for (int i = 1; i < 10; i++) {
                    double tb = fallT - i * .06;
                    if (tb < 0) break;
                    c.fill(ThreatCanvas.circle(Math.min(30, 9 * tb), STORE_Y + 3 * tb + 12 * tb * tb, .35, .35), 0xCFD3D8, (float) (.35 * (1 - i / 10.0)));
                }
                store(c, fallX, fallY, 1, 1f, fallR, 0xFF9A6A, 0, .3);
                NukeInterceptHud.trefoil(c, fallX + Math.cos(fallR) * 3.2, fallY + Math.sin(fallR) * 3.2, 1.1, HOS, .8f, 0);
            }
            for (int i = 0; i < 12; i++) {   // debris streaks thrown out of the break, falling
                if (a >= 1.1) break;
                double ang = i * 2.39 + .3, v = 26 * (.5 + .5 * Math.abs(Math.sin(i * 4.1))), a0 = Math.max(0, a - .04), d0 = v * a0, d1 = v * a;
                c.line(-12 + Math.cos(ang) * d0 - 6 * a, Math.sin(ang) * d0 + 9 * a0 * a0, -12 + Math.cos(ang) * d1 - 6 * a, Math.sin(ang) * d1 + 9 * a * a, .35, 0xFFD27A, (float) (1 - a / 1.1));
            }
            double grow = ContestHud.outCubic(Math.min(1, a / .5)), fade = 1 - seg(a, 1.1, 2.4);
            for (int i = 0; i < 16; i++) {   // the fireball: lobes rolling out and streaming back, white -> orange -> smoke
                double ang = i * 2.4, r = (1.5 + 6 * grow) * (.4 + .6 * Math.abs(Math.sin(i * 3.1))), heat = Math.min(1, a / 1.2 + (i % 4) * .08);
                int col = heat < .25 ? ContestHud.mix(0xFFF1B8, 0xFFB347, heat / .25) : heat < .6 ? ContestHud.mix(0xFFB347, 0xC0501C, (heat - .25) / .35) : ContestHud.mix(0xC0501C, 0x2E2A28, (heat - .6) / .4);
                double lr = (1 + 3.4 * grow) * (.7 + .3 * Math.sin(i * 1.7));
                if (lr > 0) c.fill(ThreatCanvas.circle(-12 + Math.cos(ang) * r - 7 * a, Math.sin(ang) * r * .7 - 1.2 * a, lr, lr), col, (float) (.92 * fade));
            }
            double core = 3 * grow;
            if (core > 0) c.fill(ThreatCanvas.circle(-12 - 7 * a, -1.2 * a, core, core), 0xFFF6D8, (float) (.9 * Math.max(0, 1 - a / .5)));   // the hot core
            double fr = 18 * Math.exp(-a / .18) + 2;
            c.fill(ThreatCanvas.circle(-12, 0, fr, fr), 0xFFF4D8, (float) Math.exp(-a / .15));   // the flash
        }
        c.pop();
        if (t > SPLASH) {   // the splash: a white column, drops, a ring, no flash
            double st = t - SPLASH, wx = ax + (Math.min(30, 9 * (SPLASH - RIP)) - fx) * z, wy = ay + (sea - fy) * z;
            double hh = 44 * Math.sin(Math.PI * Math.min(1, st / 1.4)), fa = Math.max(0, 1 - st / 1.7);
            for (int j = 0; j < 9; j++) {
                double u = j / 8.0;
                ContestHud.puff(c, wx + 2 * Math.sin(j * 1.7 + st), wy - hh * u * 1.3, (6 + 9 * (1 - u * .6)) * (.6 + .4 * Math.min(1, st / .3)), 0xE8EEF2, (float) (.55 * fa * (1 - u * .4)), j + 90);
            }
            for (int i = 0; i < 18; i++) {
                double ang = -Math.PI / 2 + (i / 17.0 - .5) * 1.9, v = 34 + 12 * Math.sin(i * 3.3), dx2 = Math.cos(ang) * v * st, dy2 = Math.sin(ang) * v * st + 40 * st * st;
                if (dy2 < 0) c.fill(ThreatCanvas.circle(wx + dx2, wy + dy2, 1.1, 1.1), 0xF2F6F8, (float) (.8 * fa));
            }
            c.fill(ThreatCanvas.circle(wx, wy, 12 + 34 * st, 2 + 2.4 * st), 0xCFD8DE, (float) (.5 * fa));
            c.stroke(NukeInterceptHud.circle(wx, wy, 18 + 50 * st, 3 + 3 * st, 32), true, .6, 0xE8EEF2, (float) (.4 * fa));
            c.fill(ThreatCanvas.circle(wx, wy - 4, 20, 20), 0xFFD9A0, (float) (.25 * Math.exp(-st / .12)));   // a glint as it hits
            double br = 10 + 8 * (1 - ContestHud.outCubic(Math.min(1, st / .2)));
            bracketsAt(c, wx, wy - 8, br, 12, AMB, .9f);
            c.line(wx + 14, wy - 14, cx + 110 + shx, y + 54 + shy, .5, W2, .6f);
        }
        if (a > 0 && a < .1) c.fill(ContestHud.rect(cx - bw / 2, y, bw, bh), 0xFFF4D8, (float) (.6 * (1 - a / .1)));
        c.end();
        if (t < HIT) rows(g, font, cx - 186 + shx, y + 40 + shy, new String[]{"FOX 2", "TRK 0471"}, new double[]{t - .1, t - .3}, new int[]{W, HOS}, al);
        else rows(g, font, cx - 186 + shx, y + 40 + shy, new String[]{"SPLASH ONE", "TRK 0471"}, new double[]{a, a + 1}, new int[]{AMB, W2}, al);
        if (t > SPLASH) rows(g, font, cx + 112 + shx, y + 46 + shy, new String[]{"WEAPON SAFE", "核弹未起爆"}, new double[]{t - SPLASH, t - SPLASH - .2}, new int[]{AMB, W}, al);
        else if (t > RIP) rows(g, font, cx + 112 + shx, y + 46 + shy, new String[]{"STORE SEPARATED"}, new double[]{t - RIP}, new int[]{W2}, al);
        ContestHud.cutTitle(g, font, c, t - HIT, cx, bw, y, bh, top, h, al, open * (1 - close), "TARGET DESTROYED", "核弹机已击落", AMB);   // held until the hit
        double tt = t - SPLASH, ty = y + bh + 8;
        if (tt <= 0) return (int) Math.ceil(y + bh);
        long n = Math.round(8000 * ContestHud.outCubic(seg(tt, .2, 1.2)));
        ContestHud.text(g, font, ContestHud.decode("支线任务完成 · 第 5 波即将开始", tt, .6), cx, ty, 8, W, al, 1, 0);
        ContestHud.text(g, font, "奖励 +" + String.format(Locale.ROOT, "%,d", n) + " 点券 · 按在场时长分", cx, ty + 13, 7, AMB, (float) (al * seg(tt, .1, .3)), 1, 0);
        return (int) Math.ceil(ty + 22);
    }

    /* =====================================================================================
       FAILURE "据点 #n 遭核打击"
       ===================================================================================== */
    private static int fail(GuiGraphics g, Font font, double t, int w, float minPx) {
        int bottom = 0;
        double cx = w / 2.0, bw = CB_W, bh = CB_H, y = CB_Y, mid = y + bh / 2;
        String site = "据点 #" + NukeIntercept.site;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        if (t < DET_D) {
            double D = DET_D, open = ContestHud.outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
            if (h >= .5) {
                float al = (float) ContestHud.flicker(t, D - .4, D);
                g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
                c.begin();
                c.alpha = al;
                double shx, shy;
                if (t < FALL_CUT) {
                    // the falling store close up, nose down, clouds streaking up past it
                    shx = shakeX(t, .5); shy = shakeY(t, .5);
                    fadeFill(c, cx, y, bw, bh, new double[]{0, 1}, new int[]{0x2A1A1A, 0x6A3A26});
                    for (int k = 0; k < 9; k++) ContestHud.puff(c, cx - 180 + k * 46 + 10 * Math.sin(k), ((y + bh + 20 + k * 37 - 160 * t) % (bh + 60) + bh + 60) % (bh + 60) + y - 30, 10 + 5 * (k % 3), 0x9A6A5A, .3f, k + 70);
                    for (int k = 0; k < 16; k++) {
                        double lx = cx - 190 + ((k * 61) % 380), ly = ((y + k * 23 - 400 * t) % (bh + 40) + bh + 40) % (bh + 40) + y - 20;
                        c.line(lx, ly, lx, ly + 10, .4, 0xE8D0C0, .25f);
                    }
                    double z = 5.6 + .4 * t, sx = cx - 10 + shx, sy = mid + 4 + shy, rot = Math.PI / 2 + .12 * Math.sin(t * 3.1);
                    store(c, sx, sy, z, 1f, rot, 0xFFB070, -.35, 0);   // the sunset rim on its left flank
                    NukeInterceptHud.trefoil(c, sx + Math.cos(rot) * 3.2 * z, sy + Math.sin(rot) * 3.2 * z, 1.3 * z, HOS, (float) (.75 + .25 * Math.sin(t * 10)), 0);
                    bracketsAt(c, sx, sy + 8, 20, 56, HOS, .9f);
                    c.end();
                    int n = 3 - Math.min(2, (int) Math.floor(t / (FALL_CUT / 3)));
                    rows(g, font, cx + 100 + shx, y + 38 + shy, new String[]{"IMPACT", "T-" + n}, new double[]{t - .1, .5}, new int[]{W2, HOS}, al);
                    rows(g, font, cx - 186 + shx, y + 38 + shy, new String[]{"TAC-NUC ×1", "GROUND ZERO  " + site}, new double[]{t - .1, t - .3}, new int[]{HOS, W}, al);
                } else {
                    double a = t - FALL_CUT, amp = .2 + 1.2 * Math.exp(-a / .12) + 5 * Math.exp(-Math.pow((a - 2.9) / .25, 2));
                    shx = shakeX(t, amp); shy = shakeY(t, amp);
                    detonation(c, cx, y, bw, bh, a, shx, shy);
                    c.fill(ContestHud.rect(cx - bw / 2, y, bw, bh), 0xFFF6E0, (float) (a < .08 ? 1 : .9 * Math.exp(-(a - .08) * 3.5)));   // the white-out
                    if (a > 2.8) c.fill(ContestHud.rect(cx - bw / 2, y, bw, bh), 0x6A4A35, (float) (.55 * Math.exp(-(a - 2.8) * 1.6)));   // dust over the lens
                    c.end();
                    rows(g, font, cx - 186 + shx, y + 40 + shy, new String[]{"DETONATION", "GROUND ZERO  " + site}, new double[]{a - .2, a - .4}, new int[]{HOS, W}, al);
                }
                ContestHud.cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "NUCLEAR STRIKE", site + " 遭核打击", HOS);
                bottom = (int) Math.ceil(y + bh);
            }
        }
        // the white-out spills over the whole screen at the detonation; the dust when the wall arrives
        double a = t - FALL_CUT;
        Minecraft mc = Minecraft.getInstance();
        int sh = mc.getWindow().getGuiScaledHeight();
        if (a > 0 && a < 6) {
            c.begin();
            if (a < 3) c.fill(ContestHud.rect(-20, -20, w + 40, sh + 40), 0xFFF6E0, (float) (.55 * (a < .1 ? 1 : Math.exp(-(a - .1) * 2.2))));
            if (a > 2.8) c.fill(ContestHud.rect(-20, -20, w + 40, sh + 40), 0x6A4A35, (float) (.35 * Math.exp(-(a - 2.8) * 1.2)));
            c.end();
        }
        double tt = t - DET_D;
        if (tt > 0) bottom = Math.max(bottom, banner(g, font, c, t, tt, w, site));
        return bottom;
    }

    /** The stronghold's skyline, the fireball climbing into a mushroom, the condensation ring, the base surge, the dust wall (the tactical-weapons art). */
    private static void detonation(ThreatCanvas c, double cx, double y, double bw, double bh, double a, double shx, double shy) {
        c.push();
        c.translate(shx, shy);
        fadeFill(c, cx, y, bw, bh, new double[]{0, .5, .85, 1}, new int[]{0x07080C, 0x121722, 0x2A2A33, 0x5A3A2C});
        double dx = cx + 18, h2 = y + 74;
        c.fill(NukeInterceptHud.circle(dx, h2 - 20, 220, 220, 32), 0xFF7A2A, (float) (.32 * Math.exp(-a * .4)));   // the sky lit by the fireball
        c.fill(ContestHud.rect(cx - bw / 2 - 10, h2, bw + 20, bh), 0x0A0B0E, 1f);
        for (int k = -9; k <= 9; k++) {   // the stronghold's skyline: PAC launchers with raised tubes, a radar mast, sheds
            double bx2 = cx + k * 21 + 6 * Math.sin(k * 1.7);
            int kind = (k + 20) % 4;
            if (kind == 0) {
                c.fill(ContestHud.rect(bx2, h2 - 4, 14, 4), 0x0A0B0E, 1f);
                c.fill(new double[]{bx2 + 3, h2 - 4, bx2 + 6, h2 - 4, bx2 + 15, h2 - 12, bx2 + 12, h2 - 12}, 0x0A0B0E, 1f);
            } else if (kind == 1) {
                c.fill(ContestHud.rect(bx2 + 5, h2 - 18, 1.5, 18), 0x0A0B0E, 1f);
                c.fill(new double[]{bx2 + 1, h2 - 20, bx2 + 11, h2 - 20, bx2 + 9, h2 - 16, bx2 + 3, h2 - 16}, 0x0A0B0E, 1f);
            } else c.fill(ContestHud.rect(bx2, h2 - 3 - 3 * Math.abs(Math.sin(k)), 10 + 4 * (kind - 2), 6), 0x0A0B0E, 1f);
        }
        double fA = Math.max(0, 1 - a / 3);
        c.fill(NukeInterceptHud.circle(dx, h2, 14 + 120 * ContestHud.outCubic(Math.min(1, a / 2.4)), 3 + 4 * Math.min(1, a / 2), 32), 0x7A5038, (float) (.65 * fA + .2));   // base surge
        double capR = 10 + 24 * ContestHud.outCubic(Math.min(1, a / 1.8)) + 2.5 * a, capY = h2 - 10 - 40 * ContestHud.outCubic(Math.min(1, a / 2.6)) - 2 * a, cool = Math.min(1, a / 3);
        if (a > .35) {   // the stem
            double sw = 4 + 4 * Math.min(1, a / 1.5);
            c.fill(new double[]{dx - sw * 2.4, h2, dx - sw, h2 - 10, dx - sw * .8, capY + capR * .2, dx + sw * .8, capY + capR * .2, dx + sw, h2 - 10, dx + sw * 2.4, h2},
                    ContestHud.mix(0xFF9A3A, 0x5A3020, cool), .9f);
        }
        for (int j = 0; j < 11; j++) {   // the cap: a rolling flattened ring of lobes, lit from below
            double ang = j / 11.0 * Math.PI * 2 + a * .6, lr = capR * .5;
            boolean low = Math.sin(ang) > 0;
            c.fill(ThreatCanvas.circle(dx + Math.cos(ang) * capR * .82, capY + Math.sin(ang) * capR * .3, lr, lr), ContestHud.mix(low ? 0xFFB347 : 0xC0501C, low ? 0x7A3A1C : 0x3A2018, cool), .95f);
        }
        double core = capR * .52;
        c.fill(ThreatCanvas.circle(dx, capY, core, core), 0xFFF1B8, (float) (.9 * Math.max(0, 1 - a / 1.3)));   // the hot core
        if (a > .3 && a < 1.6) {   // condensation ring
            double rr = capR * (1.2 + 1.6 * (a - .3));
            c.stroke(NukeInterceptHud.circle(dx, capY + capR * .1, rr, rr * .22, 32), true, 1.3, W, (float) (.5 * (1 - (a - .3) / 1.3)));
        }
        c.fill(ContestHud.rect(cx - bw / 2 - 10, h2, bw + 20, bh), 0xFF7A2A, (float) (.25 * Math.exp(-a * 1.3)));   // the ground lit
        double fw = Math.min(1, Math.max(0, (a - 1.4) / 1.4)), yf = h2 + (y + bh + 10 - h2) * fw * fw;   // the dust shock wall rolling in at the lens
        if (a > 1.4 && a < 3.4) {
            double[] wl = new double[2 * 26];
            wl[0] = cx - bw / 2 - 10; wl[1] = yf + 2;
            for (int k = -10; k <= 10; k++) {
                wl[2 * (k + 11)] = cx + k * 20;
                wl[2 * (k + 11) + 1] = yf - (5 + 40 * fw) * (.7 + .3 * Math.abs(Math.sin(k * 1.9 + a * 3)));
            }
            wl[44] = cx + bw / 2 + 10; wl[45] = yf + 2;
            wl[46] = cx + bw / 2 + 10; wl[47] = y + bh + 14;
            wl[48] = cx - bw / 2 - 10; wl[49] = y + bh + 14;
            c.fill(java.util.Arrays.copyOf(wl, 50), 0x6A4A35, (float) (.7 * Math.min(1, (3.4 - a) * 1.5)));
        }
        c.pop();
    }

    /** The strike banner and the rebuild clock (the PAC comes back later, user 10-25 "只不过会晚一点再重新建立PAC系统"). */
    private static int banner(GuiGraphics g, Font font, ThreatCanvas c, double t, double tt, int w, String site) {
        float al = (float) ContestHud.flicker(t, FAIL_D - .4, FAIL_D);
        double bwid = BANNER_W, bx = (w - bwid) / 2, bh = 66, y = 66, open = ContestHud.outCubic(seg(tt, 0, .3)), cx = w / 2.0;
        double left = NukeIntercept.rebuildLeft();
        if (rebuildFor != NukeIntercept.failAt) { rebuildFor = NukeIntercept.failAt; rebuildFrom = -1; }
        if (left > rebuildFrom) rebuildFrom = left;   // the bar runs from the longest it has shown for this failure
        c.begin();
        c.alpha = al;
        c.fill(ContestHud.rect(cx - bwid / 2 * open, y, bwid * open, bh), 0x280606, .82f);
        c.line(cx - bwid / 2 * open, y, cx + bwid / 2 * open, y, .7, HOS, 1f);
        c.line(cx - bwid / 2 * open, y + bh, cx + bwid / 2 * open, y + bh, .7, HOS, 1f);
        double now = ContestHud.now();
        NukeInterceptHud.trefoil(c, bx + 28, y + bh / 2, 14, HOS, (float) (.8 + .2 * Math.sin(now * 4)), now * .4);
        double px = bx + 54, pw = bwid - 66, py = y + 52;
        if (tt > 1.2 && left >= 0) {
            double pr = rebuildFrom > 0 ? 1 - left / rebuildFrom : 0;
            c.fill(ContestHud.rect(px, py, pw, 3), 0x000000, .5f);
            c.fill(ContestHud.rect(px, py, pw * pr, 3), AMB, .9f);
            for (int i = 0; i < 12; i++) c.line(px + pw * i / 12, py - 1, px + pw * i / 12, py + 4, .3, W2, .5f);
        }
        c.end();
        ContestHud.text(g, font, ContestHud.decode("NUCLEAR STRIKE", tt - .1, .4), bx + 54, y + 7, 9, HOS, al, 0, 1.2);
        ContestHud.text(g, font, ContestHud.decode("核打击 · " + site + " 争夺失败", tt - .3, .6), bx + 54, y + 20, 13, W, al, 0, 0);
        ContestHud.text(g, font, ContestHud.decode("敌方 PAC 系统重建中", tt - .8, .6), bx + 54, y + 38, 7, SUB, al, 0, 0);
        if (tt > 1.2 && left >= 0) NukeInterceptHud.rollText(g, font, "rebuild", "REBUILD " + NukeInterceptHud.clock(left), bx + bwid - 12, y + 36, 8.5, AMB, al, 2, .6, now);
        return (int) Math.ceil(y + bh);
    }

    /* ---------------- helpers ---------------- */

    private static double shakeX(double t, double amp) { return amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)); }
    private static double shakeY(double t, double amp) { return amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6)); }

    /** The band's backdrop: a vertical gradient through (stop, colour) pairs, faded out towards both ends (32 columns). */
    private static void fadeFill(ThreatCanvas c, double cx, double y, double bw, double bh, double[] stops, int[] cols) {
        int n = 32;
        double y0 = y - 10, y1 = y + bh + 10;
        for (int i = 0; i < n; i++) {
            double u = (i + .5) / n, fa = Math.min(1, (1 - Math.abs(u * 2 - 1)) * 2.2), x = cx - bw / 2 + bw * i / n - .3, cw = bw / n + .6;
            float a = (float) (.97 * fa);
            // above the first stop and below the last: their colours; between stops: rows sized by the gap (a sharp horizon stays sharp)
            c.fill(ContestHud.rect(x, y0, cw, y + bh * stops[0] - y0 + .3), cols[0], a);
            for (int s = 0; s + 1 < stops.length; s++) {
                double ya = y + bh * stops[s], yb = y + bh * stops[s + 1];
                int rows = Math.max(1, (int) Math.ceil((yb - ya) / 4));
                for (int r = 0; r < rows; r++) {
                    double ra = ya + (yb - ya) * r / rows, rb = ya + (yb - ya) * (r + 1) / rows;
                    c.fill(ContestHud.rect(x, ra, cw, rb - ra + .3), ContestHud.mix(cols[s], cols[s + 1], (r + .5) / rows), a);
                }
            }
            double last = y + bh * stops[stops.length - 1];
            c.fill(ContestHud.rect(x, last, cw, y1 - last), cols[cols.length - 1], a);
        }
    }

    /** Fills a path's parts. */
    private static void path(ThreatCanvas c, String d, int col, float al) {
        for (double[] part : ThreatPath.of(d).parts) c.fill(part, col, al);
    }

    /** The side-view JH-17: a rim in colour rim offset down by off (light from below), then the dark airframe. */
    private static void jet(ThreatCanvas c, int rim, float rimA, double off) {
        for (int lit = 0; lit < 2; lit++) {
            c.push(); c.translate(0, lit == 0 ? off : 0);
            for (String d : ContestHud.SIDE_JET) path(c, d, lit == 0 ? rim : 0x0B0D12, lit == 0 ? rimA : 1f);
            c.pop();
        }
    }

    /** The store at (x, y), size s, turned by rot (radians): a rim offset (litX, litY) store units on screen (light from that side), then the casing and its gold bands. */
    private static void store(ThreatCanvas c, double x, double y, double s, float al, double rot, int rim, double litX, double litY) {
        for (int lit = 0; lit < 2; lit++) {
            c.push();
            c.translate(x + (lit == 0 ? litX * s : 0), y + (lit == 0 ? litY * s : 0)); c.rotate(Math.toDegrees(rot)); c.scale(s);
            path(c, NUKE_STORE, lit == 0 ? rim : 0x151A20, al * (lit == 0 ? .6f : 1f));
            path(c, STORE_FINS, lit == 0 ? rim : 0x151A20, al * (lit == 0 ? .6f : 1f));
            c.pop();
        }
        c.push();
        c.translate(x, y); c.rotate(Math.toDegrees(rot)); c.scale(s);
        c.line(-2, -2.6, -2, 2.2, .35, GOLD, al * .7f);
        c.line(-.6, -2.6, -.6, 2.2, .35, GOLD, al * .7f);
        c.pop();
    }

    /** Corner ticks round (x, y), half-sizes r, ry (the cut-ins' lock marks). */
    private static void bracketsAt(ThreatCanvas c, double x, double y, double r, double ry, int col, float a) {
        double k = Math.min(r, ry) * .5;
        for (int q = 0; q < 4; q++) {
            double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1;
            c.line(x + sx * r, y + sy * ry, x + sx * (r - k), y + sy * ry, .6, col, a);
            c.line(x + sx * r, y + sy * ry, x + sx * r, y + sy * (ry - k), .6, col, a);
        }
    }

    /** Readout rows decoding in, 8 px apart (they ride the shake: the caller adds it to x, y). */
    private static void rows(GuiGraphics g, Font font, double x, double y, String[] s, double[] t, int[] col, float al) {
        for (int j = 0; j < s.length; j++) if (t[j] > 0) ContestHud.text(g, font, ContestHud.decode(s[j], t[j], .3), x, y + j * 8, 6, col[j], al, 0, 1.2);
    }
}
