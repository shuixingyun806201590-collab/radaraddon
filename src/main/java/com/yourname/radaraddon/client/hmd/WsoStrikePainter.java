package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.client.AirborneMissionClient;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.WsoTheme;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/**
 * 武器官攻击任务：态势地图（地形 + 航路 + 投弹圈 + 武器图标），不是一条时间轴。
 */
public final class WsoStrikePainter {

    private static final WorldMapView VIEW = new WorldMapView();
    private static int mapX, mapY, mapW, mapH;
    private static int ctrX, ctrY, ctrW = 26, ctrH = 12;
    private static boolean followPackage = true;
    private static boolean panning;
    private static int panLastX, panLastY;

    private WsoStrikePainter() {}

    public static void resetFollow() {
        followPackage = true;
        panning = false;
    }

    public static boolean containsMap(int mx, int my) {
        return mapW > 0 && mx >= mapX && mx < mapX + mapW && my >= mapY && my < mapY + mapH;
    }

    public static boolean zoom(int mx, int my, double delta) {
        if (!containsMap(mx, my)) return false;
        VIEW.zoomAt(mx, my, mapX, mapY, mapW, mapH, delta > 0 ? 1.28 : 0.78);
        followPackage = false;
        return true;
    }

    public static boolean beginPan(int mx, int my) {
        if (mx >= ctrX && mx < ctrX + ctrW && my >= ctrY && my < ctrY + ctrH) {
            followPackage = true;
            return true;
        }
        if (!containsMap(mx, my)) return false;
        panning = true;
        panLastX = mx;
        panLastY = my;
        followPackage = false;
        return true;
    }

    public static boolean dragPan(int mx, int my) {
        if (!panning) return false;
        VIEW.panPixels(mx - panLastX, my - panLastY);
        panLastX = mx;
        panLastY = my;
        return true;
    }

    public static boolean endPan() {
        boolean was = panning;
        panning = false;
        return was;
    }

    public static void paint(GuiGraphics g, Font font, Minecraft mc,
                             int x, int y, int w, int h,
                             int mx, int my, float tRel, float desiredAlt, float desiredHdg,
                             boolean paired, boolean inBasket, long slaveLock,
                             Consumer<WsoStrikeRow> rows) {
        int innerX = x + 3;
        int innerY = y + 1;
        int innerW = Math.max(48, w - 6);
        int innerH = Math.max(48, h - 2);

        int chipH = 16;
        paintChips(g, font, innerX, innerY, innerW, chipH, mx, my, rows);

        int mapX = innerX;
        int mapY = innerY + chipH + 1;
        int mapW = innerW;
        int mapH = Math.max(36, innerH - chipH - 1);
        paintMap(g, font, mc, mapX, mapY, mapW, mapH, tRel, desiredAlt, desiredHdg,
                paired, inBasket, slaveLock);
    }

    private static void paintChips(GuiGraphics g, Font font, int x, int y, int w, int h,
                                   int mx, int my, Consumer<WsoStrikeRow> rows) {
        List<AirbornePgMission> list = AirborneMissionClient.missions;
        if (list.isEmpty()) {
            g.fill(x, y, x + w, y + h, 0xAA100C08);
            g.drawString(font, "NO PACKAGE  +PG / GPS", x + 4, y + 4, WsoTheme.MUTED, false);
            return;
        }
        int n = Math.min(4, list.size());
        int cw = Math.max(48, Math.min(80, w / n));
        for (int i = 0; i < n; i++) {
            AirbornePgMission m = list.get(i);
            int cx = x + i * cw;
            boolean on = m.id == AirborneMissionClient.selectedId;
            boolean hover = mx >= cx && mx < cx + cw && my >= y && my < y + h;
            g.fill(cx, y, cx + cw - 1, y + h, on ? 0xAA5A3810 : (hover ? 0x551A1410 : 0xAA100C08));
            if (on) g.fill(cx, y + h - 2, cx + cw - 1, y + h, WsoTheme.AMBER);
            String st = switch (m.status) {
                case AirbornePgMission.ACTIVE -> "RUN";
                case AirbornePgMission.PAUSED -> "HLD";
                case AirbornePgMission.DONE -> "RTB";
                default -> "EDT";
            };
            g.drawString(font, "#" + m.id + " " + st + " " + m.releasedCount() + "/" + m.legs.size(),
                    cx + 3, y + 4, on ? WsoTheme.AMBER : WsoTheme.TEXT, false);
            if (rows != null) rows.accept(new WsoStrikeRow(m.id, cx, y, cx + cw - 1, y + h));
        }
    }

