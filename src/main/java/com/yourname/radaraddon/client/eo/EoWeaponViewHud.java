package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodTrackClient;
import com.yourname.radaraddon.client.MitlFlightRoster;
import com.yourname.radaraddon.client.MitlFlightSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Full-screen warhead view, in the targeting pod's language: white outlined symbology, an open boresight cross,
 * the weapon's body axis as a diamond, the aim box as brackets, the command link as a short bar. Amber only for
 * "not yet in control" and a low command budget. No drone battery or fake link-quality readouts.
 */
public final class EoWeaponViewHud {
    private EoWeaponViewHud() {}

    public static void draw(GuiGraphics g, int w, int h, EoWeaponViewData d) {
        Font font = Minecraft.getInstance().font;
        EoTgpLayout L = EoTgpLayout.of(w, h);
        int cx = L.cx, cy = L.cy;

        OpticalSightHud.laser(g,Minecraft.getInstance(),cx,cy + h/4);
        // Boresight: open cross, the pod's reticle at a smaller scale.
        int gap = 6, arm = 12;
        EoTgpHud.hLine(g, cx - gap - arm, cx - gap, cy, EoTgpHud.SYM);
        EoTgpHud.hLine(g, cx + gap, cx + gap + arm, cy, EoTgpHud.SYM);
        EoTgpHud.vLine(g, cx, cy - gap - arm, cy - gap, EoTgpHud.SYM);
        EoTgpHud.vLine(g, cx, cy + gap, cy + gap + arm, EoTgpHud.SYM);

        if (d.hemisphere) {
            if (d.heading != null) {
                int hx = clamp(d.heading[0], 14, w - 15), hy = clamp(d.heading[1], 14, h - 15);
                diamond(g, hx, hy, 7);
            }
            int c = d.armed ? EoTgpHud.SYM : EoTgpHud.CAUTION;
            EoTgpHud.brackets(g, d.boxX, d.boxY, 13, d.tracked ? 13 : 6, c);
            g.fill(d.boxX, d.boxY, d.boxX + 1, d.boxY + 1, c);
            if (d.tracked) EoTgpHud.centered(g, font, "PT", d.boxX, d.boxY - 25, c);
        }
        LaserPodTrackClient.drawHudBoxes(g);

        // Status block, same place as the pod's.
        int x = L.statusX, y = L.statusY;
        EoTgpHud.text(g, font, "WPN VIEW", x, y, EoTgpHud.SYM);
        EoTgpHud.text(g, font, EoWeaponViewText.authority(d.authority), x, y + 10, EoTgpHud.SYM);
        EoTgpHud.text(g, font, "TOF " + EoWeaponViewText.clock(d.elapsedTicks), x, y + 20, EoTgpHud.SYM);
        if (d.hemisphere && !d.armed) EoTgpHud.text(g, font, "HOLD  Alt 拖框接管", x, y + 30, EoTgpHud.CAUTION);

        // Command link: remaining control time as a short bar, top right.
        double remain = EoWeaponViewText.remain(d.remainTicks, d.maxTicks);
        boolean low = EoWeaponViewText.low(remain);
        boolean blinkOff = low && !EoTgpText.blink(System.nanoTime(), 2.0);
        int lc = low ? EoTgpHud.LASE : EoTgpHud.SYM;
        int bw = 48, bx = w - L.pad - bw, by = L.statusY + 2;
        EoTgpHud.text(g, font, "CTRL", bx - font.width("CTRL") - 6, by - 1, lc);
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 7, EoTgpHud.SHADOW);
        if (!blinkOff) g.fill(bx, by, bx + (int) Math.round(bw * remain), by + 6, lc);
        String left = EoWeaponViewText.clock(d.remainTicks);
        EoTgpHud.text(g, font, left, w - L.pad - font.width(left), by + 10, lc);

        // In-flight weapons: index and name, top centre under the heading area.
        int n = MitlFlightRoster.size();
        if (n > 0) {
            int idx = indexOf(d.watching);
            MitlFlightSlot cur = idx >= 0 ? MitlFlightRoster.slotAt(idx) : MitlFlightRoster.selectedSlot();
            String line = "WPN " + (idx + 1) + "/" + n + (cur == null ? "" : "  " + cur.label);
            EoTgpHud.centered(g, font, line, cx, L.statusY, EoTgpHud.SYM);
        }

        // Bottom: speed and altitude on the pod's range line, keys on the hint lines.
        EoTgpHud.centered(g, font, EoWeaponViewText.speedAlt(d.speedKmh, d.altitudeM), cx, L.rangeY, EoTgpHud.SYM);
        String keys = d.hemisphere
                ? EoTgpHud.key(EoKeys.TRACK) + " 跟踪   " + EoTgpHud.key(EoKeys.UNTRACK) + " 解除   滚轮 变焦   "
                  + EoTgpHud.key(EoKeys.PREVIOUS) + EoTgpHud.key(EoKeys.NEXT) + " 切弹   " + EoTgpHud.key(EoKeys.SEEKER) + " 返回"
                : EoTgpHud.key(EoKeys.PREVIOUS) + EoTgpHud.key(EoKeys.NEXT) + " 切弹   " + EoTgpHud.key(EoKeys.SEEKER) + " 返回   "
                  + EoTgpHud.key(KeyBindings.HUD_EO) + " 退出";
        EoTgpHud.text(g, font, keys, L.statusX, L.hintY1, EoTgpHud.SYM_DIM);
    }

    private static int indexOf(java.util.UUID id) {
        if (id == null) return MitlFlightRoster.selectedIndex();
        for (int i = 0; i < MitlFlightRoster.size(); i++) {
            MitlFlightSlot s = MitlFlightRoster.slotAt(i);
            if (s != null && id.equals(s.uuid)) return i;
        }
        return MitlFlightRoster.selectedIndex();
    }

    private static void diamond(GuiGraphics g, int x, int y, int r) {
        for (int i = 0; i <= r; i++) {
            dot(g, x - r + i, y - i);
            dot(g, x + r - i, y - i);
            dot(g, x - r + i, y + i);
            dot(g, x + r - i, y + i);
        }
    }

    private static void dot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 2, y + 2, EoTgpHud.SHADOW);
        g.fill(x, y, x + 1, y + 1, EoTgpHud.SYM);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
