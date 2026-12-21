package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.siege.SiegeSpans;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * PL-016 S2 (user 11-06: sectors are tiled polygons, "只能在xearosmap上显示"): the besieged town's sectors on the Xaero world map -
 * each sector filled in its side's colour (stronger once held), its block-stepped outline, and at its seed a small disc with its
 * glyph, a progress arc and its name. Called only from the Xaero GuiMap overlay (StrikeZoneXaeroOverlay), with the same camera
 * arguments as CampaignClient.paint; never on the HUD or the mod's own map. Client only; top-level (render path).
 */
public final class SiegeXaeroLayer {
    private SiegeXaeroLayer() {}

    public static void paint(GuiGraphics g, int w, int h, double camX, double camZ, double scale, double div) {
        Minecraft mc = Minecraft.getInstance();
        CompoundTag t = SiegeClient.siege;
        SiegeSpans[] spans = SiegeClient.spans;
        List<List<int[]>> loops = SiegeClient.loops;
        if (t == null || spans == null || loops == null || mc.level == null) return;
        if (!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString())) return;
        if (!(scale > 1e-9) || !(div > 0)) return;
        ListTag rows = t.getList("sectors", Tag.TAG_COMPOUND);
        int n = Math.min(rows.size(), spans.length);
        int[] fill = new int[n];
        for (int i = 0; i < n; i++) {
            double v = rows.getCompound(i).getShort("v") / 1000.0;
            int rgb = SiegeHud.sideColor(v) & 0xFFFFFF;
            fill[i] = (Math.abs(v) >= 1 ? 0x52 : 0x24) << 24 | rgb;
        }
        double perBlock = scale / div;   // screen pixels per block
        if (perBlock >= 1) {
            // zoomed in: one rectangle per visible block row
            int zTop = (int) Math.floor(((0 - h * .5) / scale + camZ) * div), zBot = (int) Math.ceil(((h - h * .5) / scale + camZ) * div);
            for (int zb = zTop; zb <= zBot; zb++) {
                int y0 = (int) Math.floor(h * .5 + (zb / div - camZ) * scale), y1 = (int) Math.ceil(h * .5 + ((zb + 1) / div - camZ) * scale);
                if (y1 <= 0 || y0 >= h) continue;
                for (int i = 0; i < n; i++) spanRow(g, spans[i].row(zb), y0, y1, w, camX, scale, div, fill[i]);
            }
        } else {
            // zoomed out: one line per screen row
            for (int y = 0; y < h; y++) {
                int zb = (int) Math.floor(((y + .5 - h * .5) / scale + camZ) * div);
                for (int i = 0; i < n; i++) spanRow(g, spans[i].row(zb), y, y + 1, w, camX, scale, div, fill[i]);
            }
        }
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        for (int i = 0; i < n && i < loops.size(); i++) {
            for (int[] l : loops.get(i)) {
                double[] pts = new double[l.length];
                for (int k = 0; k + 1 < l.length; k += 2) { pts[k] = w * .5 + (l[k] / div - camX) * scale; pts[k + 1] = h * .5 + (l[k + 1] / div - camZ) * scale; }
                c.stroke(pts, true, 1.2, 0xE9E4DC, .85f);
            }
        }
        for (int i = 0; i < n; i++) {
            CompoundTag r = rows.getCompound(i);
            double v = r.getShort("v") / 1000.0, x = w * .5 + (r.getInt("x") / div - camX) * scale, y = h * .5 + (r.getInt("z") / div - camZ) * scale;
            if (x < -20 || x > w + 20 || y < -20 || y > h + 20) continue;
            int rgb = SiegeHud.sideColor(v) & 0xFFFFFF;
            c.fill(SiegeHud.circle(x, y, 7), 0x0A0C0F, .8f);
            c.stroke(SiegeHud.circle(x, y, 7), true, 1.2, rgb, 1f);
            if (Math.abs(v) < 1 && Math.abs(v) > 0.005) c.stroke(SiegeHud.arc(x, y, 9.5, Math.abs(v), v < 0), false, 1.4, rgb, 1f);
        }
        c.end();
        Font font = mc.font;
        for (int i = 0; i < n; i++) {
            CompoundTag r = rows.getCompound(i);
            double v = r.getShort("v") / 1000.0;
            int x = (int) Math.round(w * .5 + (r.getInt("x") / div - camX) * scale), y = (int) Math.round(h * .5 + (r.getInt("z") / div - camZ) * scale);
            if (x < -20 || x > w + 20 || y < -20 || y > h + 20) continue;
            int k = r.getByte("kind");
            String glyph = k == 4 ? r.getString("letter") : k >= 0 && k < SiegeHud.GLYPH.length ? SiegeHud.GLYPH[k] : "?";
            g.drawString(font, glyph, x - font.width(glyph) / 2, y - 4, SiegeHud.sideColor(v), false);
            String name = SiegeHud.sectorName(r);
            if(t.contains("defenseLeft"))name="§c守城 "+(t.getInt("defenseLeft")+59)/60+"分 §f"+name;
            g.drawString(font, name, x - font.width(name) / 2, y + 11, SiegeHud.TEXT, true);
        }
    }

    private static void spanRow(GuiGraphics g, int[] row, int y0, int y1, int w, double camX, double scale, double div, int argb) {
        for (int k = 0; k + 1 < row.length; k += 2) {
            int x0 = (int) Math.floor(w * .5 + (row[k] / div - camX) * scale), x1 = (int) Math.ceil(w * .5 + (row[k + 1] / div - camX) * scale);
            if (x1 <= 0 || x0 >= w) continue;
            g.fill(Math.max(0, x0), Math.max(0, y0), Math.min(w, x1), y1, argb);
        }
    }
}