    private static void paintMap(GuiGraphics g, Font font, Minecraft mc,
                                 int x, int y, int w, int h,
                                 float tRel, float desiredAlt, float desiredHdg,
                                 boolean paired, boolean inBasket, long slaveLock) {
        Vec3 own = mc != null && mc.player != null ? mc.player.position() : Vec3.ZERO;
        AirbornePgMission live = AirborneMissionClient.primaryLive();
        mapX = x;
        mapY = y;
        mapW = w;
        mapH = h;
        if (followPackage) fitView(own, live, w, h);

        WorldMapEngine.INSTANCE.mapOpen = true;
        g.fill(x, y, x + w, y + h, 0xFF080604);
        WorldMapApi.paint(g, x, y, w, h, VIEW, -1, -1);
        g.fill(x, y, x + w, y + h, 0x33080504);
        g.enableScissor(x, y, x + w, y + h);
        try {
            drawGrid(g, x, y, w, h);
            drawPackage(g, font, own, live, x, y, w, h);
        } finally {
            g.disableScissor();
        }

        RadarGuiTheme.drawBorder(g, x, y, w, h, 0x88E8A830);
        ctrX = x + 4;
        ctrY = y + 2;
        g.fill(ctrX, ctrY, ctrX + ctrW, ctrY + ctrH, followPackage ? 0xAA5A3810 : 0xAA100C08);
        RadarGuiTheme.drawBorder(g, ctrX, ctrY, ctrW, ctrH, followPackage ? WsoTheme.AMBER : WsoTheme.MUTED);
        g.drawString(font, "CTR", ctrX + 4, ctrY + 2, followPackage ? WsoTheme.AMBER : WsoTheme.TEXT, false);
        g.drawString(font, "N", x + w / 2 - 3, y + 2, WsoTheme.AMBER, false);
        g.fill(x + w / 2, y + 11, x + w / 2 + 1, y + 16, WsoTheme.AMBER);
        g.drawString(font, "WHEEL  DRAG", x + 34, y + 3, WsoTheme.MUTED, false);
        int bar = 40;
        int meters = Math.max(1, (int) Math.round(bar / Math.max(0.01, VIEW.pxPerBlock)));
        String scale = meters >= 1000 ? String.format("%.1fkm", meters / 1000.0) : meters + "m";
        g.fill(x + w - 8 - bar, y + h - 8, x + w - 8, y + h - 7, WsoTheme.AMBER);
        g.drawString(font, scale, x + w - 10 - bar - font.width(scale), y + h - 16, WsoTheme.MUTED, false);

        String title = live == null ? "STRIKE"
                : switch (live.status) {
                    case AirbornePgMission.ACTIVE -> "STRIKE  RUN";
                    case AirbornePgMission.PAUSED -> "STRIKE  HOLD";
                    case AirbornePgMission.DONE -> "STRIKE  RTB";
                    default -> "STRIKE  EDIT";
                };
        g.drawString(font, title, x + w - 4 - font.width(title), y + 2, WsoTheme.AMBER, false);

        paintNextCard(g, font, live, own, x + 4, y + 16);
        paintTrel(g, font, x + 6, y + h - 52, tRel, inBasket, live);
        paintHdgAlt(g, font, x + 58, y + h - 28, w - 130, desiredHdg, desiredAlt);
        paintLamp(g, font, x + w - 72, y + h - 28, 68, 22, paired, inBasket, live, slaveLock);
        WorldMapApi.restoreGuiAfterBlit();
    }

