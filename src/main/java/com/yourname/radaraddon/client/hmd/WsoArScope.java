package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.PpiFx;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.screen.WsoTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 武器官攻击雷达：F-15/F-16 式方位–距离 B-scope（本机在底、距离向上），不是圆形 PPI。
 */
public final class WsoArScope {

    public static final int AZ_HALF = 60;

    private WsoArScope() {}

    public static void paintGui(GuiGraphics g, Font font, int x, int y, int w, int h,
                                List<AirborneRadarTarget> targets,
                                List<Long> cues, long slaveLock, long wsoCue, long selectedId,
                                Vec3 origin, float ownHdg, double rangeMeters,
                                boolean paired, boolean hasGps, Vec3 gps) {
        int gx = x + 22;
        int gy = y + 16;
        int gw = Math.max(24, w - 28);
        int gh = Math.max(24, h - 28);
        g.fill(x, y, x + w, y + h, WsoTheme.WELL);
        paintGrid(g, font, gx, gy, gw, gh, rangeMeters, 1f, false);
        paintContacts(g, font, gx, gy, gw, gh, targets, cues, slaveLock, wsoCue, selectedId,
                origin, ownHdg, rangeMeters, 1f, null);
        if (hasGps && gps != null && gps.lengthSqr() > 1) {
            int[] xy = project(gx, gy, gw, gh, gps.x - origin.x, gps.z - origin.z, ownHdg, rangeMeters);
            if (xy != null) {
                g.fill(xy[0] - 1, xy[1] - 5, xy[0] + 2, xy[1] + 6, WsoTheme.AMBER);
                g.fill(xy[0] - 5, xy[1] - 1, xy[0] + 6, xy[1] + 2, WsoTheme.AMBER);
                g.drawString(font, "GPS", xy[0] + 6, xy[1] - 10, WsoTheme.AMBER, false);
            }
        }
        paintLook(g, font, gx, gy, gw, gh, ownHdg, rangeMeters, 1f, true);
        if (!paired) {
            g.drawCenteredString(font, "NO PILOT RADAR", x + w / 2, y + h / 2 - 4, WsoTheme.AMBER);
        }
        g.drawString(font, "AR  B-SCOPE", x + 4, y + 3, WsoTheme.MUTED, false);
        String rng = String.format("%.0fkm", rangeMeters / 1000.0);
        g.drawString(font, rng, x + w - 4 - font.width(rng), y + 3, WsoTheme.AMBER, false);
        g.drawString(font, "0", gx + gw / 2 - 2, gy + gh - 9, WsoTheme.MUTED, false);
    }

