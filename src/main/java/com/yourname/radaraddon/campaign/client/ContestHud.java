package com.yourname.radaraddon.campaign.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Stronghold contest HUD (user 10-23, preview docs/ai/previews/campaign-contest-hud.html; same vector art, glow strokes and
 * pop curves as the kill notice and the threat alerts, contest gold from the stronghold panel):
 * H1 banner "据点 #n 争夺开始 · 第 1 波" slides in, holds 3 s, slides out;
 * H2 wave bar, top centre: five level cells, "第 N 波" and the wave's time left (new level blinks 3 times, an extension makes
 *    the time jump and floats "+5:00"; red in the last 30 s; shrinks after 8 s without change), replacing the stronghold panel;
 * H3 slot panel, top right: air and bomber slots, an aircraft silhouette while an enemy holds the slot, a cooldown ring
 *    while empty; a new slot slides in from the right; folds to one line after 10 s without change;
 * H4 incoming at the screen edge: chevron toward the group, silhouette nose toward the player, name, count and distance;
 *    fighters and helicopters white, bomber formations flashing red, transport helicopters yellow with a chime.
 * Animation only for now: the contest server logic feeds it through the static calls below; /contesthud demo plays a script.
 */
public final class ContestHud {
    private static final int GOLD = 0xFFC94A, GOLD_HOT = 0xFFE08A, INK = 0xF2EEE6, SUB = 0xC4CAD1, RED = 0xFF2E2E, RED_HOT = 0xFF6A5C,
            YEL = 0xFFD25C, YEL_HOT = 0xFFE9A8, PANEL = 0x0B1218;
    private static final String[] INC_NAMES = {"战斗机", "武装直升机", "轰炸机编队", "运输直升机"};
    /** Tandem-rotor transport fuselage (48×30 icon units, nose up). */
    static final String TRANSPORT = "M21.6 4.2 C21.6 2.6 26.4 2.6 26.4 4.2 L26.4 25.8 C26.4 27.4 21.6 27.4 21.6 25.8 Z";
    static final List<ContestSlot> AIR = new ArrayList<>(), BOMB = new ArrayList<>();
    static final List<ContestIncoming> INCOMING = new ArrayList<>();
    /** Pending chime notes: {due s, pitch}. */
    private static final List<double[]> CHIME = new ArrayList<>();
    private static boolean active;
    private static int level;
    private static double openAt = -99, closedAt = -99, levelAt = -99, waveEnd, extendAt = -99, extendBy, lastChange = -99, slotsChange = -99, bannerAt = -99;
    private static String bannerTitle = "", bannerWave = "";

    private ContestHud() {}

    static double now() { return Util.getMillis() / 1000.0; }

    public static boolean active() { return active; }

    /* ---------------- data in (server packets later; /contesthud demo now) ---------------- */

    public static void open(int site, int waveSeconds) {
        double now = now();
        active = true;
        level = 1;
        levelAt = openAt = lastChange = now;
        waveEnd = now + waveSeconds;
        extendAt = -99;
        INCOMING.clear();
        bannerAt = now;
        bannerTitle = "据点 #" + site + "  争夺开始";
        bannerWave = "第 1 波";
    }

    public static void close() {
        if (!active) return;
        active = false;
        closedAt = now();
    }

    /** Level 1-5 and the time left in this wave; a higher level blinks its new cell. */
    public static void setWave(int newLevel, int remainSeconds) {
        double now = now();
        newLevel = Mth.clamp(newLevel, 1, 5);
        if (newLevel > level) levelAt = now;
        level = newLevel;
        waveEnd = now + remainSeconds;
        lastChange = now;
    }

    public static void levelUp(int waveSeconds) { setWave(level + 1, waveSeconds); }

    public static void extend(int seconds) {
        double now = now();
        waveEnd += seconds;
        extendAt = lastChange = now;
        extendBy = seconds;
    }

    public static void clearSlots() { AIR.clear(); BOMB.clear(); slotsChange = now(); }

    public static void addSlot(boolean bomber, int kind, double cooldownS) {
        double now = now();
        ContestSlot s = new ContestSlot(kind, now, cooldownS);
        s.added = now;
        (bomber ? BOMB : AIR).add(s);
        slotsChange = now;
    }

    public static void fillSlot(boolean bomber, int index, int kind) {
        List<ContestSlot> row = bomber ? BOMB : AIR;
        if (index < 0 || index >= row.size()) return;
        ContestSlot s = row.get(index);
        s.kind = kind;
        s.filled = slotsChange = now();
    }