    private static void fitView(Vec3 own, AirbornePgMission live, int w, int h) {
        double minX = own.x;
        double maxX = own.x;
        double minZ = own.z;
        double maxZ = own.z;
        if (live != null) {
            for (AirbornePgMission.Leg l : live.legs) {
                if (l.aim == null || l.aim.lengthSqr() < 1) continue;
                minX = Math.min(minX, l.aim.x);
                maxX = Math.max(maxX, l.aim.x);
                minZ = Math.min(minZ, l.aim.z);
                maxZ = Math.max(maxZ, l.aim.z);
                if (l.state == AirbornePgMission.LEG_AIR && l.munPos != null && l.munPos.lengthSqr() > 1) {
                    minX = Math.min(minX, l.munPos.x);
                    maxX = Math.max(maxX, l.munPos.x);
                    minZ = Math.min(minZ, l.munPos.z);
                    maxZ = Math.max(maxZ, l.munPos.z);
                }
            }
        }
        double dx = Math.max(96.0, maxX - minX + 48.0);
        double dz = Math.max(96.0, maxZ - minZ + 48.0);
        double span = Math.max(dx, dz);
        VIEW.center((minX + maxX) * 0.5, (minZ + maxZ) * 0.5);
        VIEW.pxPerBlock = Mth.clamp(Math.min(w, h) * 0.78 / span, 0.04, 3.5);
    }

    private static void drawGrid(GuiGraphics g, int x, int y, int w, int h) {
        int col = 0x22E8A830;
        int step = Math.max(16, (int) Math.round(32 * VIEW.pxPerBlock));
        int cx = x + w / 2;
        int cy = y + h / 2;
        for (int gx = cx % step; gx < w; gx += step) {
            g.fill(x + gx, y, x + gx + 1, y + h, col);
        }
        for (int gy = cy % step; gy < h; gy += step) {
            g.fill(x, y + gy, x + w, y + gy + 1, col);
        }
    }

    private static void drawPackage(GuiGraphics g, Font font, Vec3 own, AirbornePgMission live,
                                    int x, int y, int w, int h) {
        int[] os = VIEW.worldToScreen(own.x, own.z, x, y, w, h);
        Minecraft mc = Minecraft.getInstance();
        float yaw = mc.player != null ? mc.player.getYRot() : 0f;
        double rad = Math.toRadians(yaw);
        int nx = os[0] - (int) (Math.sin(rad) * 10);
        int ny = os[1] + (int) (Math.cos(rad) * 10);
        HmdSymbology.line(g, os[0], os[1], nx, ny, WsoTheme.AMBER);
        RadarGuiTheme.drawOwnship(g, os[0], os[1], WsoTheme.AMBER);

        if (live == null || live.legs.isEmpty()) {
            return;
        }

        AirbornePgMission.Leg next = live.nextPlanned();
        int[] prev = os;
        int idx = 0;
        long t = System.currentTimeMillis();
        for (AirbornePgMission.Leg leg : live.legs) {
            idx++;
            if (leg.aim == null || leg.aim.lengthSqr() < 1) continue;
            int[] s = VIEW.worldToScreen(leg.aim.x, leg.aim.z, x, y, w, h);
            boolean cur = next == leg;
            int col = switch (leg.state) {
                case AirbornePgMission.LEG_HIT -> WsoTheme.MUTED;
                case AirbornePgMission.LEG_AIR -> WsoTheme.AMBER;
                default -> cur ? WsoTheme.AMBER : WsoTheme.TEXT;
            };
            if (leg.state == AirbornePgMission.LEG_PLAN) {
                HmdSymbology.dashedLine(g, prev[0], prev[1], s[0], s[1], col);
            } else {
                HmdSymbology.line(g, prev[0], prev[1], s[0], s[1], col);
            }
            if (leg.state == AirbornePgMission.LEG_AIR && leg.munPos != null && leg.munPos.lengthSqr() > 1) {
                int[] m = VIEW.worldToScreen(leg.munPos.x, leg.munPos.z, x, y, w, h);
                HmdSymbology.line(g, m[0], m[1], s[0], s[1], WsoTheme.WARN);
                RadarGuiTheme.drawMissileMark(g, m[0], m[1], WsoTheme.WARN);
            }

            float ring = leg.ringR > 8f ? leg.ringR : AirborneMissionClient.maxRange;
            if (ring < 8f) ring = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
            int rPx = Math.max(8, (int) Math.round(ring * VIEW.pxPerBlock));
            int ringCol = leg.inRing ? 0xCC3CFF6A : (cur ? 0xAAE8A830 : 0x55E8A830);
            if (leg.state != AirbornePgMission.LEG_HIT) {
                HmdSymbology.dashedCircle(g, s[0], s[1], rPx, ringCol);
                if (cur) {
                    int pulse = 3 + (int) (2.5 * Math.sin(t / 180.0));
                    HmdSymbology.drawCircle(g, s[0], s[1], Math.max(10, rPx + pulse), WsoTheme.AMBER, 18);
                }
            }

            int icon = cur ? 16 : 12;
            StoresVisuals.blitIcon(g, leg.kind, s[0] - icon / 2, s[1] - icon / 2, icon,
                    leg.state == AirbornePgMission.LEG_HIT);
            if (cur) {
                HmdSymbology.drawDiamond(g, s[0], s[1], 11, WsoTheme.AMBER);
            } else if (leg.state == AirbornePgMission.LEG_HIT) {
                g.fill(s[0] - 4, s[1], s[0] + 5, s[1] + 1, col);
                g.fill(s[0], s[1] - 4, s[0] + 1, s[1] + 5, col);
            }
            String lab = shortKind(leg.kind) + idx;
            g.drawString(font, lab, s[0] + icon / 2 + 2, s[1] - 10, col, false);
            prev = s;
        }
    }