    public static void paintHud(GuiGraphics g, Font font, Minecraft mc, BlockPos fcrPos,
                                SensorFeedCache.AirborneFeed feed, float alpha, boolean altUi,
                                int mx, int my) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        HudRadarLayout L = HudRadarScope.place(sw, sh, altUi);
        L.hits.clear();
        int frame = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.9f);
        g.fill(L.x, L.y, L.x + L.w, L.y + L.h, HmdSymbology.withAlpha(0xFF0A0806, Math.min(0.72f, alpha)));
        HmdSymbology.hLine(g, L.x, L.x + L.w - 1, L.y, frame);
        HmdSymbology.hLine(g, L.x, L.x + L.w - 1, L.y + L.h - 1, frame);
        HmdSymbology.vLine(g, L.x, L.y, L.y + L.h - 1, frame);
        HmdSymbology.vLine(g, L.x + L.w - 1, L.y, L.y + L.h - 1, frame);

        double rangeM = feed != null ? AirbornePpiGeom.rangeMeters(feed) : AirbornePpiGeom.DEFAULT_RANGE;
        HmdSymbology.text(g, font, "AR", L.x + 5, L.y + 3, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        String km = String.format("%.0fkm", rangeM / 1000.0);
        HmdSymbology.text(g, font, km, L.x + L.w - 6 - font.width(km), L.y + 3,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));

        paintGrid(g, font, L.gx, L.gy, L.gw, L.gh, rangeM, alpha, true);
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(mc.level, fcrPos);
        Vec3 origin = feed != null && feed.radarPos != null && feed.radarPos.lengthSqr() > 1
                ? feed.radarPos : AirborneHmdHud.radarWorldPos(mc.level, fcrPos);
        long lock = feed != null ? feed.primaryLockedId : 0L;
        long cue = CrewBusClient.fresh() ? CrewBusClient.wsoCue : 0L;
        paintContacts(g, font, L.gx, L.gy, L.gw, L.gh,
                feed != null ? feed.targets : List.of(),
                feed != null ? feed.candidates : List.of(),
                lock, cue, HudRadarScope.selectedShipId,
                origin, ownHdg, rangeM, alpha, L);
        paintLook(g, font, L.gx, L.gy, L.gw, L.gh, ownHdg, rangeM, alpha, true);

        if (altUi) {
            int by = L.y + L.h - 16;
            int bx = L.x + 4;
            int kmN = rangeM >= 7000 ? 8 : (rangeM >= 3000 ? 4 : 2);
            bx = osb(g, font, L, bx, by, 16, "2", "RNG2", kmN == 2, mx, my, alpha);
            bx = osb(g, font, L, bx, by, 16, "4", "RNG4", kmN == 4, mx, my, alpha);
            bx = osb(g, font, L, bx, by, 16, "8", "RNG8", kmN == 8, mx, my, alpha);
            osb(g, font, L, L.x + L.w - 30, by, 26, "FIRE", "FIRE", false, mx, my, alpha);
        }
    }

    public static long pick(int mx, int my, int x, int y, int w, int h,
                            List<AirborneRadarTarget> targets,
                            Vec3 origin, float ownHdg, double rangeMeters) {
        int gx = x + 22;
        int gy = y + 16;
        int gw = Math.max(24, w - 28);
        int gh = Math.max(24, h - 28);
        if (mx < gx || my < gy || mx >= gx + gw || my >= gy + gh) return 0L;
        long best = 0;
        double bestD = 16 * 16;
        for (var t : targets) {
            if (t.iffFriend()) continue;
            int[] xy = project(gx, gy, gw, gh, t.pos().x - origin.x, t.pos().z - origin.z, ownHdg, rangeMeters);
            if (xy == null) continue;
            double d = (xy[0] - mx) * (xy[0] - mx) + (xy[1] - my) * (xy[1] - my);
            if (d < bestD) {
                bestD = d;
                best = t.shipId();
            }
        }
        return best;
    }

    public static boolean contains(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void paintGrid(GuiGraphics g, Font font, int gx, int gy, int gw, int gh,
                                  double rangeMeters, float alpha, boolean hud) {
        int muted = hud
                ? HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.35f)
                : WsoTheme.AMBER_DIM;
        int grid = hud
                ? HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.22f)
                : 0x33E8A830;
        int cx = gx + gw / 2;
        if (hud) {
            HmdSymbology.vLine(g, cx, gy, gy + gh - 1, grid);
            HmdSymbology.hLine(g, gx, gx + gw - 1, gy + gh - 1, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.5f));
        } else {
            g.fill(cx, gy, cx + 1, gy + gh, grid);
            g.fill(gx, gy + gh - 1, gx + gw, gy + gh, muted);
        }
        for (int az = -AZ_HALF; az <= AZ_HALF; az += 30) {
            int x = azToX(gx, gw, az);
            if (hud) {
                dashedV(g, x, gy, gy + gh - 1, grid);
            } else {
                g.fill(x, gy, x + 1, gy + gh, grid);
            }
            String lab = String.valueOf(az);
            int lx = x - font.width(lab) / 2;
            if (hud) {
                HmdSymbology.text(g, font, lab, lx, gy - 9, muted);
            } else {
                g.drawString(font, lab, lx, gy - 10, WsoTheme.MUTED, false);
            }
        }
        for (int i = 1; i <= 3; i++) {
            int yy = gy + gh - i * gh / 3;
            if (hud) dashedH(g, gx, gx + gw - 1, yy, grid);
            else g.fill(gx, yy, gx + gw, yy + 1, grid);
            String lab = String.format("%.0f", rangeMeters * i / 3000.0);
            if (hud) HmdSymbology.text(g, font, lab, gx - 16, yy - 4, muted);
            else g.drawString(font, lab, gx - 18, yy - 4, WsoTheme.MUTED, false);
        }
        int ownY = gy + gh - 3;
        if (hud) {
            HmdSymbology.drawWaterlineW(g, cx, ownY, HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha));
        } else {
            g.fill(gx, gy + gh * 2 / 3, gx + gw, gy + gh, 0x14E8A830);
            long t = System.currentTimeMillis();
            int sy = gy + gh - 2 - (int) (((t % 2200) / 2200.0) * Math.max(1, gh - 6));
            g.fill(gx + 1, sy, gx + gw - 1, sy + 2, 0x66E8A830);
            g.fill(gx + 1, sy + 2, gx + gw - 1, sy + 8, 0x22E8A830);
            g.fill(cx - 7, ownY - 1, cx + 8, ownY + 3, WsoTheme.AMBER);
            g.fill(cx - 2, ownY - 6, cx + 3, ownY + 1, WsoTheme.AMBER);
            g.fill(cx - 10, ownY + 1, cx - 7, ownY + 3, WsoTheme.AMBER);
            g.fill(cx + 7, ownY + 1, cx + 10, ownY + 3, WsoTheme.AMBER);
        }
    }

    private static void paintContacts(GuiGraphics g, Font font, int gx, int gy, int gw, int gh,
                                      List<AirborneRadarTarget> targets,
                                      List<Long> cues, long slaveLock, long wsoCue, long selectedId,
                                      Vec3 origin, float ownHdg, double rangeMeters, float alpha,
                                      HudRadarLayout hudHits) {
        if (targets == null || origin == null) return;
        for (var t : targets) {
            int[] xy = project(gx, gy, gw, gh, t.pos().x - origin.x, t.pos().z - origin.z, ownHdg, rangeMeters);
            if (xy == null) continue;
            int px = xy[0], py = xy[1];
            boolean lock = t.shipId() == slaveLock;
            boolean cue = t.shipId() == wsoCue || (cues != null && cues.contains(t.shipId()));
            boolean sel = t.shipId() == selectedId;
            int col;
            if (t.iffFriend()) {
                col = hudHits != null ? HmdSymbology.withAlpha(HmdSymbology.FRIEND, alpha) : WsoTheme.FRIEND;
            } else if (lock) {
                col = hudHits != null ? HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha) : WsoTheme.AMBER;
            } else if (cue || sel) {
                col = hudHits != null ? HmdSymbology.withAlpha(HmdSymbology.CUE, alpha) : 0xFFFFC44A;
            } else {
                col = hudHits != null ? HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.75f) : WsoTheme.TEXT;
            }
            if (t.iffFriend()) {
                if (hudHits != null) {
                    HmdSymbology.drawDiamond(g, px, py, 5, col);
                    g.fill(px - 1, py - 1, px + 2, py + 2, col);
                } else {
                    g.fill(px - 4, py - 1, px + 5, py + 2, col);
                    g.fill(px - 1, py - 4, px + 2, py + 5, col);
                }
            } else {
                if (lock && hudHits == null) {
                    g.fill(px - 9, py - 9, px + 10, py + 10, 0x44E8A830);
                }
                g.fill(px - 5, py - 1, px + 6, py + 2, col);
                if (lock) {
                    HmdSymbology.drawBox(g, px, py, 6, col, true);
                } else if (cue || sel) {
                    HmdSymbology.drawDiamond(g, px, py, 5, col);
                }
            }
            if (cue && !t.iffFriend()) {
                if (hudHits != null) HmdSymbology.text(g, font, "W", px + 7, py - 6, col);
                else g.drawString(font, "W", px + 7, py - 6, col, false);
            }
            if (hudHits != null) {
                hudHits.hits.add(new HudRadarHit("TGT", px - 8, py - 8, px + 8, py + 8, t.shipId()));
            }
        }
    }

    private static void paintLook(GuiGraphics g, Font font, int gx, int gy, int gw, int gh,
                                  float ownHdg, double rangeMeters, float alpha, boolean wsoSeat) {
        if (!CrewBusClient.fresh()) return;
        if (wsoSeat && CrewBusClient.radarLookValid) {
            Vec3 look = CrewLookHud.lookVec(CrewBusClient.radarLookYaw, CrewBusClient.radarLookPitch);
            float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(look.x, look.z) - ownHdg);
            int px = azToX(gx, gw, az);
            int py = gy + gh / 2;
            int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.95f);
            HmdSymbology.drawDiamond(g, px, py, 5, col);
            HmdSymbology.text(g, font, "PLT", px + 7, py - 4, col);
        }
    }

    private static int osb(GuiGraphics g, Font font, HudRadarLayout L,
                           int x, int y, int w, String lab, String id, boolean on,
                           int mx, int my, float alpha) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 12;
        int fill = on ? HmdSymbology.withAlpha(0xFF5A3810, alpha * 0.7f)
                : (hover ? HmdSymbology.withAlpha(0xFF2A2014, alpha * 0.5f) : 0);
        if (fill != 0) g.fill(x, y, x + w, y + 12, fill);
        int col = HmdSymbology.withAlpha(on || hover ? HmdSymbology.CUE : HmdSymbology.PHOS, alpha);
        HmdSymbology.text(g, font, lab, x + Math.max(1, (w - font.width(lab)) / 2), y + 2, col);
        L.hits.add(new HudRadarHit(id, x, y, x + w, y + 12, 0L));
        return x + w + 3;
    }

    private static int[] project(int gx, int gy, int gw, int gh,
                                 double dx, double dz, float ownHdg, double rangeMeters) {
        float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - ownHdg);
        double dist = Math.hypot(dx, dz);
        if (dist > rangeMeters * 1.05) return null;
        if (Math.abs(az) > AZ_HALF + 4) return null;
        int px = azToX(gx, gw, Mth.clamp(az, -AZ_HALF, AZ_HALF));
        float t = (float) Mth.clamp(dist / Math.max(500.0, rangeMeters), 0.02, 1.0);
        int py = gy + gh - 4 - Math.round(t * (gh - 8));
        return new int[]{px, py};
    }

    private static int azToX(int gx, int gw, float az) {
        float t = Mth.clamp(az / (float) AZ_HALF, -1f, 1f);
        return gx + gw / 2 + Math.round(t * (gw / 2f - 2));
    }

    private static void dashedV(GuiGraphics g, int x, int y0, int y1, int col) {
        for (int y = y0; y < y1; y += 4) {
            g.fill(x, y, x + 1, Math.min(y + 2, y1), col);
        }
    }

    private static void dashedH(GuiGraphics g, int x0, int x1, int y, int col) {
        for (int x = x0; x < x1; x += 4) {
            g.fill(x, y, Math.min(x + 2, x1), y + 1, col);
        }
    }
}
