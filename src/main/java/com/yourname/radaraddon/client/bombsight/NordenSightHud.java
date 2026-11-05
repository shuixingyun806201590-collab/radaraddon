package com.yourname.radaraddon.client.bombsight;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.bombsight.NordenSightState;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.Locale;

/**
 * NB-1 bombsight picture: Norden M-9, look A "战地实物", pixel art (user 11-02: "投弹镜子像素化一点"; the world grade and its
 * pixelation are NordenSightEffects). Every graphic is low-resolution pixel art (tools/ai/build_norden_bombsight_assets.py)
 * drawn at a whole-number scale so each art pixel stays square: the eyepiece at p GUI px per art pixel, the instruments at q.
 * Pointers are stepped pixel lines, not rotated quads. Only the cross wires stay one GUI pixel thin, for aiming. Text is the
 * game font at its own size.
 * The cross wires are the inertial impact point (R11). Left: name plate, counter drums for height over the impact ground, ground
 * speed and time of fall, the drift scale, stores / stick. Right: the index with the dropping angle, the slant range drum,
 * the release lamp (dark: no solution, ivory: ready, red: releasing) with its state plate, tick quantisation, and the
 * estimated-ground / guided-bomb notes.
 * Palette: black body, satin aluminium, ivory; the release lamp is the only red. 2D GUI only. Top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class NordenSightHud {
    static final ResourceLocation EYEPIECE = tex("eyepiece"), INDEX = tex("index"), DRIFT = tex("drift"), LAMP = tex("lamp");
    static final int BODY = 0xFF151615, CREAM = 0xFFE8E3D4, DIM = 0xFF8F8C84, ALU = 0xFF9DA1A3, ALU_HI = 0xFFCED1D2, ALU_LO = 0xFF5B5F61,
            WIRE = 0xD80A0A0A, CELL = 0xFF1B1C1B, RED = 0xFFD63A2C, LAMP_READY = 0xFFE9E3D0, LAMP_OFF = 0xFF333331;
    /** Art sizes of the GUI textures (pixels), as tools/ai/build_norden_bombsight_assets.py draws them. */
    static final int EYE_ART = 112, INDEX_W = 96, INDEX_H = 56, INDEX_PX = 48, INDEX_PY = 52, INDEX_R = 44, DRIFT_W = 72,
            DRIFT_H = 13, LAMP_ART = 11;
    /** Eyepiece clear field radius in art pixels (inside the bezel). */
    static final int EYE_FIELD = 50;

    private NordenSightHud() {}

    private static ResourceLocation tex(String n) { return new ResourceLocation("radaraddon", "textures/gui/norden/" + n + ".png"); }

    /** Eyepiece scale: the largest whole number that keeps the eyepiece within 96 % of the screen height. */
    static int eyeScale(int guiH) { return Math.max(1, Math.min(6, (int) (guiH * 0.96f / EYE_ART))); }

    /** Instrument scale from the side panel width. */
    static int panelScale(int panelW) { return Math.max(1, Math.min(3, panelW / 100)); }

    static void draw(GuiGraphics g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        int p = eyeScale(h), d = EYE_ART * p, ex = cx - d / 2, ey = cy - d / 2;
        int pw = ex - 16, q = panelScale(pw);
        // sight body around the eyepiece, then the eyepiece (clear field, dithered vignette, aluminium bezel)
        g.fill(0, 0, w, ey, BODY);
        g.fill(0, ey + d, w, h, BODY);
        g.fill(0, ey, ex, ey + d, BODY);
        g.fill(ex + d, ey, w, ey + d, BODY);
        RenderSystem.enableBlend();
        g.blit(EYEPIECE, ex, ey, d, d, 0f, 0f, EYE_ART, EYE_ART, EYE_ART, EYE_ART);
        int rr = EYE_FIELD * p;
        g.fill(cx - rr, cy, cx + rr, cy + 1, WIRE);
        g.fill(cx, cy - rr, cx + 1, cy + rr, WIRE);
        g.drawCenteredString(font, String.format(Locale.ROOT, "×%d", (int) (1 / NordenSightClient.ZOOM[NordenSightClient.zoom])), cx, ey + d - 4 * p - 9, DIM);

        NordenSolutionPacket s = NordenSightClient.solution;
        Vec3 imp = NordenSightClient.impactNow(partial);
        boolean has = s != null && imp != null && (s.flags & NordenSolutionPacket.HAS_SOLUTION) != 0;
        Vec3 l = NordenSightClient.frameLens;
        double vx = s != null ? s.vx : 0, vz = s != null ? s.vz : 0;
        double gs = Math.hypot(vx, vz) * 20;
        double drift = s != null && gs > 1 ? com.yourname.radaraddon.firecontrol.norden.NordenSync.driftDeg(vx, vz, s.headingYaw) : 0;
        int status = s != null ? s.status : NordenSightState.NO_SOLUTION;
        boolean release = status == NordenSightState.RELEASE || status == NordenSightState.STICK;

        // ---------------------------------------------------------------------------------------------- left panel
        int lx = 8, y = 8;
        if (pw >= 72) {
            y = plate(g, font, lx, y, pw, q, "NORDEN  M-9");
            y = drum(g, font, lx, y, q, "高度", has ? String.format(Locale.ROOT, "%04d", clamp((int) Math.round(l.y - imp.y), 0, 9999)) : "----", "格");
            y = drum(g, font, lx, y, q, "地速", String.format(Locale.ROOT, "%03d", clamp((int) Math.round(gs), 0, 999)), "格/秒");
            y = drum(g, font, lx, y, q, "下落", has ? String.format(Locale.ROOT, "%04.1f", Math.min(99.9, s.fallTicks / 20.0)) : "--.-", "秒");
            g.drawString(font, String.format(Locale.ROOT, "偏流 %+.1f°", drift), lx, y, DIM, false);
            y += 10;
            g.blit(DRIFT, lx, y, DRIFT_W * q, DRIFT_H * q, 0f, 0f, DRIFT_W, DRIFT_H, DRIFT_W, DRIFT_H);
            int dx = lx + (DRIFT_W / 2 + (int) Math.round(Math.max(-30, Math.min(30, drift)))) * q, dy = y + DRIFT_H * q;
            g.fill(dx, dy, dx + q, dy + q, CREAM);
            g.fill(dx - q, dy + q, dx + 2 * q, dy + 2 * q, CREAM);
            y = dy + 2 * q + 10;
            if (s != null) {
                y = drum(g, font, lx, y, q, "存弹", String.format(Locale.ROOT, "%02d", clamp(s.bombs, 0, 99)), String.format(Locale.ROOT, "连投 %d×%dt", s.stickCount, s.stickInterval));
                g.drawString(font, s.bombLabel, lx, y, DIM, false);
                y += 12;
                // CLU-1: cluster height of burst (H cycles it); the pattern half width when a cluster canister is up
                boolean cbu = (s.flags & NordenSolutionPacket.BURST) != 0;
                String hobText = s.hob > 0 ? String.format(Locale.ROOT, "集束开舱 离地 %d 格  [H]", s.hob) : "集束开舱 定时 1.5 秒  [H]";
                g.drawString(font, hobText, lx, y, cbu ? CREAM : DIM, false);
                if (cbu && s.spread > 0) g.drawString(font, String.format(Locale.ROOT, "散布半宽 约 %.0f 格", s.spread), lx, y + 10, CREAM, false);
            }
        }

        // ---------------------------------------------------------------------------------------------- right panel
        int rx = ex + d + 8;
        y = 8;
        if (pw >= 72) {
            y = plate(g, font, rx, y, pw, q, "指 标");
            g.blit(INDEX, rx, y, INDEX_W * q, INDEX_H * q, 0f, 0f, INDEX_W, INDEX_H, INDEX_W, INDEX_H);
            // the cross wires sit on the impact point, so the sight's depression is the dropping angle
            double dropAng = has ? NordenSightClient.framePitch : Double.NaN;
            int ox = rx, oy = y, sc = q;
            if (has) g.drawManaged(() -> pixelNeedle(g, ox, oy, sc, INDEX_PX, INDEX_PY, INDEX_R - 4, indexAngle(dropAng), true, CREAM));
            g.fill(rx + (INDEX_PX - 1) * q, y + (INDEX_PY - 1) * q, rx + (INDEX_PX + 2) * q, y + (INDEX_PY + 2) * q, ALU_HI);
            y += INDEX_H * q + 4;
            g.drawString(font, has ? String.format(Locale.ROOT, "投弹角 %.1f°", dropAng) : "投弹角 --", rx, y, CREAM, false);
            y += 13;
            y = drum(g, font, rx, y, q, "斜距", has ? String.format(Locale.ROOT, "%04d", clamp((int) Math.round(l.distanceTo(imp)), 0, 9999)) : "----", "格");
            // release lamp: dark without a solution, ivory ready, red at release
            int lq = Math.max(2, q), lampCol = release ? RED : status == NordenSightState.READY ? LAMP_READY : LAMP_OFF, lyy = y;
            boolean lit = release || status == NordenSightState.READY;
            g.drawManaged(() -> {
                for (int j = 0; j < LAMP_ART; j++) {
                    for (int i = 0; i < LAMP_ART; i++) {
                        double r = Math.hypot(i + .5 - LAMP_ART / 2.0, j + .5 - LAMP_ART / 2.0);
                        if (r < 3.7) g.fill(rx + i * lq, lyy + j * lq, rx + (i + 1) * lq, lyy + (j + 1) * lq, i == 4 && j == 4 && lit ? 0xFFFFFFFF : lampCol);
                    }
                }
            });
            g.blit(LAMP, rx, y, LAMP_ART * lq, LAMP_ART * lq, 0f, 0f, LAMP_ART, LAMP_ART, LAMP_ART, LAMP_ART);
            int tx = rx + LAMP_ART * lq + 4;
            g.drawString(font, "投 弹", tx, y, CREAM, false);
            String word = NordenSightState.word(status);
            g.fill(tx - 1, y + 10, tx + 1 + font.width(word), y + 20, CELL);
            g.drawString(font, word, tx, y + 11, release ? RED : lit ? CREAM : DIM, false);
            y += Math.max(LAMP_ART * lq, 20) + 6;
            if (s != null) {
                g.drawString(font, String.format(Locale.ROOT, "量化 ±%.1f 格", s.step / 2), rx, y, s.step > 6 ? CREAM : DIM, false);
                y += 10;
                if ((s.flags & NordenSolutionPacket.ESTIMATED_GROUND) != 0) { g.drawString(font, "落点未加载：按海平面估高", rx, y, CREAM, false); y += 10; }
                // R14: cluster canisters open 30 ticks after release; their bomblets fall and go off on the ground around this point
                if ((s.flags & NordenSolutionPacket.BURST) != 0) { g.drawString(font, "集束：十字线 = 子弹落地散布中心", rx, y, CREAM, false); y += 10; }
                if ((s.flags & NordenSolutionPacket.BAY_CYCLING) != 0) { g.drawString(font, "弹舱换位中，稍候再投", rx, y, CREAM, false); y += 10; }
                if ((s.flags & NordenSolutionPacket.GUIDED_WARN) != 0 && y + 9 < h) g.drawString(font, "制导弹：挂架有目标会改道", rx, y, CREAM, false);
            }
        }
        RenderSystem.disableBlend();
        if (NordenSightClient.flashTicks > 0 && NordenSightClient.flash != null) {
            int fw = font.width(NordenSightClient.flash);
            int fy = cy + Math.round(rr * 0.72f);
            g.fill(cx - fw / 2 - 4, fy - 2, cx + fw / 2 + 4, fy + 10, 0xB0000000);
            g.drawCenteredString(font, NordenSightClient.flash, cx, fy, CREAM);
        }
    }

    /** Index scale: 0..70 degrees over -60..+60 of arc around the top. */
    static double indexAngle(double deg) { return -60 + Math.max(0, Math.min(70, deg)) * 120 / 70; }

    /** Engraved plate title with an aluminium rule under it. Returns the next y. */
    private static int plate(GuiGraphics g, Font f, int x, int y, int width, int q, String title) {
        g.drawString(f, title, x, y, ALU, false);
        g.fill(x, y + 11, x + width, y + 11 + q, ALU_LO);
        return y + 15 + q;
    }

    /** Counter drum: label, dark cells with ivory digits in an aluminium frame q pixels thick, then the unit. Returns the next y. */
    private static int drum(GuiGraphics g, Font f, int x, int y, int q, String label, String digits, String unit) {
        g.drawString(f, label, x, y, DIM, false);
        int top = y + 10 + q, cw = 8, chh = 12, n = digits.length();
        g.fill(x, top - q, x + n * cw + 2 * q, top + chh + q, ALU_LO);
        g.fill(x, top - q, x + n * cw + 2 * q, top, ALU);
        for (int i = 0; i < n; i++) {
            char c = digits.charAt(i);
            int cx = x + q + i * cw;
            g.fill(cx, top, cx + cw - 1, top + chh, CELL);
            if (c == '.') g.fill(cx + 3, top + chh - 3, cx + 5, top + chh - 1, CREAM);
            else g.drawString(f, String.valueOf(c), cx + 1, top + 2, CREAM, false);
        }
        g.drawString(f, unit, x + n * cw + 2 * q + 4, top + 2, DIM, false);
        return top + chh + q + 6;
    }

    /**
     * A pointer as a stepped pixel line in art space: from the pivot (art px) out to len art px at deg clockwise from straight
     * up, each art pixel filled sc GUI px square at (ox, oy). wide = two pixels thick.
     */
    private static void pixelNeedle(GuiGraphics g, int ox, int oy, int sc, double pivX, double pivY, double len, double deg, boolean wide, int col) {
        double t = Math.toRadians(deg);
        int x0 = (int) Math.floor(pivX), y0 = (int) Math.floor(pivY);
        int x1 = (int) Math.round(pivX + len * Math.sin(t)), y1 = (int) Math.round(pivY - len * Math.cos(t));
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx + dy;
        boolean steep = -dy > dx;
        while (true) {
            g.fill(ox + x0 * sc, oy + y0 * sc, ox + (x0 + 1) * sc, oy + (y0 + 1) * sc, col);
            if (wide) {
                int ax = steep ? x0 + 1 : x0, ay = steep ? y0 : y0 + 1;
                g.fill(ox + ax * sc, oy + ay * sc, ox + (ax + 1) * sc, oy + (ay + 1) * sc, col);
            }
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
