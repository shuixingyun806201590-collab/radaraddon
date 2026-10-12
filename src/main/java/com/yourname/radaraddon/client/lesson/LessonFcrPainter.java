package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.display.FcrStrikeTrack;
import com.yourname.radaraddon.client.hmd.StoresLoadGlyphs;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.client.screen.RadarEchoPainter;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.FcrSaContact;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 思索里的火控页：布局跟 {@code TrackingRadarScreen} 580×340 同一套，
 * 不另画 SMS/STORES。必须顶层类。
 */
public final class LessonFcrPainter {

    public static final int NW = 580;
    public static final int NH = 340;

    private static final int SOFT_Y = 292;
    private static final int COL_LEFT_W = 96;
    private static final int SA_X = 100;
    private static final int SA_Y = 18;
    private static final int SA_SIZE = 166;
    private static final int ECHO_H = 90;
    private static final int WEAP_X = 272;
    private static final int WEAP_W = 200;
    private static final int QUEUE_X = 478;
    private static final int QUEUE_W = 96;

    private LessonFcrPainter() {}

    public static boolean uses(LessonPlayer p) {
        if (p == null || p.gui == null) return false;
        return "track".equals(p.gui) || "stores".equals(p.gui) || "fcr".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        String title = "FCR  X-STT"
                + (p.iffBound ? "  IFF " + String.format("%04d", p.iffCode) : "");
        g.drawString(font, title, 8, 4, RadarWorkstationUi.MIL_PHOS, false);
        RadarGuiTheme.drawLamp(g, NW - 28, 5, 5,
                p.powered ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN, p.powered);
        RadarGuiTheme.drawLamp(g, NW - 18, 5, 5, RadarWorkstationUi.MIL_PHOS, p.locked);

        RadarWorkstationUi.drawSoftKeyRail(g, 2, SOFT_Y - 2, NW - 4, NH - SOFT_Y + 2);
        if (!p.powered) {
            RadarWorkstationUi.drawStandbyOverlay(g, font, 4, 18, NW - 8, SOFT_Y - 20,
                    false, false, 0f, "FCR OFFLINE");
            drawSoftKeys(g, font, p);
            return;
        }

        RadarWorkstationUi.drawGroupBox(g, font, 4, SOFT_Y, 170, 20, "ACT");
        RadarWorkstationUi.drawGroupBox(g, font, 184, SOFT_Y, 72, 20, "RF");
        g.drawString(font, (p.band != null ? p.band : "X") + " GHz", 188, SOFT_Y + 6, RadarWorkstationUi.MIL_PHOS, false);
        RadarWorkstationUi.drawGroupBox(g, font, 258, SOFT_Y, 64, 20, "MODE");
        RadarWorkstationUi.drawGroupBox(g, font, 324, SOFT_Y, 116, 20, "VIEW");
        RadarWorkstationUi.drawGroupBox(g, font, 444, SOFT_Y, NW - 452, 20, "WPN");

        drawLeft(g, font, p);
        drawSa(g, font, p);
        drawProf(g, font, p);
        if (p.antPage) {
            int aw = WEAP_W + QUEUE_W + 10;
            int ah = SOFT_Y - SA_Y - 8;
            LessonAntennaPainter.paint(g, font, p, WEAP_X, SA_Y, aw, ah, true);
        } else {
            drawWeapons(g, font, p);
            drawQueue(g, font, p);
        }
        drawSoftKeys(g, font, p);
        if (!p.antPage) drawWpnStatus(g, font, p);
    }