    public static void emptySlot(boolean bomber, int index, double cooldownS) {
        List<ContestSlot> row = bomber ? BOMB : AIR;
        if (index < 0 || index >= row.size()) return;
        ContestSlot s = row.get(index);
        double now = now();
        s.kind = ContestSlot.EMPTY;
        s.cd0 = now;
        s.cd1 = now + cooldownS;
        slotsChange = now;
    }

    /** A group heading in: world position and ground velocity (m, m/s), shown for lifeS unless refreshed. */
    public static void incoming(int kind, int count, double x, double z, double vx, double vz, double lifeS) {
        double now = now();
        for (ContestIncoming i : INCOMING) {
            if (i.kind == kind && now < i.until) { i.count = count; i.set(x, z, vx, vz, now, lifeS); return; }
        }
        INCOMING.removeIf(i -> i.kind == kind);
        INCOMING.add(new ContestIncoming(kind, count, x, z, vx, vz, now, lifeS));
        if (kind == ContestIncoming.TRANSPORT) {
            for (int k = 0; k < 4; k++) CHIME.add(new double[]{now + .16 * k, k % 2 == 0 ? 1.0 : 1.335});
        }
    }

    public static void clear() {
        active = false;
        closedAt = bannerAt = -99;
        AIR.clear(); BOMB.clear(); INCOMING.clear(); CHIME.clear();
    }

