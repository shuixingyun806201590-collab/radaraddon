package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** 北约兵牌 + 友军电台，画在 WorldMapApi.paint 之后。不改 Painter。 */
public final class RadioNetMarksOverlay {

    private RadioNetMarksOverlay() {}

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, WorldMapView view) {
        draw(g, font, x, y, w, h, view, -1, null, -1, -1);
    }

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, WorldMapView view,
                            int selectedMarkCode, BlockPos selectedStation, int mouseX, int mouseY) {
        if (g == null || view == null) return;
        Minecraft mc = Minecraft.getInstance();
        int[] own = ownshipScreen(view, x, y, w, h, mc);
        boolean showNet = RadioNetClient.iff() > 0;
        if (showNet) {
            for (RadioStationSnap s : RadioNetClient.stations) {
                if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
                int[] p = view.worldToScreen(s.wx, s.wz, x, y, w, h);
                if (!inPad(p[0], p[1], x, y, w, h, 18)) continue;
                boolean hi = selectedStation != null && s.pos.equals(selectedStation);
                boolean hover = dist2(p[0], p[1], mouseX, mouseY) <= RadioCopChrome.HIT_R * RadioCopChrome.HIT_R;
                if (hover) RadioCopChrome.drawHalo(g, p[0], p[1], RadioNatoSymbology.COL_FRIEND);
                RadioNatoSymbology.drawStation(g, font, p[0], p[1], s.shortCall());
                if (hi) {
                    int r = 22;
                    g.fill(p[0] - r, p[1] - r, p[0] + r + 1, p[1] - r + 2, RadarWorkstationUi.MIL_AMBER);
                    g.fill(p[0] - r, p[1] + r, p[0] + r + 1, p[1] + r + 2, RadarWorkstationUi.MIL_AMBER);
                    if (own != null) RadioCopChrome.drawLos(g, own[0], own[1], p[0], p[1]);
                }
            }
        }
        for (RadioMarkSnap m : RadioNetClient.liveMarks()) {
            int[] s = view.worldToScreen(m.x, m.z, x, y, w, h);
            int px = s[0], py = s[1];
            if (!inPad(px, py, x, y, w, h, 18)) continue;
            boolean hover = dist2(px, py, mouseX, mouseY) <= RadioCopChrome.HIT_R * RadioCopChrome.HIT_R;
            if (hover) RadioCopChrome.drawHalo(g, px, py, RadioNatoSymbology.color(m.affiliation));
            RadioNatoSymbology.drawMark(g, font, px, py, m);
            if (m.code == selectedMarkCode) {
                int r = 22;
                g.fill(px - r, py - r, px + r + 1, py - r + 2, RadarWorkstationUi.MIL_AMBER);
                g.fill(px - r, py + r, px + r + 1, py + r + 2, RadarWorkstationUi.MIL_AMBER);
                if (own != null) RadioCopChrome.drawLos(g, own[0], own[1], px, py);
            }
        }
    }

    public static RadioMarkSnap hitMark(double mx, double my, int x, int y, int w, int h, WorldMapView view) {
        RadioMarkSnap best = null;
        double bestD = RadioCopChrome.HIT_R * RadioCopChrome.HIT_R;
        for (RadioMarkSnap m : RadioNetClient.liveMarks()) {
            int[] s = view.worldToScreen(m.x, m.z, x, y, w, h);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = m;
            }
        }
        return best;
    }

    public static RadioStationSnap hitStation(double mx, double my, int x, int y, int w, int h, WorldMapView view) {
        if (RadioNetClient.iff() <= 0) return null;
        RadioStationSnap best = null;
        double bestD = RadioCopChrome.HIT_R * RadioCopChrome.HIT_R;
        for (RadioStationSnap s : RadioNetClient.stations) {
            if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
            int[] p = view.worldToScreen(s.wx, s.wz, x, y, w, h);
            double d = (p[0] - mx) * (p[0] - mx) + (p[1] - my) * (p[1] - my);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    public static float ownshipYaw(Minecraft mc) {
        if (mc == null || mc.player == null) return 0f;
        float yaw = mc.player.getYRot();
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
            if (ship != null) {
                Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
                if (fwd != null && fwd.lengthSqr() > 1e-6) {
                    yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
                }
            }
        }
        return yaw;
    }

    public static int[] ownshipScreen(WorldMapView view, int x, int y, int w, int h, Minecraft mc) {
        if (mc == null || mc.player == null || view == null) return null;
        Vec3 p = mc.player.position();
        int[] s = view.worldToScreen(p.x, p.z, x, y, w, h);
        if (!inPad(s[0], s[1], x, y, w, h, 12)) return null;
        return s;
    }

    private static double dist2(int px, int py, int mx, int my) {
        double dx = px - mx;
        double dy = py - my;
        return dx * dx + dy * dy;
    }

    private static boolean inPad(int px, int py, int x, int y, int w, int h, int pad) {
        return px >= x - pad && py >= y - pad && px <= x + w + pad && py <= y + h + pad;
    }
}