    private static void drawLeft(GuiGraphics g, Font font, LessonPlayer p) {
        int lx = 8;
        int y = 22;
        int lw = 36;
        g.drawString(font, "TGT DATA", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        y += 12;
        String dl = (p.dlActive || p.antRemoteRf) ? ("A " + p.dlCallsign) : "A ----";
        int dlCol = (p.dlActive || p.antRemoteRf) ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN;
        RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "DL", dl, dlCol);
        y += 11;
        if (p.antRemoteRf) {
            g.drawString(font, "RF REMOTE", lx, y, RadarWorkstationUi.MIL_AMBER, false);
        } else if (p.dlActive) {
            g.drawString(font, "= SRCH " + p.dlCallsign, lx, y, RadarWorkstationUi.MIL_PHOS, false);
        } else {
            g.drawString(font, "NO TX", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        }
        y += 10;
        LessonContact lock = locked(p);
        float az = lock == null ? 74f : lock.brg;
        RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "AZ", String.format("%03.0f", az), RadarWorkstationUi.MIL_TEXT);
        y += 11;
        RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "MD", "STT", RadarWorkstationUi.MIL_PHOS);
        y += 14;
        if (lock != null) {
            RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "TK", lock.callsign, RadarWorkstationUi.MIL_AMBER);
            y += 11;
            RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "RG", String.format("%.0f", lock.rng), RadarWorkstationUi.MIL_TEXT);
            y += 11;
            RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "SP", "42.0", RadarWorkstationUi.MIL_TEXT);
        } else {
            RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "TK", "----", RadarWorkstationUi.MIL_MUTED);
            y += 11;
            g.drawString(font, "SELECT", lx, y, RadarWorkstationUi.MIL_MUTED, false);
            y += 11;
            g.drawString(font, "QUEUE", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        }
        if (p.fired) {
            y += 12;
            String msl = p.strikeHit ? "HIT" : "AWAY";
            int col = p.strikeHit ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER;
            RadarWorkstationUi.drawReadout(g, font, lx, y, lw, "MSL", msl, col);
        }
    }

    private static void drawSa(GuiGraphics g, Font font, LessonPlayer p) {
        int x = SA_X;
        int y = SA_Y;
        Vec3 lockedRel = null;
        List<FcrSaContact> queue = new ArrayList<>();
        LessonContact lock = locked(p);
        float ox = p.originX();
        float oz = p.originZ();
        for (LessonContact c : p.contacts) {
            LessonActor a = p.actor(c.actorId);
            if (a == null || !a.shown) continue;
            float rx = (a.x - ox) * 18f;
            float rz = (a.z - oz) * 18f;
            float ry = (a.y - 2f) * 8f;
            byte flags = 0;
            if (c.iffFriend) flags |= FcrSaContact.FRIEND;
            if (c.locked) flags |= FcrSaContact.LOCKED;
            queue.add(new FcrSaContact(c.actorId.hashCode(), rx, ry, rz, 4f, 12f, flags));
            if (c.locked) lockedRel = new Vec3(rx, ry, rz);
        }
        List<FcrStrikeTrack> strikes = new ArrayList<>();
        if (p.fired) {
            FcrStrikeTrack st = new FcrStrikeTrack();
            st.label = p.spec != null && "vls".equals(p.spec.id) ? "陆基垂发高爆" : "格斗导弹";
            st.result = p.strikeHit ? (byte) 1 : (byte) -1;
            st.hasRel = true;
            LessonActor shot = p.actor("shot");
            if (shot != null && shot.shown) {
                st.relX = (shot.x - p.originX()) * 18f;
                st.relY = (shot.y - 2f) * 8f;
                st.relZ = (shot.z - p.originZ()) * 18f;
            } else if (lockedRel != null) {
                st.relX = (float) lockedRel.x;
                st.relY = (float) lockedRel.y;
                st.relZ = (float) lockedRel.z;
            }
            st.progress = p.strikeHit ? 1f : Math.min(1f, p.strikeProg);
            st.remainSec = p.strikeHit ? 0f : Math.max(0.1f, 4.8f * (1f - st.progress));
            strikes.add(st);
        }
        double dispR = 200;
        for (FcrSaContact c : queue) dispR = Math.max(dispR, c.horizRange() * 1.35 + 40);
        RadarWorkstationUi.drawSituationSa(g, font, x, y, SA_SIZE, p.sweepDeg, 15.0, dispR,
                lockedRel, lockedRel == null ? null : new Vec3(8, 0, -18), false, p.locked ? 0.86f : 0f,
                90f, queue, List.of(), strikes, lock == null ? 0L : lock.actorId.hashCode(), -1L);
        g.drawString(font, "SA AUTO", x + 4, y + 4, RadarWorkstationUi.MIL_MUTED, false);
        if (p.fired && !p.strikeHit) {
            g.drawCenteredString(font, "WEAPON AWAY", x + SA_SIZE / 2, y + 14, RadarWorkstationUi.MIL_AMBER);
        }
        if (!p.locked && !p.fired) {
            g.drawCenteredString(font, "NO TRACK", x + SA_SIZE / 2, y + SA_SIZE / 2 - 4, RadarWorkstationUi.MIL_MUTED);
        }
    }

    private static void drawProf(GuiGraphics g, Font font, LessonPlayer p) {
        int ex = SA_X;
        int ey = SA_Y + SA_SIZE + 12;
        RadarWorkstationUi.drawGroupBox(g, font, ex - 2, ey - 10, SA_SIZE + 4, ECHO_H + 12, "PROF");
        LessonContact lock = locked(p);
        if (lock == null) {
            RadarEchoPainter.paint(g, font, ex, ey, SA_SIZE, ECHO_H,
                    0L, 0, 0, 0, 0, Vec3.ZERO, false,
                    RadarEchoPainter.ViewMode.SIDE, false, 0f, false, false,
                    new byte[0], new byte[0], 64, 48, false, 0f, 1f);
        } else {
            RadarEchoPainter.paint(g, font, ex, ey, SA_SIZE, ECHO_H,
                    7L, 32, 10, 18, lock.rng, new Vec3(8, 0, -12), true,
                    RadarEchoPainter.ViewMode.SIDE, false, 1f, false, false,
                    new byte[0], new byte[0], 64, 48, true, 1f, 1f);
        }
    }

    private static void drawWeapons(GuiGraphics g, Font font, LessonPlayer p) {
        int wx = WEAP_X;
        int wy = SA_Y;
        int ww = WEAP_W;
        int bodyH = 148;
        int toiH = 42;
        RadarWorkstationUi.drawGroupBox(g, font, wx - 2, wy, ww + 4, bodyH + 2, "WEAPONS");
        g.fill(wx, wy + 8, wx + ww, wy + bodyH, 0xFF040A06);

        boolean vls = p.spec != null && "vls".equals(p.spec.id);
        boolean deck = roleShown(p, "rack_deck_loaded");
        boolean mount = roleShown(p, "rack_mount_loaded") && !p.fired;
        boolean empty = roleShown(p, "rack_deck_empty") || (p.fired && roleShown(p, "rack_mount_empty"));
        int rowH = 22;
        int row = 0;
        if (vls) {
            boolean ready = p.vlsFuelPct >= 100 && p.locked && !p.fired;
            drawWpnRow(g, font, wx, wy + 12, ww, rowH, (byte) 10, "陆基垂发高爆",
                    true, ready || (!p.fired && p.vlsFuelPct < 100), p);
            row = 1;
        } else {
            if (deck) {
                drawWpnRow(g, font, wx, wy + 12 + row * rowH, ww, rowH, (byte) 13, "近距离格斗导弹",
                        true, false, p);
                row++;
            }
            if (mount || (p.missileLoaded && !p.fired)) {
                boolean sel = p.locked && p.missileLoaded && !p.fired;
                drawWpnRow(g, font, wx, wy + 12 + row * rowH, ww, rowH, (byte) 13, "近距离格斗导弹",
                        true, sel, p);
                row++;
            }
            if (empty || row == 0) {
                drawWpnRow(g, font, wx, wy + 12 + row * rowH, ww, rowH, (byte) 13, "挂架",
                        false, false, p);
            }
        }

        int oy = wy + bodyH + 4;
        RadarWorkstationUi.drawGroupBox(g, font, wx - 2, oy, ww + 4, toiH, "TOI");
        g.fill(wx, oy + 8, wx + ww, oy + toiH - 2, 0xFF040A06);
        int tx = wx + 4;
        int ty = oy + 14;
        if (p.strikeHit) {
            g.drawString(font, "命中", tx, ty, RadarWorkstationUi.MIL_PHOS, false);
        } else if (p.fired) {
            g.drawString(font, String.format("在途  TTG %.1fs", 4.8f * (1f - p.strikeProg)),
                    tx, ty, RadarWorkstationUi.MIL_AMBER, false);
            RadarGuiTheme.drawProgressBar(g, tx, ty + 14, ww - 12, 5, 0xFFE8A830, p.strikeProg);
        } else {
            g.drawString(font, "待机", tx, ty, RadarWorkstationUi.MIL_MUTED, false);
        }
    }

    private static void drawWpnRow(GuiGraphics g, Font font, int wx, int rowY, int ww, int rowH,
                                   byte kind, String name, boolean loaded, boolean sel, LessonPlayer p) {
        boolean vls = kind == 10 || kind == 11 || kind == 12;
        boolean fuelReady = !vls || p.vlsFuelPct >= 100;
        boolean showFire = sel && loaded && p.locked && !p.fired && fuelReady;
        boolean showFuel = sel && vls && loaded && !p.fired && p.vlsFuelPct < 100;
        int slot = 18;
        int glyphW = 24;
        int actW = (showFire || showFuel) ? 26 : 0;
        int slotX = wx + ww - 3 - actW - (actW > 0 ? 2 : 0) - glyphW - 3 - slot;
        if (sel) {
            g.fill(wx + 1, rowY - 1, wx + ww - 1, rowY + rowH - 2, 0x5522AA44);
            g.fill(wx + 1, rowY - 1, wx + 3, rowY + rowH - 2, RadarWorkstationUi.MIL_PHOS);
        }
        int statusCol = !loaded ? RadarWorkstationUi.MIL_MUTED
                : (fuelReady ? (sel ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT)
                : RadarWorkstationUi.MIL_AMBER);
        int pipY = rowY + (rowH - 5) / 2;
        if (loaded && fuelReady) {
            g.fill(wx + 5, pipY, wx + 10, pipY + 5, statusCol);
        } else {
            g.fill(wx + 5, pipY, wx + 10, pipY + 1, statusCol);
            g.fill(wx + 5, pipY + 4, wx + 10, pipY + 5, statusCol);
            g.fill(wx + 5, pipY, wx + 6, pipY + 5, statusCol);
            g.fill(wx + 9, pipY, wx + 10, pipY + 5, statusCol);
        }
        g.drawString(font, name, wx + 13, rowY + (rowH - 8) / 2, statusCol, false);
        StoresVisuals.blitSlotIcon(g, StoresVisuals.icon(kind, name), slotX,
                rowY + (rowH - slot) / 2, slot, !loaded);
        int fuel = vls ? p.vlsFuelPct : 255;
        StoresLoadGlyphs.draw(g, font, slotX + slot + 2, rowY + (rowH - 10) / 2, glyphW, 10,
                kind, loaded ? 100 : 0, loaded ? 1 : 0, 1, fuel, 100, 1f, false);
        if (showFire || showFuel) {
            int x = wx + ww - 2 - actW;
            int y = rowY + 2;
            int h = rowH - 6;
            g.fill(x, y, x + actW, y + h, 0xAA2A1808);
            RadarGuiTheme.drawBorder(g, x, y, actW, h, RadarWorkstationUi.MIL_AMBER);
            g.drawCenteredString(font, showFuel ? "注油" : "发射", x + actW / 2, y + (h - 8) / 2,
                    RadarWorkstationUi.MIL_AMBER);
        }
    }

    private static void drawQueue(GuiGraphics g, Font font, LessonPlayer p) {
        int listX = QUEUE_X;
        int listY = SA_Y;
        g.drawString(font, "QUEUE", listX, listY, RadarWorkstationUi.MIL_MUTED, false);
        int listH = 90;
        g.fill(listX - 2, listY + 10, listX + QUEUE_W, listY + 10 + listH, 0xFF040A06);
        int row = 0;
        for (LessonContact c : p.contacts) {
            LessonActor a = p.actor(c.actorId);
            if (a == null || !a.shown || !c.acquired) continue;
            int ry = listY + 14 + row * 11;
            int col = c.iffFriend ? RadarWorkstationUi.MIL_FRIEND
                    : (c.locked ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_TEXT);
            if (c.locked) g.fill(listX - 1, ry - 1, listX + QUEUE_W - 2, ry + 10, 0x553CFF6A);
            g.drawString(font, c.iffFriend ? "FND" : c.callsign, listX + 2, ry, col, false);
            row++;
        }
        if (row == 0) {
            g.drawCenteredString(font, "EMPTY", listX + QUEUE_W / 2, listY + 10 + listH / 2 - 4,
                    RadarWorkstationUi.MIL_MUTED);
        }

        int ey = listY + 10 + listH + 8;
        g.drawString(font, "ENGAGE", listX, ey, RadarWorkstationUi.MIL_MUTED, false);
        ey += 12;
        if (p.locked) {
            g.drawString(font, "LOCK", listX, ey, RadarWorkstationUi.MIL_AMBER, false);
            ey += 12;
            RadarWorkstationUi.drawReadout(g, font, listX, ey, 24, "MD", "STT", RadarWorkstationUi.MIL_PHOS);
            ey += 11;
            RadarWorkstationUi.drawReadout(g, font, listX, ey, 24, "BD", "X", RadarWorkstationUi.MIL_TEXT);
        } else {
            g.drawString(font, "NO LOCK", listX, ey, RadarWorkstationUi.MIL_MUTED, false);
            ey += 12;
            RadarWorkstationUi.drawReadout(g, font, listX, ey, 24, "MD", "STT", RadarWorkstationUi.MIL_PHOS);
            ey += 11;
            RadarWorkstationUi.drawReadout(g, font, listX, ey, 24, "BD", "X", RadarWorkstationUi.MIL_TEXT);
        }
    }

    private static void drawSoftKeys(GuiGraphics g, Font font, LessonPlayer p) {
        int by = SOFT_Y + 4;
        sel(g, font, 6, by, 36, 16, p.powered ? "PWR" : "OFF", p.powered);
        sel(g, font, 46, by, 40, 16, "ULK", false);
        sel(g, font, 90, by, 40, 16, "DEL", false);
        sel(g, font, 186, by, 22, 16, "X", true);
        sel(g, font, 210, by, 22, 16, "C", false);
        sel(g, font, 234, by, 22, 16, "S", false);
        sel(g, font, 260, by, 30, 16, "STT", true);
        sel(g, font, 292, by, 30, 16, "TWS", false);
        sel(g, font, 326, by, 36, 16, "ECHO", true);
        sel(g, font, 364, by, 36, 16, "SIDE", true);
        sel(g, font, 402, by, 36, 16, "TOP", false);
        int cy = SOFT_Y + 24;
        sel(g, font, 6, cy, 40, 14, "AUTO", true);
        sel(g, font, 48, cy, 32, 14, "CYC", false);
        sel(g, font, 84, cy, 32, 14, "ANT", p.antPage);
        g.drawString(font, "SET", 128, cy + 3, 0xFF4A90D9, false);
        g.drawString(font, "CLR", 148, cy + 3, RadarWorkstationUi.MIL_AMBER, false);
    }

    private static void drawWpnStatus(GuiGraphics g, Font font, LessonPlayer p) {
        int x = 450;
        int y = SOFT_Y + 4;
        String line;
        int col = RadarWorkstationUi.MIL_TEXT;
        if (p.strikeHit) {
            line = p.spec != null && "vls".equals(p.spec.id) ? "命中  垂发高爆" : "命中  格斗导弹";
            col = RadarWorkstationUi.MIL_PHOS;
        } else if (p.fired) {
            line = p.spec != null && "vls".equals(p.spec.id)
                    ? String.format("TTG %.1fs 垂发", 6.4f * (1f - p.strikeProg))
                    : String.format("TTG %.1fs 格斗导弹", 4.8f * (1f - p.strikeProg));
            col = RadarWorkstationUi.MIL_AMBER;
        } else if (p.spec != null && "vls".equals(p.spec.id)) {
            line = p.vlsFuelPct < 100 ? ("垂发 油" + p.vlsFuelPct + "%") : "垂发高爆";
            col = p.vlsFuelPct < 100 ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_TEXT;
        } else if (p.missileLoaded) {
            line = "格斗导弹";
        } else {
            line = "无武器";
            col = RadarWorkstationUi.MIL_MUTED;
        }
        g.drawString(font, line, x + 6, y + 4, col, false);
    }

    private static void sel(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0x883CFF6A : 0x44040A06);
        RadarGuiTheme.drawBorder(g, x, y, w, h, on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawCenteredString(font, lab, x + w / 2, y + Math.max(2, (h - 8) / 2),
                on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
    }

    private static LessonContact locked(LessonPlayer p) {
        for (LessonContact c : p.contacts) {
            if (c.locked) return c;
        }
        return null;
    }

    private static boolean roleShown(LessonPlayer p, String role) {
        for (int i = 0; i < p.spec.cells.size(); i++) {
            if (role.equals(p.spec.cells.get(i).role) && i < p.shown.length && p.shown[i]) return true;
        }
        return false;
    }
}
