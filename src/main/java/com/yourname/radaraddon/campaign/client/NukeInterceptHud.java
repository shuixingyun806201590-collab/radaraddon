package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * The nuke-intercept side mission's HUD (CZ-1, user 10-25 "专门画动画和UI"), the approved preview
 * (docs/ai/previews/campaign-nuke-intercept.html) drawn from {@link NukeIntercept}'s state:
 * <ul>
 * <li>top centre: the mission panel - a mini radar (north up, the bomber's dot against the 6 km entry ring), INTERCEPT 拦截核弹机, the
 * phase tag (brackets snap onto it on each change), the run-in strip (the bomber's progress toward the node, the 2.5 km run-in mark,
 * DIST and ETA rolling), or IMPACT T-n once the bomb is away;</li>
 * <li>the bomber's marker: brackets, trefoil and distance on the bomber when in view, chevrons at the screen edge when not;</li>
 * <li>RUN-IN: a warning strip sweeping across; PULL-UP: hazard stripes and NUCLEAR RELEASE IMMINENT; WEAPON AWAY: the impact dial
 * (a ring pulses with each tick of the fall clock, red in the last NukeIntercept.HALF_TICK s);</li>
 * <li>red screen edges beating faster as it closes, the whole screen pulsing while the bomb falls.</li>
 * </ul>
 * Hidden while the opening cut-in plays; the cut-ins themselves are NukeInterceptCut's. render is the campaign_nuke overlay layer;
 * late (after the whole GUI) draws when a full-screen view (the EO pod) cancelled the overlays. Top-level class.
 */
public final class NukeInterceptHud {
    static final int W = ContestHud.W, W2 = ContestHud.W2, AMB = ContestHud.AMB, HOS = ContestHud.HOS, SUB = 0xC4CAD1, PANEL = 0x0B1218, EDGE = 0xFF281E;
    /** NukeMission: the entry ring and the run-in radius (m). */
    static final double ENTRY_R = 6000, RUNIN_R = 2500;
    static final double PANEL_W = 262, PANEL_Y = 8, PANEL_H = 50;
    private static boolean overlayDrew;
    /** When the panel first showed for this mission (wall s; -1 none): its open animation and scan sweep. */
    private static double shownAt = -1;
    /** Rolling digits: the current and previous text per key, and when it changed. */
    private static final Map<String, String> ROLL_CUR = new HashMap<>(), ROLL_PREV = new HashMap<>();
    private static final Map<String, Double> ROLL_AT = new HashMap<>();

    private NukeInterceptHud() {}

    /** Overlay layer (campaign_nuke), between the contest HUD and the kill notice. */
    public static void render(GuiGraphics g, int w, int h) {
        overlayDrew = true;
        draw(g, w, h);
    }

    /** After the whole GUI (NukeInterceptHudLate): a view that cancelled the overlay layer still shows the mission. */
    static void late(GuiGraphics g, int w, int h) {
        if (!overlayDrew) draw(g, w, h);
        overlayDrew = false;
    }

    private static void draw(GuiGraphics g, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        double now = ContestHud.now();
        boolean active = NukeIntercept.active();
        if (!active) shownAt = -1;
        boolean cut = now - NukeIntercept.openAt < NukeInterceptCut.OPEN_D || now - NukeIntercept.winAt < NukeInterceptCut.WIN_D
                || now - NukeIntercept.failAt < NukeInterceptCut.FAIL_D;
        if (!active && !cut) return;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        Font font = mc.font;
        int bottom = 0;
        if (active && now - NukeIntercept.openAt >= NukeInterceptCut.OPEN_D) {   // the opening cut-in tells it first
            edges(g, w, h, now, minPx);
            marker(g, font, mc, w, h, now, minPx);
            runInStrip(g, font, w, h, now, minPx);
            tossAlarm(g, font, w, h, now, minPx);
            impactDial(g, font, w, h, now, minPx);
            bottom = panel(g, font, w, now, minPx);
        }
        bottom = Math.max(bottom, NukeInterceptCut.render(g, font, now, w, minPx));
        if (bottom > 0) CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom);   // the kill notice stacks below
    }

    /* ---------------- the mission panel ---------------- */

    private static String phaseCode(int s) { return s == NukeIntercept.RUNIN ? "RUN-IN" : s == NukeIntercept.TOSS ? "PULL-UP" : s == NukeIntercept.AWAY ? "WEAPON AWAY" : "INBOUND"; }
    private static String phaseZh(int s) { return s == NukeIntercept.RUNIN ? "低空突防" : s == NukeIntercept.TOSS ? "拉起抛投" : s == NukeIntercept.AWAY ? "核弹已投下" : "接近中"; }
    private static int phaseCol(int s) { return s == NukeIntercept.RUNIN ? AMB : s == NukeIntercept.TOSS || s == NukeIntercept.AWAY ? HOS : W; }

    /** Returns its bottom edge. */
    private static int panel(GuiGraphics g, Font font, int w, double now, float minPx) {
        if (shownAt < 0) shownAt = now;
        int state = NukeIntercept.state;
        double t = now - shownAt, pt = now - NukeIntercept.stateAt, cx = w / 2.0, pw = PANEL_W, x0 = cx - pw / 2;
        double kick = pt < .5 ? Math.exp(-pt / .12) : 0, y = PANEL_Y + (Math.random() - .5) * 3 * kick, kx = (Math.random() - .5) * 3 * kick;   // a jolt on each phase change
        double open = ContestHud.outCubic(seg(t, 0, .3));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.push();
        c.translate(kx, 0);
        c.fill(ContestHud.rect(cx - pw / 2 * open, y, pw * open, PANEL_H), PANEL, .66f);
        if (kick > 0) c.fill(ContestHud.rect(cx - pw / 2 * open, y, pw * open, PANEL_H), 0xFFFFFF, (float) (.25 * kick));
        c.line(cx - pw / 2 * open, y, cx + pw / 2 * open, y, .7, HOS, 1f);
        c.line(cx - pw / 2 * open, y + PANEL_H, cx + pw / 2 * open, y + PANEL_H, .4, W2, .5f);
        if (open < 1) { c.pop(); c.end(); return (int) Math.ceil(y + PANEL_H); }
        // a scan sweep across the panel every 3 s
        double sp = ((now - shownAt) % 3) / .6;
        if (sp < 1) {
            double sxp = x0 + pw * sp;
            for (int i = 0; i < 10; i++) {
                double a0 = sxp - 30 + i * 3;
                if (a0 + 3 <= x0) continue;
                double l = Math.max(x0, a0);
                c.fill(ContestHud.rect(l, y + 1, a0 + 3 - l, PANEL_H - 2), HOS, (float) (.22 * (i + .5) / 10));
            }
        }
        // mini radar, left: north up, the bomber's dot against the entry ring, our node in the middle
        double rcx = x0 + 22, rcy = y + 27, rr = 15, sw = now * 2 * Math.PI / 1.6;
        c.stroke(circle(rcx, rcy, rr, rr, 40), true, .4, W2, .5f);
        c.stroke(circle(rcx, rcy, rr / 2, rr / 2, 32), true, .3, W2, .35f);
        for (int i = 0; i < 12; i++) { double a = sw - i * .06; c.line(rcx, rcy, rcx + Math.cos(a) * rr, rcy + Math.sin(a) * rr, .5, W, (float) (.4 * (1 - i / 12.0))); }
        if (NukeIntercept.up && state != NukeIntercept.AWAY) {
            double[] b = NukeIntercept.bomberNow();
            double dx = b[0] - NukeIntercept.siteX, dz = b[2] - NukeIntercept.siteZ, hd = Math.max(1, Math.hypot(dx, dz)), rd = rr * Math.min(1, hd / ENTRY_R);
            c.fill(circle(rcx + dx / hd * rd, rcy + dz / hd * rd, 1.6, 1.6, 12), HOS, (float) (.6 + .4 * Math.sin(now * 8)));
        }
        c.fill(new double[]{rcx, rcy - 1.5, rcx + 1.5, rcy, rcx, rcy + 1.5, rcx - 1.5, rcy}, AMB, 1f);
        // header trefoil
        double hx = x0 + 44;
        trefoil(c, hx + 4, y + 9.5, 4.5, HOS, (float) (.8 + .2 * Math.sin(now * 5)), now * .6);
        // phase tag: brackets contract onto it on change
        String code = phaseCode(state), zh = phaseZh(state);
        int col = phaseCol(state);
        float blink = state == NukeIntercept.TOSS || state == NukeIntercept.AWAY ? (((int) Math.floor(now * 4)) % 2 == 1 ? 1f : .55f) : 1f;
        double tw = Math.max(ContestHud.width(font, code, 6.5, .6), ContestHud.width(font, zh, 5.5, 0)), tx = x0 + pw - 10 - tw, s = 1 + 1.6 * Math.max(0, 1 - pt / .18);
        brackets(c, tx + tw / 2, y + 10, (tw / 2 + 5) * s, 7 * s, col, blink);
        boolean away = state == NukeIntercept.AWAY;
        double lx0 = hx, lx1 = x0 + pw - 26, ly = y + 28, bxp = lx0;
        if (!away) {
            // the run-in strip: the bomber's progress from the entry ring to the node
            double p = 1 - Math.min(1, NukeIntercept.dist / ENTRY_R);
            bxp = ContestHud.lerp(lx0, lx1, p);
            c.line(lx0, ly, bxp, ly, .6, HOS, .9f);
            double dash = (now * 12) % 5;
            for (double x = bxp + 3 + dash; x < lx1 - 3; x += 5) c.line(x, ly, Math.min(x + 2.5, lx1 - 3), ly, .4, W2, .55f);
            c.line(lx0, ly - 2.5, lx0, ly + 2.5, .5, W2, .7f);
            double[] pr = {lx1, ly - 4, lx1 + 4, ly, lx1, ly + 4, lx1 - 4, ly};
            double np = .5 + .5 * Math.sin(now * 6), ph = (now * 1.2) % 1;
            c.fill(pr, AMB, (float) (.2 + .2 * np));
            c.stroke(pr, true, .6, AMB, 1f);
            c.stroke(circle(lx1, ly, 5 + 4 * ph, 5 + 4 * ph, 24), true, .4, AMB, (float) (1 - ph));
            double tick = ContestHud.lerp(lx0, lx1, 1 - RUNIN_R / ENTRY_R);
            c.line(tick, ly - 2, tick, ly + 2, .4, AMB, .6f);
            c.push(); c.translate(bxp, ly); c.rotate(90); c.scale(.3); c.translate(-24, -15);   // the bomber riding the strip, nose to the node
            for (double[] part : ThreatPath.of(ThreatIcons.JET).parts) { c.fill(part, HOS, .25f); c.stroke(part, true, 1.6, HOS, 1f); }
            c.pop();
        }
        c.pop();
        c.end();
        // texts ride the same jolt
        double tt = t - .3;
        ContestHud.text(g, font, ContestHud.decode("INTERCEPT", tt, .35), hx + 12 + kx, y + 5, 8.5, HOS, 1f, 0, 1);
        ContestHud.text(g, font, ContestHud.decode("拦截核弹机", tt - .15, .35), hx + 12 + ContestHud.width(font, "INTERCEPT", 8.5, 1) + 6 + kx, y + 6, 7, SUB, 1f, 0, 0);
        ContestHud.text(g, font, ContestHud.decode(code, pt, .3), tx + kx, y + 4, 6.5, col, blink, 0, .6);
        ContestHud.text(g, font, zh, tx + kx, y + 11.5, 5.5, col, .85f * blink, 0, 0);
        if (away) {
            double left = Math.max(0, NukeIntercept.impactLeft());
            float fl = left < 6 ? (((int) Math.floor(now * 6)) % 2 == 1 ? 1f : .35f) : 1f;
            rollText(g, font, "impact", "IMPACT T-" + String.format(Locale.ROOT, "%02d", (int) Math.ceil(left)), cx + 10 + kx, y + 22, 12, HOS, fl, 1, 1.2, now);
            ContestHud.text(g, font, "核弹下落中 · 立即远离据点 2 km 以上", cx + 10 + kx, y + 38, 6, SUB, 1f, 1, 0);
        } else {
            ContestHud.text(g, font, "#" + NukeIntercept.site, lx1 + 7 + kx, ly - 3.5, 6, AMB, 1f, 0, 0);
            rollText(g, font, "dist", "DIST " + String.format(Locale.ROOT, "%.1f km", NukeIntercept.dist / 1000), lx0 + kx, y + 36, 6.5, W2, 1f, 0, .4, now);
            rollText(g, font, "eta", "ETA " + clock(NukeIntercept.eta), lx1 + 14 + kx, y + 35, 8.5, state == NukeIntercept.INBOUND ? AMB : HOS, 1f, 2, .6, now);
        }
        return (int) Math.ceil(y + PANEL_H);
    }

    /* ---------------- the bomber's marker ---------------- */

    private static void marker(GuiGraphics g, Font font, Minecraft mc, int w, int h, double now, float minPx) {
        int state = NukeIntercept.state;
        if (!NukeIntercept.up || state == NukeIntercept.AWAY) return;
        double[] b = NukeIntercept.bomberNow();
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 cp = cam.getPosition();
        Vector3f f = cam.getLookVector(), u = cam.getUpVector(), l = cam.getLeftVector();
        double rx = b[0] - cp.x, ry = b[1] - cp.y, rz = b[2] - cp.z;
        double vz = rx * f.x() + ry * f.y() + rz * f.z(), vx = -(rx * l.x() + ry * l.y() + rz * l.z()), vy = rx * u.x() + ry * u.y() + rz * u.z();
        double k = (h / 2.0) / Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        double hd = Math.hypot(b[0] - mc.player.getX(), b[2] - mc.player.getZ());
        String dist = state == NukeIntercept.TOSS ? "拉起中" : String.format(Locale.ROOT, "%.1f km", hd / 1000);
        float blink = state != NukeIntercept.INBOUND ? (((int) Math.floor(now * 5)) % 2 == 1 ? 1f : .4f) : 1f;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        if (vz > 1) {
            double sx = w / 2.0 + vx / vz * k, sy = h / 2.0 - vy / vz * k;
            if (sx > 16 && sx < w - 16 && sy > 16 && sy < h - 16) {   // in view: brackets on it
                double br = 7 + 1.5 * Math.sin(now * 6);
                c.begin();
                brackets(c, sx, sy, br, br, HOS, 1f);
                trefoil(c, sx + 13, sy - 8, 3.5, HOS, blink, now * .6);
                c.end();
                ContestHud.text(g, font, "JH-17 ×1", sx + 19, sy - 11, 6, HOS, 1f, 0, .5);
                ContestHud.text(g, font, dist, sx + 19, sy - 3.5, 6, W, 1f, 0, .3);
                return;
            }
        }
        // out of view: chevrons running out at the side it is on
        int side = vx >= 0 ? 1 : -1;
        double x = side > 0 ? w - 16 : 16, y = h * .42;
        c.begin();
        for (int i = 0; i < 3; i++) {
            double ph = (now * 1.8 + i / 3.0) % 1, kxx = x - side * (16 - ph * 14);
            float a = (float) (Math.sin(Math.PI * ph) * blink);
            double[] p = {kxx + side * 5, y, kxx - side * 2, y - 6, kxx - side * 2, y + 6};
            c.fill(p, HOS, .35f * a);
            c.stroke(p, true, .7, HOS, a);
        }
        double lx = side > 0 ? x - 26 : x + 26;
        trefoil(c, lx, y - 11, 4, HOS, blink, now * .6);
        c.end();
        int align = side > 0 ? 2 : 0;
        ContestHud.text(g, font, "JH-17 ×1", lx, y + 9, 6, HOS, 1f, align, .5);
        rollText(g, font, "mdist", dist, lx, y + 17, 6.5, W, 1f, align, .3, now);
        ContestHud.text(g, font, "核弹机", lx, y + 25.5, 5.5, SUB, .9f, align, 0);
    }

    /* ---------------- phase alarms ---------------- */

    /** RUN-IN: a warning strip sweeps across the lower middle. */
    private static void runInStrip(GuiGraphics g, Font font, int w, int h, double now, float minPx) {
        if (NukeIntercept.state != NukeIntercept.RUNIN) return;
        double t = now - NukeIntercept.stateAt;
        if (t > 2.6) return;
        double y = h * .645, sw = w * .9, x = ContestHud.lerp(w + 20, -sw, ease(seg(t, 0, 2.6)));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.fill(ContestHud.rect(x, y, sw, 20), 0x281806, .8f);
        for (int i = 0; i < sw / 12; i++) c.fill(new double[]{x + i * 12, y, x + i * 12 + 6, y, x + i * 12 + 2, y + 3, x + i * 12 - 4, y + 3}, AMB, .8f);
        c.end();
        String msg = "LOW-LEVEL RUN-IN  ·  低空突防  ·  " + String.format(Locale.ROOT, "%.1f KM", NukeIntercept.dist / 1000) + "  ·  ETA " + clock(NukeIntercept.eta);
        ContestHud.text(g, font, msg, x + sw / 2, y + 7, 8, AMB, 1f, 1, .8);
    }

    /** PULL-UP: hazard stripes top and bottom, the release warning in the middle. */
    private static void tossAlarm(GuiGraphics g, Font font, int w, int h, double now, float minPx) {
        if (NukeIntercept.state != NukeIntercept.TOSS) return;
        double t = now - NukeIntercept.stateAt, sh = 9;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        for (int k = 0; k < 2; k++) {
            double y = k == 0 ? 0 : h - sh;
            c.fill(ContestHud.rect(0, y, w, sh), 0x160303, .8f);
            for (int i = -2; i < w / 14.0 + 2; i++) {
                double x = i * 14 + (now * 50) % 14 * (k == 1 ? -1 : 1);
                c.fill(new double[]{x, y, x + 7, y, x + 7 - sh, y + sh, x - sh, y + sh}, HOS, .85f);
            }
        }
        double s = ContestHud.lerp(1.6, 1, ContestHud.outCubic(seg(t, 0, .15))), cx = w / 2.0, cy = h * .66;
        float fl = ((int) Math.floor(now * 5)) % 2 == 1 ? 1f : .45f;
        c.fill(ContestHud.rect(cx - 150 * s, cy - 14 * s, 300 * s, 30 * s), 0x200403, .6f);
        c.end();
        ContestHud.text(g, font, "NUCLEAR RELEASE IMMINENT", cx, cy - 11 * s, 11 * s, HOS, fl, 1, 1.6 * s);
        ContestHud.text(g, font, "核弹即将投放 · 隐蔽", cx, cy + 4 * s, 8 * s, 0xFFFFFF, fl, 1, 0);
    }

    /** WEAPON AWAY: the impact dial in the middle of the screen; a ring pulses with each tick of the fall clock. */
    private static void impactDial(GuiGraphics g, Font font, int w, int h, double now, float minPx) {
        if (NukeIntercept.state != NukeIntercept.AWAY) return;
        double t = now - NukeIntercept.stateAt, left = Math.max(0, NukeIntercept.impactLeft()), f = Math.min(1, left / NukeIntercept.TOF);
        double cx = w / 2.0, cy = h * .64, R = 26, s = outBack(seg(t, 0, .3));
        if (s <= .01) return;
        float fl = left < 6 ? (((int) Math.floor(now * 6)) % 2 == 1 ? 1f : .4f) : 1f;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.push();
        c.translate(cx, cy); c.scale(s); c.translate(-cx, -cy);
        c.fill(circle(cx, cy, R + 6, R + 6, 48), 0x1A0302, .55f);
        double tk = Math.max(0, 1 - (now - NukeIntercept.tickAt) / .18);
        if (tk > 0) { double rr = R + 6 + 5 * (1 - tk); c.stroke(circle(cx, cy, rr, rr, 48), true, .8, left <= NukeIntercept.HALF_TICK ? HOS : W, (float) (.7 * tk)); }
        c.stroke(circle(cx, cy, R, R, 48), true, .5, W2, .4f);
        if (f > 0) c.stroke(arc(cx, cy, R, -Math.PI / 2, -Math.PI / 2 + 2 * Math.PI * f, 48), false, 2, HOS, 1f);
        int marks = (int) NukeIntercept.TOF; // one mark per second of the fall
        for (int i = 0; i < marks; i++) {
            double a = -Math.PI / 2 + i / (double) marks * 2 * Math.PI;
            c.line(cx + Math.cos(a) * (R + 3), cy + Math.sin(a) * (R + 3), cx + Math.cos(a) * (R + 5.5), cy + Math.sin(a) * (R + 5.5), .5, HOS, i / (double) marks < f ? .9f : .25f);
        }
        trefoil(c, cx, cy - R - 12, 5, HOS, fl, now);
        c.pop();
        c.end();
        rollText(g, font, "dial", String.format(Locale.ROOT, "%02d", (int) Math.ceil(left)), cx, cy - 9 * s, 16 * s, HOS, fl, 1, 1, now);
        ContestHud.text(g, font, "IMPACT", cx, cy + 9 * s, 5.5 * s, W2, 1f, 1, .8);
        ContestHud.text(g, font, "TAKE COVER · 远离爆心 2 KM", cx, cy + (R + 9) * s, 7 * s, 0xFFFFFF, fl, 1, 0);
    }

    /** Red screen edges, beating faster as the bomber closes; a flare on each phase change; the whole screen pulsing while the bomb falls. */
    private static void edges(GuiGraphics g, int w, int h, double now, float minPx) {
        int state = NukeIntercept.state;
        double per = state == NukeIntercept.INBOUND ? 1.4 : state == NukeIntercept.RUNIN ? .8 : .42, base = state == NukeIntercept.INBOUND ? .07 : state == NukeIntercept.RUNIN ? .12 : .2;
        double a = base * (1 + .9 * (.5 + .5 * Math.sin(now * 2 * Math.PI / per)));
        a = Math.max(a, .5 * Math.max(0, Math.sin(Math.PI * seg(now - NukeIntercept.stateAt, 0, .4))));
        double d = 72;
        int n = 12;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        for (int i = 0; i < n; i++) {   // a gradient out of strips, opaque at the edge
            double o = d * i / n, sz = d / n + .3;
            float al = (float) (a * (1 - (i + .5) / n));
            c.fill(ContestHud.rect(0, o, w, sz), EDGE, al);
            c.fill(ContestHud.rect(0, h - o - sz, w, sz), EDGE, al);
            c.fill(ContestHud.rect(o, 0, sz, h), EDGE, al);
            c.fill(ContestHud.rect(w - o - sz, 0, sz, h), EDGE, al);
        }
        if (state == NukeIntercept.AWAY) c.fill(ContestHud.rect(0, 0, w, h), 0xFF2A1E, (float) (.06 + .06 * Math.max(0, Math.sin(now * 2 * Math.PI / .42))));
        c.end();
    }

    /* ---------------- helpers (shared with NukeInterceptCut) ---------------- */

    static double outBack(double x) { return 1 + 2.2 * Math.pow(x - 1, 3) + 1.2 * Math.pow(x - 1, 2); }

    /** mm:ss of a whole number of seconds; --:-- when unknown (< 0). */
    static String clock(double s) {
        if (s < 0) return "--:--";
        long v = (long) Math.ceil(s);
        return String.format(Locale.ROOT, "%02d:%02d", v / 60, v % 60);
    }

    /** An ellipse as n points (the canvas's own circle has 16, too few for the dial). */
    static double[] circle(double cx, double cy, double rx, double ry, int n) {
        double[] p = new double[2 * n];
        for (int k = 0; k < n; k++) { double t = k * Math.PI * 2 / n; p[2 * k] = cx + Math.cos(t) * rx; p[2 * k + 1] = cy + Math.sin(t) * ry; }
        return p;
    }

    /** An open arc from a0 to a1 (radians, clockwise on screen). */
    static double[] arc(double cx, double cy, double r, double a0, double a1, int n) {
        int m = Math.max(2, (int) Math.ceil(n * Math.abs(a1 - a0) / (2 * Math.PI)) + 1);
        double[] p = new double[2 * m];
        for (int k = 0; k < m; k++) { double t = a0 + (a1 - a0) * k / (m - 1); p[2 * k] = cx + Math.cos(t) * r; p[2 * k + 1] = cy + Math.sin(t) * r; }
        return p;
    }

    /** Four corner marks round (cx, cy), half-sizes hx, hy. */
    static void brackets(ThreatCanvas c, double cx, double cy, double hx, double hy, int col, float al) {
        double k = Math.max(2.5, Math.min(hx, hy) * .45);
        for (int q = 0; q < 4; q++) {
            double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1;
            c.stroke(new double[]{cx + sx * hx, cy + sy * (hy - k), cx + sx * hx, cy + sy * hy, cx + sx * (hx - k), cy + sy * hy}, false, .6, col, al);
        }
    }

    /** The radiation trefoil: three 60-degree blades and a hub, turned by rot (radians). */
    static void trefoil(ThreatCanvas c, double x, double y, double r, int col, float al, double rot) {
        for (int b = 0; b < 3; b++) {
            double a0 = Math.toRadians(-90 + b * 120 - 30) + rot;
            double[] p = new double[28];
            for (int i = 0; i <= 6; i++) { double ang = a0 + i / 6.0 * Math.PI / 3; p[2 * i] = x + Math.cos(ang) * r; p[2 * i + 1] = y + Math.sin(ang) * r; }
            for (int i = 6; i >= 0; i--) { double ang = a0 + i / 6.0 * Math.PI / 3; int j = 7 + (6 - i); p[2 * j] = x + Math.cos(ang) * r * .34; p[2 * j + 1] = y + Math.sin(ang) * r * .34; }
            c.fill(p, col, al);
        }
        c.fill(circle(x, y, r * .2, r * .2, 12), col, al);
    }

    /** Rolling digits: characters that changed since the last value slide up and out, the new ones up from below (the wave clock's style). */
    static void rollText(GuiGraphics g, Font font, String key, String str, double x, double y, double size, int col, float al, int align, double track, double now) {
        String cur = ROLL_CUR.get(key);
        if (cur == null) { ROLL_CUR.put(key, str); ROLL_PREV.put(key, str); ROLL_AT.put(key, -9.0); cur = str; }
        if (!cur.equals(str)) { ROLL_PREV.put(key, cur); ROLL_CUR.put(key, str); ROLL_AT.put(key, now); }
        String prev = ROLL_PREV.get(key);
        double p = seg(now - ROLL_AT.get(key), 0, .18), wd = ContestHud.width(font, str, size, track);
        double cx = align == 1 ? x - wd / 2 : align == 2 ? x - wd : x;
        if (p >= 1 || prev.length() != str.length()) { ContestHud.text(g, font, str, cx, y, size, col, al, 0, track); return; }
        g.enableScissor((int) Math.floor(cx - 2), (int) Math.floor(y - 1), (int) Math.ceil(cx + wd + 4), (int) Math.ceil(y + size + 2));
        for (int i = 0; i < str.length(); i++) {
            String ch = str.substring(i, i + 1), o = prev.substring(i, i + 1);
            if (!ch.equals(o)) {
                ContestHud.text(g, font, o, cx, y - size * p, size, col, (float) (al * (1 - p)), 0, 0);
                ContestHud.text(g, font, ch, cx, y + size * (1 - p), size, col, (float) (al * p), 0, 0);
            } else ContestHud.text(g, font, ch, cx, y, size, col, al, 0, 0);
            cx += ContestHud.width(font, ch, size, 0) + track;
        }
        g.disableScissor();
    }
}
