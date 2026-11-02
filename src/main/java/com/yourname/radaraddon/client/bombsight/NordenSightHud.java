package com.yourname.radaraddon.client.bombsight;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bombsight.NordenSightState;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import com.yourname.radaraddon.firecontrol.norden.NordenSync;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.Locale;

/**
 * NB-1 bombsight picture, Norden M-9 style, look A "战地实物" (user 11-02; the world grade is NordenSightEffects). Through the eyepiece: a round field with optical
 * vignette and a brass bezel, fine dark cross wires, nothing else in the glass. Around it the black wrinkle-paint body of the
 * sight carries the instruments as mechanical parts:
 * <ul>
 * <li>left: name plate, counter drums for height, ground speed and time of fall, the drift scale, the PDI meter;</li>
 * <li>right: the index (the Norden's release mechanism: the brass dropping-angle pointer and the white sighting-angle pointer
 * close on each other and the bomb goes when they meet), the time-to-release drum, the release lamp with its state plate,
 * stores / stick drums and the aided / hardcore switch.</li>
 * </ul>
 * 2D GUI only (textures from tools/ai/build_norden_bombsight_assets.py), no world rendering. Top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class NordenSightHud {
    static final ResourceLocation EYEPIECE = tex("eyepiece"), INDEX = tex("index"), PDI = tex("pdi"), DRIFT = tex("drift"), LAMP = tex("lamp");
    /** Look A (user 11-02): black body, satin aluminium, ivory engraving; the release lamp is the only red. */
    static final int BODY = 0xFF151615, CREAM = 0xFFE8E3D4, DIMCREAM = 0xFF8F8C84, BRASS = 0xFF9DA1A3, BRASS_DARK = 0xFF5B5F61,
            WIRE = 0xD80A0A0A, CELL = 0xFF1B1C1B, INK = 0xFFE8E3D4, AMBER = 0xFFE8E3D4, RED = 0xFFD63A2C;
    /** Eyepiece texture: inner radius 236 of a 512 square. */
    static final float INNER = 236f / 512f;

    private NordenSightHud() {}

    private static ResourceLocation tex(String n) { return new ResourceLocation("radaraddon", "textures/gui/norden/" + n + ".png"); }

    static void draw(GuiGraphics g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        int d = Math.max(80, Math.min(Math.round(h * 0.94f), w - 200));
        int ex = cx - d / 2, ey = cy - d / 2;
        // sight body around the eyepiece
        g.fill(0, 0, w, ey, BODY);
        g.fill(0, ey + d, w, h, BODY);
        g.fill(0, ey, ex, ey + d, BODY);
        g.fill(ex + d, ey, w, ey + d, BODY);
        RenderSystem.enableBlend();
        g.blit(EYEPIECE, ex, ey, d, d, 0f, 0f, 512, 512, 512, 512);
        // cross wires
        int rr = Math.round(d * INNER);
        g.fill(cx - rr, cy, cx + rr, cy + 1, WIRE);
        g.fill(cx, cy - rr, cx + 1, cy + rr, WIRE);
        g.drawCenteredString(font, String.format(Locale.ROOT, "×%d", (int) (1 / NordenSightClient.ZOOM[NordenSightClient.zoom])), cx, ey + d - 9, DIMCREAM);

        NordenSolutionPacket s = NordenSightClient.solution;
        boolean synced = NordenSightClient.synced;
        boolean has = s != null && (s.flags & NordenSolutionPacket.HAS_SOLUTION) != 0;
        NordenSync sync = NordenSightClient.SYNC;
        boolean useSync = sync.solved();
        double vx = s != null ? s.vx : 0, vz = s != null ? s.vz : 0;
        double gvx = useSync ? sync.groundVx() : vx, gvz = useSync ? sync.groundVz() : vz;
        double gs = Math.hypot(gvx, gvz) * 20;
        double drift = s != null && gs > 1 ? NordenSync.driftDeg(gvx, gvz, s.headingYaw) : 0;

        // ---------------------------------------------------------------------------------------------- left panel
        int lx = 8, lw = ex - 16, y = 8;
        if (lw >= 60) {
            g.drawString(font, "NORDEN  M-9", lx, y, BRASS, false);
            g.fill(lx, y + 10, lx + lw, y + 11, BRASS_DARK);
            y += 16;
            y = drum(g, font, lx, y, "高度", synced ? String.format(Locale.ROOT, "%04d", clamp((int) Math.round(NordenSightClient.height()), 0, 9999)) : "----", "格");
            y = drum(g, font, lx, y, "地速", String.format(Locale.ROOT, "%03d", clamp((int) Math.round(gs), 0, 999)), useSync ? "同步" : "实测");
            y = drum(g, font, lx, y, "下落", has ? String.format(Locale.ROOT, "%04.1f", Math.min(99.9, s.fallTicks / 20.0)) : "--.-", "秒");
            // drift scale (+-30 deg)
            g.drawString(font, String.format(Locale.ROOT, "偏流 %+.1f°", drift), lx, y, CREAM, false);
            y += 10;
            int dw = lw, dh = Math.round(lw * 40f / 192f);
            g.blit(DRIFT, lx, y, dw, dh, 0f, 0f, 192, 40, 192, 40);
            int px = lx + Math.round(dw * (0.5f + (float) Math.max(-30, Math.min(30, drift)) * 2.8f / 192f));
            g.fill(px - 1, y + dh - 2, px + 2, y + dh + 4, BRASS);
            g.fill(px - 2, y + dh + 3, px + 3, y + dh + 5, BRASS);
            y += dh + 10;
            // PDI meter: + = target right of the track -> steer right
            int pd = Math.min(lw, Math.max(40, h - y - 10));
            pd = Math.min(pd, 72);
            if (pd >= 40 && y + pd <= h - 4) {
                int pxl = lx + (lw - pd) / 2;
                g.blit(PDI, pxl, y, pd, pd, 0f, 0f, 128, 128, 128, 128);
                double cross = s != null && synced ? s.crossErr : 0;
                float ang = (float) Math.max(-60, Math.min(60, cross * 4));
                needle(g, pxl + pd / 2f, y + pd / 2f + pd * 10f / 128f, pd * 0.36f, ang, 1, CREAM);
            }
        }

        // ---------------------------------------------------------------------------------------------- right panel
        int rx = ex + d + 8, rw = w - rx - 8;
        y = 8;
        if (rw >= 60) {
            g.drawString(font, "指 标", rx, y, BRASS, false);
            g.fill(rx, y + 10, rx + rw, y + 11, BRASS_DARK);
            y += 14;
            int iw = rw, ih = Math.round(rw * 160f / 256f);
            g.blit(INDEX, rx, y, iw, ih, 0f, 0f, 256, 160, 256, 160);
            float sc = iw / 256f, pivX = rx + 128 * sc, pivY = y + 150 * sc, len = 124 * sc;
            double dropAng = Double.NaN;
            if (has) {
                Vec3 l = NordenSightClient.frameLens;
                dropAng = Math.toDegrees(Math.atan2(l.y - s.iy, Math.hypot(s.ix - l.x, s.iz - l.z)));
                needle(g, pivX, pivY, len, indexAngle(dropAng), 2, BRASS);
            }
            double sightAng = NordenSightClient.framePitch;
            needle(g, pivX, pivY, len * 0.92f, indexAngle(sightAng), 1, CREAM);
            g.fill(Math.round(pivX) - 2, Math.round(pivY) - 2, Math.round(pivX) + 3, Math.round(pivY) + 3, BRASS);
            y += ih + 2;
            g.drawString(font, Double.isFinite(dropAng) ? String.format(Locale.ROOT, "投弹角 %.1f°", dropAng) : "投弹角 --", rx, y, BRASS, false);
            y += 10;
            g.drawString(font, String.format(Locale.ROOT, "视线角 %.1f°", sightAng), rx, y, CREAM, false);
            y += 13;
            boolean timed = s != null && synced && s.step > 1e-4 && s.status != NordenSightState.NO_SOLUTION;
            y = drum(g, font, rx, y, "到点", timed ? String.format(Locale.ROOT, "%04.1f", Math.min(99.9, Math.max(0, s.ttg) / 20.0)) : "--.-", "秒");
            // release lamp and state plate
            boolean armed = s != null && (s.flags & NordenSolutionPacket.ARMED) != 0;
            int status = s != null ? s.status : NordenSightState.NO_AIM;
            boolean release = status == NordenSightState.RELEASE || status == NordenSightState.STICK;
            float[] lampCol = release ? new float[]{.84f, .23f, .17f} : armed ? new float[]{.91f, .89f, .82f} : new float[]{.2f, .2f, .19f};
            RenderSystem.setShaderColor(lampCol[0], lampCol[1], lampCol[2], 1f);
            g.blit(LAMP, rx, y, 16, 16, 0f, 0f, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            g.drawString(font, "投弹", rx + 20, y + 1, CREAM, false);
            String word = NordenSightState.word(status) + "·" + (armed ? "解保" : "保险");
            g.fill(rx + 19, y + 10, rx + 21 + font.width(word), y + 20, 0xFF1C1D18);
            g.drawString(font, word, rx + 20, y + 11, release ? RED : armed ? CREAM : DIMCREAM, false);
            y += 24;
            if (s != null) {
                y = drum(g, font, rx, y, "存弹", String.format(Locale.ROOT, "%02d", clamp(s.bombs, 0, 99)), String.format(Locale.ROOT, "连投 %d×%dt", s.stickCount, s.stickInterval));
                g.drawString(font, s.bombLabel, rx, y, DIMCREAM, false);
                y += 10;
                // aided / hardcore switch
                boolean hard = NordenSightClient.hardcore;
                g.fill(rx, y + 1, rx + 14, y + 8, 0xFF2A2B25);
                g.fill(hard ? rx + 7 : rx + 1, y + 2, hard ? rx + 13 : rx + 7, y + 7, BRASS);
                g.drawString(font, hard ? "硬核" : "辅助", rx + 18, y, CREAM, false);
                y += 11;
                g.drawString(font, String.format(Locale.ROOT, "量化 ±%.1f 格", s.step / 2), rx, y, s.step > 6 ? AMBER : DIMCREAM, false);
                y += 10;
                if ((s.flags & NordenSolutionPacket.GUIDED_WARN) != 0 && y + 9 < h) g.drawString(font, "制导弹：挂架有目标会改道", rx, y, AMBER, false);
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
    static float indexAngle(double deg) { return (float) (-60 + Math.max(0, Math.min(70, deg)) * 120 / 70); }

    /** Counter drum: label, then cream cells with dark digits in a brass frame, then the unit. Returns the next y. */
    private static int drum(GuiGraphics g, Font f, int x, int y, String label, String digits, String unit) {
        g.drawString(f, label, x, y, CREAM, false);
        int cy = y + 10, cw = 7, chh = 11;
        int n = digits.length();
        g.fill(x - 1, cy - 1, x + n * cw + 2, cy + chh + 1, BRASS_DARK);
        for (int i = 0; i < n; i++) {
            char c = digits.charAt(i);
            int cx = x + 1 + i * cw;
            if (c == '.') { g.fill(cx + 2, cy + chh - 3, cx + 4, cy + chh - 1, CELL); continue; }
            g.fill(cx, cy, cx + cw - 1, cy + chh, CELL);
            g.fill(cx, cy, cx + cw - 1, cy + 2, 0x10FFFFFF);
            g.drawString(f, String.valueOf(c), cx + 1, cy + 2, INK, false);
        }
        g.drawString(f, unit, x + n * cw + 6, cy + 2, DIMCREAM, false);
        return cy + chh + 6;
    }

    /** A pointer from a pivot, deg clockwise from straight up. */
    private static void needle(GuiGraphics g, float px, float py, float len, float deg, int width, int col) {
        g.pose().pushPose();
        g.pose().translate(px, py, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(deg));
        g.fill(-width / 2, -Math.round(len), -width / 2 + Math.max(1, width), 0, col);
        g.pose().popPose();
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