    /** Client tick: the transport chime plays even with the HUD hidden. */
    static void tick() {
        if (CHIME.isEmpty()) return;
        double now = now();
        for (Iterator<double[]> it = CHIME.iterator(); it.hasNext(); ) {
            double[] n = it.next();
            if (now < n[0]) continue;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), (float) n[1], .55f));
            it.remove();
        }
    }

    /* ---------------- drawing ---------------- */

    /** Overlay layer (campaign_contest), between the stronghold panel and the kill notice. */
    public static void render(GuiGraphics g, int w, int h) {
        double now = now();
        if (!active && now - closedAt > .5 && INCOMING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        Font font = mc.font;
        int bottom = 0;
        bottom = Math.max(bottom, wave(g, font, now, w, minPx));
        slots(g, font, now, w, minPx);
        incoming(g, font, mc, now, w, h, minPx);
        bottom = Math.max(bottom, banner(g, font, now, w, minPx));
        if (bottom > 0) CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom);   // the kill notice stacks below
    }

    /** H1: returns its bottom edge while shown. */
    private static int banner(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - bannerAt;
        if (t < 0 || t > 3.75) return 0;
        double tw = font.width(bannerTitle) * 11 / 8.0, pw = font.width(bannerWave) + 10, W = 54 + tw + 8 + pw + 18, H = 26, y = 40;
        double inP = outCubic(seg(t, 0, .38)), outP = Math.pow(seg(t, 3.35, 3.72), 2);
        double x = w / 2.0 - W / 2 - 180 * (1 - inP) + 200 * outP;
        float al = (float) Math.min(seg(t, 0, .15), 1 - seg(t, 3.4, 3.72));
        if (al <= .01f) return 0;
        double wp = ease(seg(t, .25, .6)), tx = x + 42, pp = seg(t, .6, .82), ph = 13, px = tx + tw + 8, py = y + (H - ph) / 2;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        for (int i = 0; i < 3; i++) c.line(x - 40 - i * 14, y + 7 + i * 6, x - 4 - i * 6, y + 7 + i * 6, .6, GOLD, (float) (.7 * (1 - inP)));   // speed streaks
        double[] band = {x + 10, y, x + W, y, x + W - 10, y + H, x, y + H};
        c.fill(band, PANEL, .8f);
        double rail = ease(seg(t, .2, .6));
        c.line(x + 10, y, x + 10 + (W - 10) * rail, y, .7, GOLD, 1f);
        c.line(x + W - 10, y + H, x + W - 10 - (W - 10) * rail, y + H, .7, GOLD, 1f);
        double dcx = x + 25, dcy = y + H / 2, ep = popScale(seg(t, .3, .55));
        c.push();
        c.translate(dcx, dcy); c.scale(ep);
        double[] dia = {0, -7, 7, 0, 0, 7, -7, 0};
        c.fill(dia, GOLD, .25f);
        c.stroke(dia, true, .9, GOLD, 1f);
        c.fill(new double[]{0, -3, 3, 0, 0, 3, -3, 0}, GOLD_HOT, 1f);
        c.pop();
        double rb = seg(t, .38, .9);
        if (rb > 0 && rb < 1) { c.ink = GOLD; c.ring(dcx, dcy, 5 + 16 * rb, .6, (float) (1 - rb)); }
        if (wp > 0 && wp < 1) c.line(tx + tw * wp, y + 4, tx + tw * wp, y + H - 4, .8, 0xFFFFFF, 1f);   // wipe edge
        if (pp > 0) {
            double s = popScale(pp);
            c.push(); c.alpha = al * (float) popAlpha(pp);
            c.translate(px + pw / 2, py + ph / 2); c.scale(s); c.translate(-px - pw / 2, -py - ph / 2);
            double[] pill = {px + 3, py, px + pw, py, px + pw - 3, py + ph, px, py + ph};
            c.fill(pill, GOLD, .22f);
            c.stroke(pill, true, .6, GOLD, 1f);
            c.pop();
        }
        double fl = 1 - seg(t, .38, .62);
        if (t > .36 && fl > 0) c.fill(band, 0xFFFFFF, (float) (.3 * fl));   // arrival flash
        c.end();
        if (wp > 0) {
            g.enableScissor((int) Math.floor(tx - 2), (int) Math.floor(y), (int) Math.ceil(tx + 1 + tw * wp), (int) Math.ceil(y + H));
            text(g, font, bannerTitle, tx, y + 6.5, 11, INK, al, 0);
            g.disableScissor();
        }
        if (pp > 0) {
            float s = (float) popScale(pp);
            g.pose().pushPose();
            g.pose().translate((float) (px + pw / 2), (float) (py + ph / 2), 0); g.pose().scale(s, s, 1); g.pose().translate((float) -(px + pw / 2), (float) -(py + ph / 2), 0);
            text(g, font, bannerWave, px + 5, py + 2.3, 8, GOLD_HOT, al * (float) popAlpha(pp), 0);
            g.pose().popPose();
        }
        return (int) Math.ceil(y + H);
    }

    /** H2: returns its bottom edge while shown. */
    private static int wave(GuiGraphics g, Font font, double now, int w, float minPx) {
        double shown = active ? seg(now - openAt, .1, .4) : 1 - seg(now - closedAt, 0, .4);
        if (shown <= 0) return 0;
        double compact = ease(seg(now - lastChange, 8, 8.6));
        float sc = (float) (lerp(1, .8, compact) * (active ? popScale(shown) : 1));
        float al = (float) (lerp(1, .62, compact) * popAlpha(shown));
        float W = 150, H = 17, y = 5;
        g.pose().pushPose();
        g.pose().translate(w / 2f, y, 0); g.pose().scale(sc, sc, 1); g.pose().translate(-W / 2, 0, 0);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / Math.max(.1f, sc));
        c.begin();
        c.alpha = al;
        double[] bg = round(0, 0, W, H, 3);
        c.fill(bg, PANEL, .55f);
        c.stroke(bg, true, .5, GOLD, .25f);
        double bt = now - levelAt;
        for (int i = 0; i < 5; i++) {
            double cx = 7 + i * 12.5, cy = 5.5;
            double[] cell = {cx + 2.5, cy, cx + 10, cy, cx + 7.5, cy + 6, cx, cy + 6};
            boolean lit = i < level;
            if (i == level - 1 && level > 1 && bt < .9) lit = ((int) Math.floor(bt / .15)) % 2 == 0;   // new level: blinks 3 times
            if (lit) { c.fill(cell, GOLD, .9f); c.stroke(cell, true, .5, GOLD_HOT, 1f); }
            else { c.fill(cell, GOLD, .06f); c.stroke(cell, true, .45, GOLD, .4f); }
            double rb = seg(bt, 0, .6);
            if (i == level - 1 && level > 1 && rb > 0 && rb < 1) { c.ink = GOLD_HOT; c.ring(cx + 5, cy + 3, 3 + 12 * rb, .5, (float) (1 - rb)); }
        }
        c.end();
        text(g, font, "第 " + Math.max(1, level) + " 波", 72, 4.2, 8, INK, al, 0);
        double remain = Math.max(0, waveEnd - now), et = now - extendAt;
        boolean late = remain < 30;
        float ts = (float) (et < .35 ? 1.45 - .45 * outCubic(seg(et, 0, .35)) : 1);
        int col = et < .6 ? GOLD_HOT : late ? RED_HOT : INK;
        float ta = al * (float) (late && et >= .6 ? .7 + .3 * Math.cos(now * 2 * Math.PI) : 1);
        g.pose().pushPose();
        g.pose().translate(W - 8, 8.2f, 0); g.pose().scale(ts, ts, 1); g.pose().translate(-(W - 8), -8.2f, 0);
        text(g, font, clock(remain), W - 8, 4.2, 8, col, ta, 2);
        g.pose().popPose();
        double fp = seg(et, 0, 1.6);
        if (fp > 0 && fp < 1) text(g, font, "+" + clock(extendBy), W + 4, 4.2 - 9 * ease(fp), 8, GOLD_HOT, al * (float) (1 - seg(fp, .6, 1)), 0);
        g.pose().popPose();
        return (int) Math.ceil(y + H * sc);
    }

    /** H3. */
    private static void slots(GuiGraphics g, Font font, double now, int w, float minPx) {
        double shown = active ? seg(now - openAt, .3, .6) : 1 - seg(now - closedAt, 0, .4);
        if (shown <= 0 || AIR.isEmpty() && BOMB.isEmpty()) return;
        double fold = ease(seg(now - slotsChange, 10, 10.5));
        double TW = 20, TH = 17, GAP = 3, LW = 30;
        int n = Math.max(AIR.size(), BOMB.size());
        String sum = "空中 " + filled(AIR) + "/" + AIR.size() + " · 轰炸机 " + filled(BOMB) + "/" + BOMB.size();
        double W = lerp(8 + LW + n * (TW + GAP) + 3, font.width(sum) * 7.5 / 8 + 16, fold), H = lerp(6 + 2 * (TH + 4) + 2, 15, fold);
        double x = w - 8 - W, y = 6;
        float al = (float) popAlpha(shown), fa = al * (float) (1 - fold);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        double[] bg = round(x, y, W, H, 3);
        c.fill(bg, PANEL, .55f);
        c.stroke(bg, true, .5, GOLD, .25f);
        c.end();
        if (fold > .02) text(g, font, sum, x + 8, y + 4, 7.5, INK, al * (float) fold, 0);
        if (fa <= .02f) return;
        g.enableScissor((int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(x + W), (int) Math.ceil(y + H));
        c.begin();
        for (int r = 0; r < 2; r++) {
            List<ContestSlot> row = r == 0 ? AIR : BOMB;
            for (int i = 0; i < row.size(); i++) tile(c, row.get(i), x + 8 + LW + i * (TW + GAP), y + 6 + r * (TH + 4), TW, TH, fa, r == 1, now);
        }
        c.end();
        for (int r = 0; r < 2; r++) {
            List<ContestSlot> row = r == 0 ? AIR : BOMB;
            double ry = y + 6 + r * (TH + 4);
            text(g, font, r == 0 ? "空中" : "轰炸机", x + 7, ry + 4.5, 7.5, r == 0 ? SUB : RED_HOT, fa, 0);
            for (int i = 0; i < row.size(); i++) tileText(g, font, row.get(i), x + 8 + LW + i * (TW + GAP), ry, TW, TH, fa, now);
        }
        g.disableScissor();
    }

    private static int filled(List<ContestSlot> row) { int k = 0; for (ContestSlot s : row) if (s.kind != ContestSlot.EMPTY) k++; return k; }

    private static double slide(ContestSlot s, double now) { double at = now - s.added; return at >= 0 && at < .45 ? 18 * (1 - outCubic(seg(at, 0, .45))) : 0; }

    private static float tileAlpha(ContestSlot s, double now, float al) { double at = now - s.added; return al * (float) (at >= 0 && at < .45 ? popAlpha(seg(at, 0, .3)) : 1); }

    private static void tile(ThreatCanvas c, ContestSlot s, double x, double y, double w, double h, float al, boolean bomberRow, double now) {
        double at = now - s.added;
        c.push();
        c.alpha = tileAlpha(s, now, al);
        c.translate(slide(s, now), 0);
        double[] fr = {x, y, x + w, y, x + w, y + h, x, y + h};
        c.fill(fr, 0xFFFFFF, .04f);
        c.stroke(fr, true, .45, SUB, .45f);
        if (at >= 0 && at < .9) c.stroke(fr, true, .8, GOLD_HOT, (float) (1 - seg(at, .2, .9)));   // new slot: gold edge flash
        double cx = x + w / 2, cy = y + h / 2;
        if (s.kind != ContestSlot.EMPTY) {
            double ft = now - s.filled, ps = ft < .3 ? popScale(seg(ft, 0, .3)) : 1;
            c.push();
            c.translate(cx, cy); c.scale(ps * 15 / 48.0); c.translate(-24, -15);
            c.ink = bomberRow ? RED_HOT : INK;
            icon(c, s.kind, now);
            c.pop();
        } else {
            c.ink = GOLD;
            c.ring(cx, cy, 5.2, .5, .25f);
            double p = s.cd1 > s.cd0 ? seg(now, s.cd0, s.cd1) : 1;
            if (p < 1) c.stroke(arc(cx, cy, 5.2, -90, -90 + 360 * p), false, .8, GOLD, 1f);
        }
        c.pop();
    }

    private static void tileText(GuiGraphics g, Font font, ContestSlot s, double x, double y, double w, double h, float al, double now) {
        if (s.kind != ContestSlot.EMPTY) return;
        double cx = x + w / 2 + slide(s, now), cy = y + h / 2, left = s.cd1 - now;
        float a = tileAlpha(s, now, al);
        if (left > 0) text(g, font, String.valueOf((int) Math.ceil(left)), cx, cy - 3, 6, GOLD_HOT, a, 1);
        else text(g, font, "—", cx, cy - 3.5, 7, SUB, a * .6f, 1);
    }

    /** H4. */
    private static void incoming(GuiGraphics g, Font font, Minecraft mc, double now, int w, int h, float minPx) {
        INCOMING.removeIf(i -> now >= i.until + .45);
        if (INCOMING.isEmpty()) return;
        double cx = w / 2.0, cy = h / 2.0, L = 40, R = w - 40, T = Math.min(74, cy - 12), B = Math.max(h - 52, cy + 12);   // clear of the top HUD and the hotbar
        double px = mc.player.getX(), pz = mc.player.getZ();
        float yaw = mc.player.getYRot();
        for (ContestIncoming inc : INCOMING) {
            double t = now - inc.start, out = seg(now, inc.until, inc.until + .45);
            double dx = inc.xAt(now) - px, dz = inc.zAt(now) - pz, dist = Math.hypot(dx, dz);
            double phiDeg = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)) - yaw), phi = Math.toRadians(phiDeg);
            double sx = Math.sin(phi), sy = -Math.cos(phi);
            double kx = sx > 1e-6 ? (R - cx) / sx : sx < -1e-6 ? (L - cx) / sx : Double.MAX_VALUE;
            double ky = sy > 1e-6 ? (B - cy) / sy : sy < -1e-6 ? (T - cy) / sy : Double.MAX_VALUE;
            double k = Math.min(kx, ky), ex = cx + sx * k, ey = cy + sy * k;
            boolean red = inc.kind == ContestIncoming.BOMBER, yel = inc.kind == ContestIncoming.TRANSPORT;
            int col = red ? RED : yel ? YEL : INK, hot = red ? RED_HOT : yel ? YEL_HOT : 0xFFFFFF;
            double flash = red && ((int) Math.floor(t * 6)) % 2 == 1 ? .55 : 1, pin = seg(t, 0, .22), s = popScale(pin);
            float al = (float) (popAlpha(pin) * (1 - out) * flash);
            if (al <= .02f) continue;
            String name = INC_NAMES[inc.kind] + (inc.count > 1 ? " ×" + inc.count : "");
            String d = dist >= 1000 ? String.format(Locale.ROOT, "%.1f km", dist / 1000) : Math.round(dist) + " m";
            double ix = -sx * 24, iy = -sy * 24, ly = iy + (sy > .5 ? -32 : 13);
            double lw = Math.max(font.width(name) * 7.5 / 8, font.width(d) * 6.5 / 8) + 8;
            ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
            c.begin();
            double rb = seg(t, .1, .7);
            if (rb > 0 && rb < 1) { c.alpha = (float) (1 - out); c.ink = hot; c.ring(ex, ey, 3 + 22 * rb, .6, (float) (1 - rb)); }   // arrival burst
            c.alpha = al;
            c.ink = col;
            c.push();
            c.translate(ex, ey); c.scale(s);
            c.push();
            c.rotate(phiDeg);
            double[] ch = {0, -9, 7, -1, 3.2, -1, 0, -4.6, -3.2, -1, -7, -1};   // chevron pointing out toward the group
            c.fill(ch, col, .35f);
            c.stroke(ch, true, .8, col, 1f);
            c.pop();
            c.push();
            c.translate(ix, iy); c.rotate(phiDeg + 180); c.scale(22 / 48.0); c.translate(-24, -15);   // nose toward the player
            icon(c, inc.kind, now);
            c.pop();
            double[] plate = round(ix - lw / 2, ly - 1.5, lw, 19, 2.5);
            c.fill(plate, PANEL, (float) (.55 / Math.max(.3, flash)));
            c.stroke(plate, true, .45, col, .35f);
            c.pop();
            c.end();
            g.pose().pushPose();
            g.pose().translate((float) ex, (float) ey, 0); g.pose().scale((float) s, (float) s, 1);
            text(g, font, name, ix, ly, 7.5, red ? RED_HOT : col, al, 1);
            text(g, font, d, ix, ly + 9, 6.5, red ? RED_HOT : SUB, al, 1);
            g.pose().popPose();
        }
    }

    /** Icons in 48×30 units, nose up: 0 jet, 1 attack helicopter, 2 bomber, 3 transport helicopter (yellow special). */
    static void icon(ThreatCanvas c, int kind, double t) {
        switch (kind) {
            case 0 -> c.sil(ThreatIcons.JET);
            case 2 -> c.sil(ThreatIcons.BOMBER);
            case 1 -> {
                c.rectSil(23.35, 18.4, 1.3, 8.8, false);
                c.rectSil(16.4, 11.4, 15.2, 1.8, false);
                c.sil(ThreatIcons.HELI);
                c.ring(24, 11, 12, .35, .3f);
                c.push(); c.translate(24, 11); c.rotate(Math.toDegrees(t * 25) % 360);
                for (int i = 0; i < 4; i++) { c.rotate(90); c.line(0, 0, 12, 0, .7, .75f); }
                c.pop();
            }
            default -> {
                c.sil(TRANSPORT);
                for (int r = 0; r < 2; r++) {
                    double cy = r == 0 ? 7 : 23;
                    c.ring(24, cy, 10, .35, .35f);
                    c.push(); c.translate(24, cy); c.rotate(Math.toDegrees((r == 0 ? 1 : -1) * t * 22) % 360);
                    for (int i = 0; i < 3; i++) { c.rotate(120); c.line(0, 0, 10, 0, .7, .8f); }
                    c.pop();
                }
                c.line(19.6, 15, 28.4, 15, .5, .8f);
            }
        }
    }

    /* ---------------- helpers ---------------- */

    private static double outCubic(double x) { return 1 - Math.pow(1 - x, 3); }
    private static double popScale(double p) { return p < .55 ? .6 + .48 * p / .55 : 1.08 - .08 * (p - .55) / .45; }
    private static double popAlpha(double p) { return p < .55 ? p / .55 : p < .75 ? 1 - .45 * (p - .55) / .2 : .55 + .45 * (p - .75) / .25; }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** Rectangle with chamfered corners (reads as rounded at HUD size). */
    private static double[] round(double x, double y, double w, double h, double r) {
        return new double[]{x + r, y, x + w - r, y, x + w, y + r, x + w, y + h - r, x + w - r, y + h, x + r, y + h, x, y + h - r, x, y + r};
    }

    /** Open polyline along a circle, degrees clockwise from +x (SVG sense). */
    private static double[] arc(double cx, double cy, double r, double fromDeg, double toDeg) {
        int n = Math.max(2, (int) Math.ceil(Math.abs(toDeg - fromDeg) / 15) + 1);
        double[] p = new double[2 * n];
        for (int k = 0; k < n; k++) {
            double a = Math.toRadians(fromDeg + (toDeg - fromDeg) * k / (n - 1));
            p[2 * k] = cx + Math.cos(a) * r;
            p[2 * k + 1] = cy + Math.sin(a) * r;
        }
        return p;
    }

    private static String clock(double seconds) {
        long s = (long) Math.ceil(Math.max(0, seconds));
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Text at a preview pixel size (8 = Minecraft's own size); align 0 left, 1 centre, 2 right. */
    private static void text(GuiGraphics g, Font font, String s, double x, double y, double size, int rgb, float al, int align) {
        int a = (int) (Math.min(1, al) * 255);
        if (a < 8) return;   // the font turns alpha < 4 opaque
        float sc = (float) (size / 8.0);
        double wpx = font.width(s) * sc, ox = align == 1 ? -wpx / 2 : align == 2 ? -wpx : 0;
        g.pose().pushPose();
        g.pose().translate((float) (x + ox), (float) y, 0);
        g.pose().scale(sc, sc, 1);
        g.drawString(font, s, 0, 0, (a << 24) | rgb, true);
        g.pose().popPose();
    }
}