    private static void paintNextCard(GuiGraphics g, Font font, AirbornePgMission live, Vec3 own, int x, int y) {
        if (live == null) return;
        AirbornePgMission.Leg next = live.nextPlanned();
        if (next == null || next.aim == null || next.aim.lengthSqr() < 1) {
            if (live.status == AirbornePgMission.DONE) {
                g.fill(x, y, x + 88, y + 22, 0x990E1A10);
                g.drawString(font, "PACKAGE COMPLETE", x + 4, y + 7, WsoTheme.AMBER, false);
            } else if (live.legs.isEmpty()) {
                g.fill(x, y, x + 110, y + 22, 0x990A0806);
                g.drawString(font, "NO LEGS  GPS / RMB", x + 4, y + 7, WsoTheme.MUTED, false);
            }
            return;
        }
        double rng = Math.hypot(next.aim.x - own.x, next.aim.z - own.z);
        String name = StoresVisuals.typeName(next.kind);
        if (name.length() > 8) name = name.substring(0, 8);
        int bw = 96;
        g.fill(x, y, x + bw, y + 28, 0xCC120E0A);
        g.fill(x, y, x + 2, y + 28, next.inRing ? 0xFF3CFF6A : WsoTheme.AMBER);
        StoresVisuals.blitIcon(g, next.kind, x + 4, y + 6, 16, false);
        g.drawString(font, name, x + 24, y + 3, WsoTheme.TEXT, false);
        g.drawString(font, String.format("%.1f km  %s", rng / 1000.0, next.inRing ? "IN" : "OUT"),
                x + 24, y + 14, next.inRing ? 0xFF3CFF6A : WsoTheme.MUTED, false);
    }

    private static void paintTrel(GuiGraphics g, Font font, int x, int y, float tRel,
                                  boolean inBasket, AirbornePgMission live) {
        int cx = x + 22;
        int cy = y + 22;
        int r = 20;
        g.fill(x, y, x + 48, y + 48, 0xAA0A0806);
        HmdSymbology.drawCircle(g, cx, cy, r, WsoTheme.AMBER_DIM, 18);
        float frac = tRel > 0.05f ? Mth.clamp(tRel / 18f, 0.04f, 1f) : (inBasket ? 0.08f : 1f);
        HmdSymbology.drawArc(g, cx, cy, r, 0f, 360f * (1f - frac),
                inBasket ? 0xFF3CFF6A : WsoTheme.AMBER);
        String num = tRel > 0.05f ? String.format("%.0f", (double) tRel)
                : (live != null && live.status == AirbornePgMission.DONE ? "RTB" : "--");
        HmdSymbology.textCentered(g, font, num, cx, cy - 4,
                inBasket ? 0xFF3CFF6A : WsoTheme.AMBER);
        HmdSymbology.textCentered(g, font, "TREL", cx, cy + 6, WsoTheme.MUTED);
    }

