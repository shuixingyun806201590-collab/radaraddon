package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.EoWeapons;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.eo.OpticalTargetKind;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Targeting-pod display in the War Thunder / real TGP manner: white symbols with a dark outline over the
 * grey image, a full-screen crosshair with an open centre, a track gate that sits on the target, and short
 * codes instead of sentences. Secondary panels (RWR, ESM, stores, in-flight list) only in the full display.
 */
public final class EoTgpHud {
    static final int SYM = 0xFFF2F2F2;
    static final int SYM_DIM = 0xB0F2F2F2;
    static final int SHADOW = 0xB4000000;
    static final int CAUTION = 0xFFFFC14D;
    static final int LASE = 0xFFFF5A4A;

    private static boolean full;
    private static long enteredNanos;
    private static long laserOnNanos;
    private static boolean laserWasOn;

    private EoTgpHud() {}

    public static boolean full() { return full; }
    public static void setFull(boolean value) { full = value; }
    public static void toggleDeclutter() { full = !full; }
    public static void noteEnter() {
        enteredNanos = System.nanoTime();
        laserOnNanos = 0L;
        laserWasOn = false;
    }

    public static int sightHalf(int w, int h) {
        return OpticalSightHud.half(Math.min(w/2 - 6, Math.max(40,h/2 - 54)),
                EoCameraMath.screenGain(EoCameraMath.POD_FOV[0],LaserPodClientController.getLastFovDeg()),
                LaserPodClientController.isRackView());
    }

    public static void draw(GuiGraphics g, int w, int h) {
        draw(g, w, h, false, null, null);
    }

    public static void drawWingman(GuiGraphics g, int w, int h, String modeLabel, String hint) {
        draw(g, w, h, true, modeLabel, hint);
    }

    private static void draw(GuiGraphics g, int w, int h, boolean wingman, String modeLabel, String hint) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        long now = System.nanoTime();
        EoTgpLayout L = EoTgpLayout.of(w, h);
        EoStatePacket s = EoClientSession.state();
        boolean fresh = EoClientSession.observationFresh();
        int cx = L.cx, cy = L.cy;

        Vec3 track = s == null ? null : EoTrackFollow.point(mc, s, fresh, mc.getFrameTime());
        boolean worldPoint = s != null && s.target != null && s.target.kind() == OpticalTargetKind.WORLD_POINT;
        String trackState = s == null ? null : (fresh ? s.trackState : (s.target == null ? "SEARCHING" : "MEMORY"));
        String code = EoTgpText.track(trackState, worldPoint);
        boolean tracking = "PT".equals(code) || "AREA".equals(code);

