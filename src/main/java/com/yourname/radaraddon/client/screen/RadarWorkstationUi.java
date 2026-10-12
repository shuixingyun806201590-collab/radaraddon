package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.display.FcrStrikeTrack;
import com.yourname.radaraddon.network.FcrSaContact;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;

/**
 * 军用雷达工作台绘制：磷光绿 / 密读数 / 底栏软键感。
 * 参考 CIC PPI + STT 控制台，不是赛博分栏面板。
 */
public final class RadarWorkstationUi {

    public static final int MIL_PHOS = 0xFF3CFF6A;
    public static final int MIL_PHOS_DIM = 0xFF1A8038;
    public static final int MIL_AMBER = 0xFFE8A830;
    public static final int MIL_BG = 0xFF030806;
    public static final int MIL_PANEL = 0xFF071210;
    public static final int MIL_TEXT = 0xFFB8E8C0;
    public static final int MIL_MUTED = 0xFF4A7058;
    public static final int MIL_WARN = 0xFFFF6040;
    public static final int MIL_FRIEND = 0xFF3D8BFF;

    private RadarWorkstationUi() {}

    public static void drawMilFrame(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x80000000);
        g.fill(x, y, x + w, y + h, MIL_BG);
        g.fill(x, y, x + w, y + 16, 0xFF050C08);
        g.fill(x + 1, y + 15, x + w - 1, y + 16, MIL_PHOS_DIM);
        g.fill(x, y, x + w, y + 1, MIL_PHOS_DIM);
        g.fill(x, y + h - 1, x + w, y + h, MIL_PHOS_DIM);
        g.fill(x, y, x + 1, y + h, MIL_PHOS_DIM);
        g.fill(x + w - 1, y, x + w, y + h, MIL_PHOS_DIM);
        int L = 10;
        g.fill(x + 2, y + 2, x + 2 + L, y + 3, MIL_PHOS);
        g.fill(x + 2, y + 2, x + 3, y + 2 + L, MIL_PHOS);
        g.fill(x + w - 2 - L, y + 2, x + w - 2, y + 3, MIL_PHOS);
        g.fill(x + w - 3, y + 2, x + w - 2, y + 2 + L, MIL_PHOS);
        g.fill(x + 2, y + h - 3, x + 2 + L, y + h - 2, MIL_PHOS);
        g.fill(x + 2, y + h - 2 - L, x + 3, y + h - 2, MIL_PHOS);
        g.fill(x + w - 2 - L, y + h - 3, x + w - 2, y + h - 2, MIL_PHOS);
        g.fill(x + w - 3, y + h - 2 - L, x + w - 2, y + h - 2, MIL_PHOS);
    }

    public static void drawSoftKeyRail(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, MIL_PANEL);
        g.fill(x, y, x + w, y + 1, MIL_PHOS_DIM);
    }

    /** 控件分组框：标题 + 细边框 */
    public static void drawGroupBox(GuiGraphics g, Font font, int x, int y, int w, int h, String title) {
        g.fill(x, y, x + w, y + h, 0x66040A06);
        g.fill(x, y, x + w, y + 1, MIL_PHOS_DIM);
        g.fill(x, y + h - 1, x + w, y + h, MIL_PHOS_DIM);
        g.fill(x, y, x + 1, y + h, MIL_PHOS_DIM);
        g.fill(x + w - 1, y, x + w, y + h, MIL_PHOS_DIM);
        if (title != null && !title.isEmpty() && font != null) {
            int tw = font.width(title) + 4;
            g.fill(x + 6, y, x + 6 + tw, y + 1, MIL_BG);
            g.drawString(font, title, x + 8, y - 4, MIL_MUTED, false);
        }
    }

    /** 关机 / 待机全屏视觉 */
    public static void drawStandbyOverlay(GuiGraphics g, Font font, int x, int y, int w, int h,
                                          boolean cooling, boolean warming, float progress01, String detail) {
        g.fill(x, y, x + w, y + h, 0xEE020604);
        for (int i = 0; i < h; i += 3) {
            g.fill(x + 2, y + i, x + w - 2, y + i + 1, 0x123CFF6A);
        }
        String title = warming ? "WARMING UP" : (cooling ? "SHUTTING DOWN" : "STANDBY");
        int col = warming ? MIL_AMBER : (cooling ? MIL_WARN : MIL_MUTED);
        g.drawCenteredString(font, title, x + w / 2, y + h / 2 - 14, col);
        if (detail != null && !detail.isEmpty()) {
            g.drawCenteredString(font, detail, x + w / 2, y + h / 2, MIL_TEXT);
        }
        if (warming || cooling) {
            int bw = Math.min(160, w - 40);
            int bx = x + (w - bw) / 2;
            int by = y + h / 2 + 16;
            g.fill(bx, by, bx + bw, by + 6, 0xFF0A1810);
            g.fill(bx, by, bx + (int) (bw * Math.max(0f, Math.min(1f, progress01))), by + 6, col);
            g.fill(bx, by, bx + bw, by + 1, MIL_PHOS_DIM);
        } else {
            g.drawCenteredString(font, "PRESS PWR TO START", x + w / 2, y + h / 2 + 14, MIL_PHOS_DIM);
        }
    }

    public static void drawContactCard(GuiGraphics g, Font font, int x, int y, int w,
                                       ShipScanResult ship, Vec3 radarPos, boolean useNm) {
        if (ship == null || radarPos == null) return;
        g.fill(x, y, x + w, y + 58, MIL_PANEL);
        g.fill(x, y, x + 2, y + 58, ship.iffFriend ? MIL_FRIEND : MIL_PHOS);
        double brg = ship.bearingFrom(radarPos);
        double rng = ship.distance;
        double spd = ship.velocity.length();
        double crs = ship.courseDeg();
        String rngS = useNm ? String.format("%.1fNM", rng / 1850.0) : String.format("%.0fm", rng);
        int titleCol = ship.iffFriend ? MIL_FRIEND : MIL_AMBER;
        g.drawString(font, (ship.iffFriend ? "FND #" : "UNK #") + ship.shipId, x + 6, y + 4, titleCol, false);
        g.drawString(font, String.format("BRG %03.0f  RNG %s", brg, rngS), x + 6, y + 16, MIL_TEXT, false);
        g.drawString(font, String.format("CRS %03.0f  SPD %.1f", crs, spd), x + 6, y + 28, MIL_TEXT, false);
        g.drawString(font, String.format("ALT %.0f  %s", ship.center.y, ship.typeCode()), x + 6, y + 40, MIL_MUTED, false);
    }

    /**
     * 火控态势 PPI：方位刻度 + 天线扇区 + 队列接触 + 锁定钩 + 本舰艏向 + 量程数字。
     * 锁定光点用真实相对坐标，不跟天线转。
     */
    public static void drawMiniPpi(GuiGraphics g, Font font, int x, int y, int size,
                                   double antennaDeg, double fovHalf,
                                   Vec3 targetRelOrNull, double displayRange,
                                   float cpaMeters, boolean friend,
                                   Vec3 targetVelOrNull, double targetAlt, float trackQuality) {
        drawSituationSa(g, font, x, y, size, antennaDeg, fovHalf, displayRange,
                targetRelOrNull, targetVelOrNull, friend, trackQuality,
                90f, List.of(), List.of(), List.of(), 0L, -1L);
    }

    public static void drawSituationSa(GuiGraphics g, Font font, int x, int y, int size,
                                       double antennaDeg, double fovHalf, double displayRange,
                                       Vec3 lockedRel, Vec3 lockedVel, boolean lockedFriend, float trackQuality,
                                       float ownHeadingDeg,
                                       List<FcrSaContact> queue, List<FcrSaContact> inbound,
                                       Collection<FcrStrikeTrack> strikes,
                                       long lockedId, long hoverId) {
        drawSituationSa(g, font, x, y, size, antennaDeg, fovHalf, displayRange,
                lockedRel, lockedVel, lockedFriend, trackQuality, ownHeadingDeg,
                queue, inbound, strikes, lockedId, hoverId, MIL_PHOS, false);
    }

    public static void drawSituationSa(GuiGraphics g, Font font, int x, int y, int size,
                                       double antennaDeg, double fovHalf, double displayRange,
                                       Vec3 lockedRel, Vec3 lockedVel, boolean lockedFriend, float trackQuality,
                                       float ownHeadingDeg,
                                       List<FcrSaContact> queue, List<FcrSaContact> inbound,
                                       Collection<FcrStrikeTrack> strikes,
                                       long lockedId, long hoverId, int wedgeArgb, boolean degradedCue) {
        int cx = x + size / 2;
        int cy = y + size / 2;
        int R = size / 2 - 2;
        g.fill(x, y, x + size, y + size, 0xFF020805);
        g.fill(x, y, x + size, y + 1, MIL_PHOS_DIM);
        g.fill(x, y + size - 1, x + size, y + size, MIL_PHOS_DIM);
        g.fill(x, y, x + 1, y + size, MIL_PHOS_DIM);
        g.fill(x + size - 1, y, x + size, y + size, MIL_PHOS_DIM);

        for (int pct : new int[]{25, 50, 75, 100}) {
            int rr = Math.max(2, R * pct / 100);
            drawCircle(g, cx, cy, rr, 0x5530A050);
            if (font != null && size >= 150 && pct < 100 && displayRange > 1) {
                String lab = formatRange(displayRange * pct / 100.0);
                g.drawString(font, lab, cx + 3, cy - rr - 4, MIL_MUTED, false);
            }
        }
        g.fill(cx, cy - R + 2, cx + 1, cy + R - 2, 0x4430A050);
        g.fill(cx - R + 2, cy, cx + R - 2, cy + 1, 0x4430A050);

        for (int deg = 0; deg < 360; deg += 10) {
            boolean major = deg % 30 == 0;
            double rad = Math.toRadians(deg);
            int outer = R - 1;
            int inner = R - (major ? 7 : 3);
            int x0 = cx + (int) (Math.cos(rad) * outer);
            int y0 = cy + (int) (Math.sin(rad) * outer);
            int x1 = cx + (int) (Math.cos(rad) * inner);
            int y1 = cy + (int) (Math.sin(rad) * inner);
            line(g, x0, y0, x1, y1, major ? 0xAA3CFF6A : 0x4430A050);
        }
        if (font != null && size >= 140) {
            String[] card = {"E", "S", "W", "N"};
            int[] degs = {0, 90, 180, 270};
            for (int i = 0; i < 4; i++) {
                double rad = Math.toRadians(degs[i]);
                int lx = cx + (int) (Math.cos(rad) * (R - 14)) - 3;
                int ly = cy + (int) (Math.sin(rad) * (R - 14)) - 3;
                g.drawString(font, card[i], lx, ly, MIL_MUTED, false);
            }
        }

        double a0 = Math.toRadians(antennaDeg - fovHalf);
        double a1 = Math.toRadians(antennaDeg + fovHalf);
        int wedgeFill = (0x22 << 24) | (wedgeArgb & 0x00FFFFFF);
        int wedgeRim = (0x88 << 24) | (wedgeArgb & 0x00FFFFFF);
        for (double a = a0; a <= a1; a += Math.toRadians(1.2)) {
            int ex = cx + (int) (R * Math.cos(a));
            int ey = cy + (int) (R * Math.sin(a));
            line(g, cx, cy, ex, ey, wedgeFill);
            g.fill(ex, ey, ex + 1, ey + 1, wedgeRim);
        }
        int bx = cx + (int) (R * Math.cos(Math.toRadians(antennaDeg)));
        int by = cy + (int) (R * Math.sin(Math.toRadians(antennaDeg)));
        line(g, cx, cy, bx, by, wedgeArgb);

        drawHeadingArrowGui(g, cx, cy, ownHeadingDeg, MIL_PHOS, Math.max(10, R / 8));
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, MIL_PHOS);

        if (displayRange < 1) displayRange = 1;
        double scale = R / displayRange;

        if (queue != null) {
            for (FcrSaContact c : queue) {
                if (c == null || c.locked()) continue;
                plotContact(g, cx, cy, scale, R, c, c.id == hoverId, false, degradedCue);
            }
        }
        if (inbound != null) {
            for (FcrSaContact c : inbound) {
                if (c == null) continue;
                plotInbound(g, cx, cy, scale, R, c);
            }
        }

        if (lockedRel != null) {
            int tx = cx + (int) (lockedRel.x * scale);
            int ty = cy + (int) (lockedRel.z * scale);
            int col = lockedFriend ? MIL_FRIEND : MIL_AMBER;
            if (lockedFriend) {
                g.fill(tx - 4, ty - 4, tx + 5, ty - 3, col);
                g.fill(tx - 4, ty + 4, tx + 5, ty + 5, col);
                g.fill(tx - 4, ty - 4, tx - 3, ty + 5, col);
                g.fill(tx + 4, ty - 4, tx + 5, ty + 5, col);
            } else {
                line(g, tx, ty - 5, tx + 5, ty, col);
                line(g, tx + 5, ty, tx, ty + 5, col);
                line(g, tx, ty + 5, tx - 5, ty, col);
                line(g, tx - 5, ty, tx, ty - 5, col);
            }
            g.fill(tx - 1, ty - 1, tx + 2, ty + 2, col);
            if (lockedVel != null) {
                double spd = Math.hypot(lockedVel.x, lockedVel.z);
                if (spd > 0.12) {
                    double len = Math.min(28, 6 + spd * scale * 0.4);
                    int vx = tx + (int) (lockedVel.x / spd * len);
                    int vy = ty + (int) (lockedVel.z / spd * len);
                    line(g, tx, ty, vx, vy, 0xFFAAFFEE);
                    g.fill(vx - 1, vy - 1, vx + 2, vy + 2, 0xFFAAFFEE);
                }
            }
            if (font != null) {
                double tgtRange = Math.hypot(lockedRel.x, lockedRel.z);
                double horiz = Math.max(1e-3, tgtRange);
                float el = (float) Math.toDegrees(Math.atan2(lockedRel.y, horiz));
                float vc = 0f;
                if (lockedVel != null) {
                    vc = (float) (-(lockedRel.x * lockedVel.x + lockedRel.z * lockedVel.z) / horiz);
                }
                int hx = Math.min(x + size - 58, Math.max(x + 4, tx + 8));
                int hy = Math.min(y + size - 36, Math.max(y + 14, ty - 10));
                g.fill(hx - 1, hy - 1, hx + 56, hy + 34, 0xAA040A06);
                g.drawString(font, String.format("%03.0f/%.0f", antennaDeg, tgtRange), hx, hy, col, false);
                g.drawString(font, String.format("EL%+.0f Q%.0f", el, trackQuality * 100), hx, hy + 10, MIL_MUTED, false);
                g.drawString(font, String.format("Vc%+.1f", vc), hx, hy + 20, vc > 0.15 ? MIL_AMBER : MIL_MUTED, false);
            }
        }

        if (strikes != null) {
            for (FcrStrikeTrack st : strikes) {
                drawStrikeTrack(g, font, x, y, size, cx, cy, scale, R, st, lockedRel);
            }
        }
    }

    private static void plotContact(GuiGraphics g, int cx, int cy, double scale, int R,
                                    FcrSaContact c, boolean hover, boolean locked, boolean degraded) {
        int tx = cx + (int) (c.relX * scale);
        int ty = cy + (int) (c.relZ * scale);
        if (Math.hypot(tx - cx, ty - cy) > R + 4) return;
        int col = c.friend() ? MIL_FRIEND : (c.source() ? MIL_WARN : (hover ? MIL_PHOS : 0xAA6A9A78));
        if (degraded && !c.friend()) {
            col = hover ? MIL_AMBER : 0xAAE8A830;
            drawDashedCircle(g, tx, ty, 5, col, 3, 3);
        }
        if (c.source()) {
            g.fill(tx - 2, ty - 2, tx + 3, ty + 3, col);
        } else {
            g.fill(tx - 1, ty - 1, tx + 2, ty + 2, col);
        }
        if (hover) {
            drawDashedCircle(g, tx, ty, 6, col, 4, 4);
        }
        double spd = Math.hypot(c.velX, c.velZ);
        if (spd > 0.4) {
            double len = Math.min(16, 4 + spd * scale * 0.25);
            int vx = tx + (int) (c.velX / spd * len);
            int vy = ty + (int) (c.velZ / spd * len);
            line(g, tx, ty, vx, vy, col);
        }
    }

    private static void plotInbound(GuiGraphics g, int cx, int cy, double scale, int R, FcrSaContact c) {
        int tx = cx + (int) (c.relX * scale);
        int ty = cy + (int) (c.relZ * scale);
        if (Math.hypot(tx - cx, ty - cy) > R + 4) return;
        g.fill(tx - 1, ty - 1, tx + 2, ty + 2, MIL_WARN);
        double spd = Math.hypot(c.velX, c.velZ);
        if (spd > 0.2) {
            double len = Math.min(22, 8 + spd * scale * 0.15);
            int vx = tx + (int) (c.velX / spd * len);
            int vy = ty + (int) (c.velZ / spd * len);
            dashedLine(g, tx, ty, vx, vy, 0xCCFF6040, 3, 2);
        }
    }

    private static void drawHeadingArrowGui(GuiGraphics g, int cx, int cy, float headingDeg, int color, int len) {
        double rad = Math.toRadians(headingDeg);
        int tipX = cx + (int) (Math.cos(rad) * len);
        int tipY = cy + (int) (Math.sin(rad) * len);
        line(g, cx, cy, tipX, tipY, color);
        double left = rad + 2.5;
        double right = rad - 2.5;
        int hx = tipX - (int) (Math.cos(rad) * Math.max(3, len / 3.0));
        int hy = tipY - (int) (Math.sin(rad) * Math.max(3, len / 3.0));
        int wing = Math.max(3, len / 4);
        line(g, tipX, tipY, hx + (int) (Math.cos(left) * wing), hy + (int) (Math.sin(left) * wing), color);
        line(g, tipX, tipY, hx + (int) (Math.cos(right) * wing), hy + (int) (Math.sin(right) * wing), color);
    }

    public static String formatRange(double meters) {
        if (meters >= 1000) return String.format("%.1fk", meters / 1000.0);
        return String.format("%.0f", meters);
    }

    /**
     * 真实弹位 + 尾迹。没有实体相对坐标时不画假 LOS。HIT 标在目标处。
     */
    public static void drawMissileFlight(GuiGraphics g, Font font, int x, int y, int size,
                                         Vec3 targetRelOrNull, double displayRange,
                                         float progress01, byte phase, float remainSec, String label) {
        drawStrikeTrack(g, font, x, y, size, x + size / 2, y + size / 2,
                (size / 2.0 - 2) / Math.max(1, displayRange), size / 2 - 2,
                synthetic(targetRelOrNull, displayRange, progress01, phase, remainSec, label),
                targetRelOrNull);
    }

    private static FcrStrikeTrack synthetic(Vec3 tgt, double dispR, float p, byte phase,
                                                         float remain, String label) {
        FcrStrikeTrack t = new FcrStrikeTrack();
        t.result = phase;
        t.progress = p;
        t.remainSec = remain;
        t.label = label != null ? label : "";
        t.hasRel = false;
        return t;
    }

    public static void drawStrikeTrack(GuiGraphics g, Font font, int x, int y, int size,
                                       int cx, int cy, double scale, int R,
                                       FcrStrikeTrack st, Vec3 targetRel) {
        if (st == null) return;
        long now = System.currentTimeMillis();
        int tx = targetRel != null ? cx + (int) (targetRel.x * scale) : cx;
        int ty = targetRel != null ? cy + (int) (targetRel.z * scale) : cy;
        int mpx;
        int mpy;
        if (st.hasRel) {
            float dt = 0f;
            if (st.result < 0 && st.updatedAtMs > 0L) {
                dt = Math.max(0f, Math.min(0.8f, (now - st.updatedAtMs) / 1000f));
            }
            mpx = cx + (int) ((st.relX + st.velX * dt) * scale);
            mpy = cy + (int) ((st.relZ + st.velZ * dt) * scale);
        } else if (st.result >= 0 && targetRel != null) {
            mpx = tx;
            mpy = ty;
        } else {
            return;
        }

        if (st.hasRel && st.trail.size() > 1) {
            float[] prev = null;
            int i = 0;
            for (float[] pt : st.trail) {
                int px = cx + (int) (pt[0] * scale);
                int py = cy + (int) (pt[1] * scale);
                if (prev != null) {
                    int a = 0x18 + Math.min(0x50, i * 8);
                    line(g, cx + (int) (prev[0] * scale), cy + (int) (prev[1] * scale), px, py, (a << 24) | 0xE8A830);
                }
                prev = pt;
                i++;
            }
        }

        int pulse = 5 + (int) (2 * Math.sin(now / 120.0));
        if (st.result < 0) {
            drawDashedCircle(g, mpx, mpy, pulse + 3, 0xFFE8A830, 5, 4);
            g.fill(mpx - 2, mpy - 2, mpx + 3, mpy + 3, 0xFFFFCC66);
            line(g, mpx - 3, mpy, mpx + 3, mpy, MIL_AMBER);
            line(g, mpx, mpy - 3, mpx, mpy + 3, MIL_AMBER);
            if (font != null && st.remainSec > 0) {
                g.drawString(font, String.format("TTG %.1f", st.remainSec), mpx + 6, mpy - 8, MIL_AMBER, false);
            }
            if (font != null && st.label != null && !st.label.isEmpty()) {
                String lab = st.label.length() > 10 ? st.label.substring(0, 10) + "…" : st.label;
                g.drawString(font, lab, mpx + 6, mpy + 4, MIL_AMBER, false);
            }
        }

        if (st.result == 1) {
            int hx = targetRel != null ? tx : mpx;
            int hy = targetRel != null ? ty : mpy;
            drawDashedCircle(g, hx, hy, 8, 0xCC3CFF6A, 6, 3);
            g.fill(hx - 2, hy - 2, hx + 3, hy + 3, MIL_PHOS);
            if (font != null) g.drawCenteredString(font, "HIT", hx, hy - 12, MIL_PHOS);
        } else if (st.result == 0) {
            line(g, mpx - 6, mpy - 6, mpx + 6, mpy + 6, MIL_WARN);
            line(g, mpx + 6, mpy - 6, mpx - 6, mpy + 6, MIL_WARN);
            if (font != null) g.drawCenteredString(font, "MISS", mpx, mpy - 12, MIL_WARN);
        }
    }

    public static void drawDashedCircle(GuiGraphics g, int cx, int cy, int r, int argb, int dashDeg, int gapDeg) {
        if (r < 2) return;
        int step = Math.max(2, dashDeg + gapDeg);
        for (int a = 0; a < 360; a += step) {
            for (int d = 0; d < dashDeg; d++) {
                double rad = Math.toRadians(a + d);
                int px = cx + (int) (r * Math.cos(rad));
                int py = cy + (int) (r * Math.sin(rad));
                g.fill(px, py, px + 1, py + 1, argb);
            }
        }
    }

    public static void dashedLine(GuiGraphics g, int x0, int y0, int x1, int y1, int argb, int dash, int gap) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1) return;
        double ux = dx / len;
        double uy = dy / len;
        double pos = 0;
        boolean on = true;
        while (pos < len) {
            double seg = on ? dash : gap;
            double end = Math.min(len, pos + seg);
            if (on) {
                int ax = (int) (x0 + ux * pos);
                int ay = (int) (y0 + uy * pos);
                int bx = (int) (x0 + ux * end);
                int by = (int) (y0 + uy * end);
                line(g, ax, ay, bx, by, argb);
            }
            pos = end;
            on = !on;
        }
    }

    /** 兼容旧调用 */
    public static void drawMiniPpi(GuiGraphics g, int x, int y, int size,
                                   double antennaDeg, double fovHalf,
                                   Vec3 targetRelOrNull, double displayRange,
                                   float cpaMeters, boolean friend) {
        drawMiniPpi(g, null, x, y, size, antennaDeg, fovHalf, targetRelOrNull, displayRange,
                cpaMeters, friend, null, 0, 0);
    }

    public static void drawQualitySparkline(GuiGraphics g, int x, int y, int w, int h, float[] hist, int head) {
        g.fill(x, y, x + w, y + h, 0xFF040A06);
        if (hist == null || hist.length == 0) return;
        int n = hist.length;
        for (int i = 1; i < n; i++) {
            float a = hist[(head + i - 1) % n];
            float b = hist[(head + i) % n];
            int x0 = x + (i - 1) * w / Math.max(1, n - 1);
            int x1 = x + i * w / Math.max(1, n - 1);
            int y0 = y + h - 1 - (int) (a * (h - 2));
            int y1 = y + h - 1 - (int) (b * (h - 2));
            line(g, x0, y0, x1, y1, MIL_PHOS);
        }
    }

    /**
     * GUI 干扰雪花。极坐标落点，每帧换种子；点数跟尺寸走，避免上千 g.fill。
     */
    public static void drawJamSnow(GuiGraphics g, Font font, int x, int y, int size) {
        if (g == null || size < 16) return;
        int cx = x + size / 2;
        int cy = y + size / 2;
        int R = Math.max(6, size / 2 - 2);
        int r2 = R * R;
        long now = System.currentTimeMillis();
        long s = now * 0x9E3779B97F4A7C15L + 0xC2B2AE3D27D4EB4FL;
        int n = Math.min(420, Math.max(90, size * 2));
        for (int i = 0; i < n; i++) {
            s = s * 6364136223846793005L + 1L;
            int h = (int) (s >>> 32);
            double r = Math.sqrt((h & 0xFFFF) / 65535.0) * R;
            double a = (((h >>> 16) & 0xFFFF) / 65535.0) * (Math.PI * 2.0);
            int px = cx + (int) (Math.cos(a) * r);
            int py = cy + (int) (Math.sin(a) * r);
            boolean spark = (h & 7) == 0;
            int col = spark ? 0xE8FFE8D0 : ((h & 1) == 0 ? 0xC8FF5533 : 0xB0FFCC88);
            g.fill(px, py, px + (spark ? 2 : 1), py + (spark ? 2 : 1), col);
        }
        for (int k = 0; k < 5; k++) {
            s = s * 6364136223846793005L + 1L;
            int yy = y + 2 + (int) ((s >>> 33) % Math.max(1, size - 4));
            int a = 0x28 + (int) ((s >> 8) & 0x30);
            for (int xx = x + 2; xx < x + size - 2; xx += 3) {
                int dx = xx - cx;
                int dy = yy - cy;
                if (dx * dx + dy * dy > r2) continue;
                g.fill(xx, yy, xx + 2, yy + 1, (a << 24) | 0xFFAA88);
            }
        }
        int ghosts = 12;
        for (int i = 0; i < ghosts; i++) {
            s = s * 6364136223846793005L + 1L;
            int h = (int) (s >>> 32);
            double r = ((h & 0xFF) / 255.0) * (R * 0.9);
            double a = (((h >>> 8) & 0xFF) / 255.0) * Math.PI * 2.0;
            int px = cx + (int) (Math.cos(a) * r);
            int py = cy + (int) (Math.sin(a) * r);
            g.fill(px - 1, py - 1, px + 2, py + 2, (h & 1) == 0 ? 0xC8FF6644 : 0xC8FFE8A0);
        }
        if (font != null && (now / 80L) % 2L == 0L) {
            g.drawCenteredString(font, "JAM", cx, cy - 4, MIL_WARN);
        }
    }

    public static void drawIffFriendBlip(GuiGraphics g, int px, int py) {
        com.yourname.radaraddon.client.hmd.HmdSymbology.drawIffFriend(g, px, py, 7,
                com.yourname.radaraddon.client.hmd.HmdSymbology.FRIEND);
    }

    public static void drawIffFriendBlip(GuiGraphics g, Font font, int px, int py) {
        drawIffFriendBlip(g, px, py);
        if (font != null) {
            g.drawString(font, "FND", px + 12, py - 6, MIL_FRIEND, false);
        }
    }

    public static void drawReadout(GuiGraphics g, Font font, int x, int y, int labelW, String label, String value, int valueCol) {
        g.drawString(font, label, x, y, MIL_MUTED, false);
        g.drawString(font, value, x + labelW, y, valueCol, false);
    }

    private static void drawCircle(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int a = 0; a < 360; a += 6) {
            double rad = Math.toRadians(a);
            int px = cx + (int) (r * Math.cos(rad));
            int py = cy + (int) (r * Math.sin(rad));
            g.fill(px, py, px + 1, py + 1, argb);
        }
    }

    public static void drawTape(GuiGraphics g, Font font, int cx, int y, int width,
                                float helmetHdg, float acHdg) {
        com.yourname.radaraddon.client.hmd.HmdSymbology.drawHeadingTape(
                g, font, cx, y, width, helmetHdg, acHdg, MIL_PHOS);
    }

    public static void drawTdBox(GuiGraphics g, int cx, int cy, int half, int color,
                                 boolean locked, boolean friend) {
        com.yourname.radaraddon.client.hmd.HmdSymbology.drawTdBox(g, cx, cy, half, color, locked, friend);
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while (true) {
            g.fill(x0, y0, x0 + 1, y0 + 1, argb);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }
}