    private static void paintHdgAlt(GuiGraphics g, Font font, int x, int y, int w, float desiredHdg, float desiredAlt) {
        if (w < 40) return;
        float hdgErr = CrewBusClient.fresh() ? CrewBusClient.hdgErr : 0f;
        float altNow = CrewBusClient.fresh() ? CrewBusClient.altNow : desiredAlt;
        g.fill(x, y, x + w, y + 24, 0x990A0806);
        g.drawString(font, String.format("HDG %03.0f", (double) desiredHdg), x + 3, y + 2, WsoTheme.MUTED, false);
        int barX = x + 3;
        int barW = Math.max(24, w / 2 - 8);
        WsoTheme.hdgNeedle(g, font, barX, y + 12, barW, 10, hdgErr);
        int ax = x + w / 2 + 2;
        g.drawString(font, String.format("ALT %.0f/%.0f", (double) altNow, (double) desiredAlt),
                ax, y + 2, WsoTheme.MUTED, false);
        float span = Math.max(40f, Math.abs(desiredAlt - altNow) + 20f);
        float t = Mth.clamp((altNow - (desiredAlt - span)) / (span * 2f), 0f, 1f);
        WsoTheme.progressBar(g, ax, y + 13, Math.max(24, w / 2 - 10), 7, t,
                Math.abs(desiredAlt - altNow) < 12f ? 0xFF3CFF6A : WsoTheme.AMBER);
    }

    private static void paintLamp(GuiGraphics g, Font font, int x, int y, int w, int h,
                                  boolean paired, boolean inBasket, AirbornePgMission live, long slaveLock) {
        AirbornePgMission.Leg next = live != null ? live.nextPlanned() : null;
        boolean missile = next != null && (LaserPodRackScan.isAgmKind(next.kind)
                || LaserPodRackScan.isOpticalMitlKind(next.kind)
                || LaserPodRackScan.isArmKind(next.kind)
                || LaserPodRackScan.isRocketKind(next.kind));
        String lamp;
        int fill;
        int text;
        if (!paired) {
            lamp = "NO RADAR";
            fill = 0xFF3A1810;
            text = WsoTheme.WARN;
        } else if (live != null && live.status == AirbornePgMission.DONE) {
            lamp = "RTB";
            fill = 0xFF1A2A14;
            text = 0xFF3CFF6A;
        } else if (inBasket) {
            lamp = missile ? "LAUNCH" : "RELEASE";
            fill = blinkFill();
            text = 0xFF120E0A;
        } else {
            lamp = "UNSAFE";
            fill = 0xFF24180C;
            text = WsoTheme.TEXT;
        }
        WsoTheme.statusLamp(g, font, x, y, w, h, lamp, fill, text);
        g.drawString(font, slaveLock == 0 ? "NO LOCK" : "#" + slaveLock,
                x, y - 10, WsoTheme.MUTED, false);
    }

    private static String shortKind(byte kind) {
        if (LaserPodRackScan.isArmKind(kind)) return "R";
        if (LaserPodRackScan.isRocketKind(kind)) return "K";
        if (LaserPodRackScan.isOpticalMitlKind(kind)) return "T";
        if (LaserPodRackScan.isAgmKind(kind)) return "A";
        if (LaserPodRackScan.isDumbBombKind(kind)) return "B";
        if (LaserPodRackScan.isOrdinanceKind(kind)) return "S";
        if (LaserPodRackScan.isBombKind(kind) || LaserPodRackScan.isPgWeaponKind(kind)) return "J";
        return "W";
    }

    private static int blinkFill() {
        return (System.currentTimeMillis() / 280L) % 2 == 0 ? 0xFFE8A830 : 0xFF8A6020;
    }
}