        List<LaserPodRackEntry> slots = LaserPodClientController.getRackSlots();
        int index = LaserPodClientController.getSelectedRack();
        LaserPodRackEntry rack = slots != null && index >= 0 && index < slots.size() ? slots.get(index) : null;
        boolean ballistic = rack != null && rack.loaded() &&
                (com.yourname.radaraddon.bombsight.NordenRackGeometry.freeFall(rack.kind())
                        || LaserPodRackScan.isRocketKind(rack.kind()));
        int half = sightHalf(w, h);
        box(g,cx-half,cy-half,cx+half,cy+half,SYM);
        crosshair(g, L, tracking ? 26 : 16);
        if (!ballistic) gate(g, font, mc, s, track, code, w, h, now);
        if (!wingman) com.yourname.radaraddon.client.hmd.CcipHud.optical(g,mc,rack,tracking ? track : null);
        OpticalSightHud.laser(g,mc,cx,cy+half-12);
        gpsMark(g, font, mc, s, w, h);
        status(g, font, L, s, code, now);
        heading(g, font, cx, L.headingY, L.headingHalf, LaserPodClientController.getLookYaw());
        fovSteps(g, L.fovX, L.fovY);
        bottom(g, font, L, track, ballistic);
        gimbal(g, font, L);
        String fb = LaserPodClientController.getFeedback();
        if (fb != null && !fb.isEmpty()) centered(g, font, fb.replaceAll("§.", ""), cx, L.feedbackY, SYM);
        if (wingman) {
            drawWingmanChrome(g, font, L, modeLabel, hint);
        } else if (EoTgpText.showHints(enteredNanos, now, full)) {
            hints(g, font, L);
        }
    }

    private static void drawWingmanChrome(GuiGraphics g, Font font, EoTgpLayout L, String modeLabel, String hint) {
        if (modeLabel != null && !modeLabel.isEmpty()) {
            text(g, font, "C  " + modeLabel, L.wingmanModeX, L.wingmanModeY, SYM);
        }
        if (hint != null && !hint.isEmpty()) text(g, font, hint, L.statusX, L.hintY0, SYM_DIM);
    }

    // ---- primitives: 1 px lines with a 1 px dark outline so they read on white-hot and black-hot ----

    static void hLine(GuiGraphics g, int x0, int x1, int y, int c) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        g.fill(x0 - 1, y - 1, x1 + 2, y + 2, SHADOW);
        g.fill(x0, y, x1 + 1, y + 1, c);
    }

    static void vLine(GuiGraphics g, int x, int y0, int y1, int c) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        g.fill(x - 1, y0 - 1, x + 2, y1 + 2, SHADOW);
        g.fill(x, y0, x + 1, y1 + 1, c);
    }

    static void brackets(GuiGraphics g, int x, int y, int half, int len, int c) {
        int l = Math.min(len, half);
        int x0 = x - half, x1 = x + half, y0 = y - half, y1 = y + half;
        hLine(g, x0, x0 + l, y0, c); vLine(g, x0, y0, y0 + l, c);
        hLine(g, x1 - l, x1, y0, c); vLine(g, x1, y0, y0 + l, c);
        hLine(g, x0, x0 + l, y1, c); vLine(g, x0, y1 - l, y1, c);
        hLine(g, x1 - l, x1, y1, c); vLine(g, x1, y1 - l, y1, c);
    }

    static void dashedBox(GuiGraphics g, int x, int y, int half, int c) {
        int dash = 4;
        for (int i = -half; i <= half; i += dash * 2) {
            int e = Math.min(half, i + dash);
            hLine(g, x + i, x + e, y - half, c); hLine(g, x + i, x + e, y + half, c);
            vLine(g, x - half, y + i, y + e, c); vLine(g, x + half, y + i, y + e, c);
        }
    }

    /** Text with a full dark outline: a drop shadow alone vanishes on a bright black-hot picture. */
    static void text(GuiGraphics g, Font font, String s, int x, int y, int c) {
        if (s == null || s.isEmpty()) return;
        int o = SHADOW;
        g.drawString(font, s, x - 1, y, o, false);
        g.drawString(font, s, x + 1, y, o, false);
        g.drawString(font, s, x, y - 1, o, false);
        g.drawString(font, s, x, y + 1, o, false);
        g.drawString(font, s, x, y, c, false);
    }

    static void centered(GuiGraphics g, Font font, String s, int cx, int y, int c) {
        if (s != null && !s.isEmpty()) text(g, font, s, cx - font.width(s) / 2, y, c);
    }

    /** 1 px stroke with a 0x8C000000 outline, for the SKR tile cross on a bright picture. */
    static void tileH(GuiGraphics g, int x0, int x1, int y, int c) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        g.fill(x0 - 1, y - 1, x1 + 2, y + 2, 0x8C000000);
        g.fill(x0, y, x1 + 1, y + 1, c);
    }

    static void tileV(GuiGraphics g, int x, int y0, int y1, int c) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        g.fill(x - 1, y0 - 1, x + 2, y1 + 2, 0x8C000000);
        g.fill(x, y0, x + 1, y1 + 1, c);
    }

    static void box(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        hLine(g, x0, x1, y0, c);
        hLine(g, x0, x1, y1, c);
        vLine(g, x0, y0, y1, c);
        vLine(g, x1, y0, y1, c);
    }

    /** Dashed rectangle, 3 px on / 2 px off. */
    static void dashedRect(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        dashH(g, x0, x1, y0, c);
        dashH(g, x0, x1, y1, c);
        dashV(g, x0, y0, y1, c);
        dashV(g, x1, y0, y1, c);
    }

    private static void dashH(GuiGraphics g, int x0, int x1, int y, int c) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        boolean on = true;
        for (int x = x0; x <= x1; ) {
            int run = on ? 3 : 2;
            int e = Math.min(x1, x + run - 1);
            if (on) hLine(g, x, e, y, c);
            x = e + 1;
            on = !on;
        }
    }

    private static void dashV(GuiGraphics g, int x, int y0, int y1, int c) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        boolean on = true;
        for (int y = y0; y <= y1; ) {
            int run = on ? 3 : 2;
            int e = Math.min(y1, y + run - 1);
            if (on) vLine(g, x, y, e, c);
            y = e + 1;
            on = !on;
        }
    }

    static void invertText(GuiGraphics g, Font font, String s, int x, int y) {
        if (s == null || s.isEmpty()) return;
        int w = font.width(s);
        g.fill(x - 1, y - 1, x + w + 1, y + font.lineHeight, SYM);
        g.drawString(font, s, x, y, 0xFF111111, false);
    }

    static void cautionBadge(GuiGraphics g, Font font, String s, int x, int y) {
        if (s == null || s.isEmpty()) return;
        int w = font.width(s);
        g.fill(x - 1, y - 1, x + w + 1, y + font.lineHeight, CAUTION);
        g.drawString(font, s, x, y, 0xFF111111, false);
    }

    // ---- elements ----

    /** Full-screen thin cross with an open centre and evenly spaced stadia ticks. */
    private static void crosshair(GuiGraphics g, EoTgpLayout L, int gap) {
        int cx = L.cx, cy = L.cy, w = L.w, h = L.h;
        hLine(g, 0, cx - gap, cy, SYM_DIM);
        hLine(g, cx + gap, w - 1, cy, SYM_DIM);
        vLine(g, cx, L.crossTop, cy - gap, SYM_DIM);
        vLine(g, cx, cy + gap, L.crossBottom, SYM_DIM);
        int step = Math.max(24, Math.min(w, h) / 10);
        for (int i = 1; i <= 4; i++) {
            int dx = gap + step * i, dy = gap + step * i;
            vLine(g, cx - dx, cy - 3, cy + 3, SYM_DIM); vLine(g, cx + dx, cy - 3, cy + 3, SYM_DIM);
            if (cy - dy > L.crossTop) hLine(g, cx - 3, cx + 3, cy - dy, SYM_DIM);
            if (cy + dy < L.crossBottom) hLine(g, cx - 3, cx + 3, cy + dy, SYM_DIM);
        }
        g.fill(cx, cy, cx + 1, cy + 1, SYM);
    }

    /** Designated GPS point: an open diamond with a small "GPS" tag, the usual pod symbol for a stored coordinate. */
    private static void gpsMark(GuiGraphics g, Font font, Minecraft mc, EoStatePacket s, int w, int h) {
        if (s == null || s.gps == null) return;
        int[] p = HudWorldProjector.projectOnScreen(mc, s.gps, w, h);
        if (p == null) return;
        int r = 6;
        for (int i = 0; i <= r; i++) {
            dot(g, p[0] - r + i, p[1] - i);
            dot(g, p[0] + r - i, p[1] - i);
            dot(g, p[0] - r + i, p[1] + i);
            dot(g, p[0] + r - i, p[1] + i);
        }
        text(g, font, "GPS", p[0] + r + 3, p[1] - 4, SYM_DIM);
    }

    static void dot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 2, y + 2, SHADOW);
        g.fill(x, y, x + 1, y + 1, SYM);
    }

    private static void gate(GuiGraphics g, Font font, Minecraft mc, EoStatePacket s, Vec3 track, String code,
                             int w, int h, long now) {
        if (s == null || track == null || "SRCH".equals(code) || "----".equals(code)) return;
        int[] p = HudWorldProjector.projectOnScreen(mc, track, w, h);
        if (p == null) return;
        Vec3 tip = LaserPodClientController.getTipPos();
        double range = tip == null ? -1 : tip.distanceTo(track);
        double fov = LaserPodClientController.getLastFovDeg();
        int half = EoCameraMath.gateHalfPixels(EoTrackFollow.radius(mc, s), range, fov > 0 ? fov : 20.0, h);
        switch (code) {
            case "PT" -> brackets(g, p[0], p[1], half, Math.max(5, half / 2), SYM);
            case "AREA" -> {
                int a = 14;
                brackets(g, p[0], p[1], a, a, SYM);
                hLine(g, p[0] - 4, p[0] + 4, p[1], SYM);
                vLine(g, p[0], p[1] - 4, p[1] + 4, SYM);
            }
            case "ACQ" -> dashedBox(g, p[0], p[1], (int) Math.round(half * EoTgpText.acquireScale(now)), SYM);
            case "MEM" -> { if (EoTgpText.blink(now, 2.0)) dashedBox(g, p[0], p[1], half, CAUTION); }
            default -> { if (EoTgpText.blink(now, 3.0)) centered(g, font, "LOST", p[0], p[1] - 4, CAUTION); }
        }
        if (!"LOST".equals(code)) centered(g, font, code, p[0], p[1] - half - 11, "MEM".equals(code) ? CAUTION : SYM);
        String weapon = s.weaponState == null ? "" : s.weaponState;
        if (("PT".equals(code) || "AREA".equals(code)) && weapon.contains("可发射"))
            centered(g, font, weapon.contains("待捕获") ? "RDY  SKR WAIT" : "RDY", p[0], p[1] + half + 4, SYM);
        if (s.laser && EoTgpText.blink(now, 4.0)) centered(g, font, "L", p[0] + half + 7, p[1] - 4, LASE);
    }

    private static int laserSeconds(boolean on, long now) {
        if (!on) {
            laserWasOn = false;
            laserOnNanos = 0L;
            return 0;
        }
        if (!laserWasOn) {
            laserOnNanos = now;
            laserWasOn = true;
        }
        return EoTgpText.laserElapsedSeconds(laserOnNanos, now);
    }

    private static void status(GuiGraphics g, Font font, EoTgpLayout L, EoStatePacket s, String code, long now) {
        int x = L.statusX, y = L.statusY;
        boolean thermal = LaserPodClientController.isFlirMode();
        double fov = LaserPodClientController.getLastFovDeg();
        text(g, font, EoTgpText.channel(thermal, LaserPodFlirEffects.isBlackHot()), x, y, SYM);
        text(g, font, EoTgpText.fov(LaserPodClientController.getZoomLevel(), fov) + "  "
                + EoTgpText.magnification(fov), x, y + 10, SYM);
        text(g, font, code, x, y + 20, "MEM".equals(code) || "LOST".equals(code) ? CAUTION : SYM);
        int ly = y + 30;
        if (s != null) {
            String laser = EoTgpText.laserLine(s.laserCode, s.laser, laserSeconds(s.laser, now));
            if(s.laserEnabled)laser+=s.laserHold!=null?(s.laser?"  HOLD":"  HOLD / WAIT"):s.laser?"":"  READY";
            text(g, font, laser, x, ly, s.laser ? LASE : s.laserEnabled ? CAUTION : SYM_DIM);
            ly += 10;
        } else {
            laserSeconds(false, now);
        }
        if (s != null && s.gps != null) {
            Vec3 tip = LaserPodClientController.getTipPos();
            String r = tip == null ? "" : "  " + EoTgpText.range(tip.distanceTo(s.gps));
            text(g, font, "GPS SET" + r, x, ly, SYM);
            ly += 10;
        }
        // Same line either way: STB holds the sight on the ground/hull point, BODY follows the airframe.
        boolean stb = LaserPodClientController.isStabEnabled();
        text(g, font, stb ? "STB" : "BODY", x, ly, stb ? SYM_DIM : CAUTION); ly += 10;
        if (s == null) text(g, font, "连接中", x, ly, CAUTION);
        // Also while capturing / searching: a press that is still loading far terrain or that failed must say so.
        else if (s.reason != null && !s.reason.isEmpty()
                && ("LOST".equals(code) || "MEM".equals(code) || "ACQ".equals(code) || "SRCH".equals(code)))
            text(g, font, s.reason, x, ly, CAUTION);
    }

    /** Compact heading tape: 10-degree ticks, numbers every 30, caret on the line of sight. */
    private static void heading(GuiGraphics g, Font font, int cx, int y, int half, float yawMc) {
        float hdg = Mth.wrapDegrees(yawMc + 180f);
        if (hdg < 0f) hdg += 360f;
        float pxPerDeg = half / 45f;
        int first = (int) Math.floor((hdg - 45) / 10f) * 10;
        for (int d = first; d <= hdg + 45; d += 10) {
            int x = cx + Math.round((d - hdg) * pxPerDeg);
            if (x < cx - half || x > cx + half) continue;
            int wrap = Math.floorMod(d, 360);
            vLine(g, x, y + (wrap % 30 == 0 ? 6 : 9), y + 12, SYM_DIM);
            if (wrap % 30 == 0) centered(g, font, String.format(Locale.ROOT, "%02d", wrap / 10), x, y - 3, SYM_DIM);
        }
        vLine(g, cx, y + 13, y + 18, SYM);
        centered(g, font, String.format(Locale.ROOT, "%03.0f", hdg), cx, y + 20, SYM);
    }

    /** Field-of-view switch position: one box per optics step, the current one filled. */
    private static void fovSteps(GuiGraphics g, int x, int y) {
        int level = LaserPodClientController.getZoomLevel();
        for (int i = 0; i < EoCameraMath.POD_FOV.length; i++) {
            int bx = x + i * 12;
            hLine(g, bx, bx + 8, y, SYM_DIM); hLine(g, bx, bx + 8, y + 8, SYM_DIM);
            vLine(g, bx, y, y + 8, SYM_DIM); vLine(g, bx + 8, y, y + 8, SYM_DIM);
            if (i == level) g.fill(bx + 2, y + 2, bx + 7, y + 7, SYM);
        }
    }

    private static void bottom(GuiGraphics g, Font font, EoTgpLayout L, Vec3 track, boolean ballistic) {
        Vec3 tip = LaserPodClientController.getTipPos();
        double range = track != null && tip != null ? tip.distanceTo(track) : LaserPodClientController.getAimRange();
        List<LaserPodRackEntry> slots = LaserPodClientController.getRackSlots();
        int sel = LaserPodClientController.getSelectedRack();
        String line = EoTgpText.range(range);
        // A ballistic pipper owns its own solution. Line-of-sight range / nominal speed is not fall time.
        if (!ballistic && range > 0.5 && range < LaserTargetingPodBlockEntity.MAX_LASE_RANGE + 1) {
            double tof = range / Math.max(1.0, EoWeapons.tofSpeedSelected(slots, sel));
            line += String.format(Locale.ROOT, "   TOF %.1f", tof);
        }
        centered(g, font, line, L.cx, L.rangeY, SYM);
        String weapon = "NO WPN";
        if (slots != null && sel >= 0 && sel < slots.size()) {
            LaserPodRackEntry e = slots.get(sel);
            if (e.kind() == LaserPodRackScan.KIND_VIKHR)
                weapon = LaserPodRackScan.zhName(e.kind(), 0) + " " + FlightPhotoWeapons.ammoText(e);
            else if (e.loaded())
                weapon = LaserPodRackScan.zhName(e.kind(), 0) + " ×" + Math.max(1, e.count());
        }
        EoStatePacket s = EoClientSession.state();
        String state = s == null || s.weaponState == null ? "" : s.weaponState;
        String ready = s == null || !EoClientSession.observationFresh() || "NO WPN".equals(weapon)
                ? "" : s.fireReady ? "  RDY" : "  WAIT";
        String line2 = weapon + ready + (state.isEmpty() ? "" : "   " + state);
        centered(g, font, font.plainSubstrByWidth(line2, Math.max(20,L.w-16)), L.cx, L.weaponY, SYM_DIM);
    }

    /** Line-of-sight position inside the pod's field of regard; amber near a mechanical limit. */
    private static void gimbal(GuiGraphics g, Font font, EoTgpLayout L) {
        int cx = L.gimbalCx, cy = L.gimbalCy;
        boolean rack = LaserPodClientController.isRackView();
        float maxYaw = rack ? 60f : LaserTargetingPodBlockEntity.MAX_YAW;
        float p0 = rack ? -60f : LaserTargetingPodBlockEntity.MIN_PITCH;
        float p1 = LaserPodClientController.gimbalMaxPitch();
        float yaw = LaserPodClientController.getYawOffset(), pitch = LaserPodClientController.getPitchOffset();
        boolean nearLimit = Math.abs(yaw) > maxYaw - 6f || pitch < p0 + 4f || pitch > p1 - 4f;
        int c = nearLimit ? CAUTION : SYM_DIM;
        int hw = 26, hh = 18;
        hLine(g, cx - hw, cx + hw, cy - hh, c); hLine(g, cx - hw, cx + hw, cy + hh, c);
        vLine(g, cx - hw, cy - hh, cy + hh, c); vLine(g, cx + hw, cy - hh, cy + hh, c);
        int px = cx + Math.round(Mth.clamp(yaw / maxYaw, -1f, 1f) * (hw - 3));
        int py = cy - hh + 3 + Math.round(Mth.clamp((pitch - p0) / (p1 - p0), 0f, 1f) * (hh * 2 - 6));
        g.fill(px - 1, py - 1, px + 2, py + 2, nearLimit ? CAUTION : SYM);
        if (nearLimit) centered(g, font, "GIMBAL", cx, cy + hh + 3, CAUTION);
    }

    private static void hints(GuiGraphics g, Font font, EoTgpLayout L) {
        String a = key(EoKeys.TRACK) + " 锁定/解锁   " + key(EoKeys.LASER) + " 激光   " + (LaserPodClientController.localSight()
                ? key(EoKeys.CHANNEL) + " 框内热像" : key(EoKeys.CHANNEL) + " TV/白热/黑热")
                + "   滚轮 视场   Shift+滚轮 挂架";
        String b = key(EoKeys.SEEKER) + " 弹头   " + key(EoKeys.PREVIOUS) + key(EoKeys.NEXT) + " 选弹   "
                + key(EoKeys.GPS) + " 装定GPS   " + key(EoKeys.PANEL) + " 面板   " + key(EoKeys.DECLUTTER) + " 完整显示   "
                + key(KeyBindings.HUD_EO) + " 退出";
        text(g, font, a, L.statusX, L.hintY0, SYM_DIM);
        text(g, font, b, L.statusX, L.hintY1, SYM_DIM);
    }

    static String key(net.minecraft.client.KeyMapping k) {
        return k.getTranslatedKeyMessage().getString();
    }
}
