package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.siege.SiegeSpans;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * PL-016 S2 (user 11-06: sectors are tiled polygons, "只能在xearosmap上显示"): the besieged town's sectors on the Xaero world map -
 * each sector filled in its side's colour (amber when contested), its block-stepped outline, and at its seed a small disc with its
 * glyph, a progress arc and its name. Called only from the Xaero GuiMap overlay (StrikeZoneXaeroOverlay), with the same camera
 * arguments as CampaignClient.paint; never on the HUD or the mod's own map. Client only; top-level (render path).
 */
public final class SiegeXaeroLayer {
    private SiegeXaeroLayer() {}

    private static int[] fill=new int[0], anchors=new int[0];

    static int color(CompoundTag sector) {
        int status=sector.getByte("status");
        if (status==SiegeCapture.CONTESTED || status==SiegeCapture.LOSING || status==SiegeCapture.CAPTURING)
            return 0xD4943A;
        return switch (sector.getByte("holder")) {
            case SiegeCapture.FOE -> 0x9E443B;
            case SiegeCapture.OURS -> 0x4E86B8;
            default -> 0xD4943A;
        };
    }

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
        if (n>fill.length) {
            fill=new int[n];
            anchors=new int[n];
        }
        for (int i = 0; i < n; i++) {
            int rgb=color(rows.getCompound(i));
            fill[i]=(rgb==0x9E443B ? 0x2a000000 : 0x39000000) | rgb;
        }
        double perBlock = scale / div;   // screen pixels per block
        g.drawManaged(() -> {
            if (perBlock >= 1) {
                // zoomed in: one rectangle per visible block row
                int zTop = (int) Math.floor(((0 - h * .5) / scale + camZ) * div), zBot = (int) Math.ceil(((h - h * .5) / scale + camZ) * div);
                for (int zb = zTop; zb <= zBot; zb++) {
                    int y0 = (int) Math.round(h * .5 + (zb / div - camZ) * scale), y1 = (int) Math.round(h * .5 + ((zb + 1) / div - camZ) * scale);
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
        });
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        var labels=XaeroLabels.current();
        c.begin();
        try {
            // Shared boundaries are intentionally faint. Stream projected segments, never allocate a loop per frame.
            if (perBlock>=.055) for (int i=0;i<n && i<loops.size();i++) {
                for (int[] loop:loops.get(i)) {
                    for (int a=0,b=loop.length-2;a+1<loop.length;b=a,a+=2) {
                        double x0=w*.5+(loop[b]/div-camX)*scale, y0=h*.5+(loop[b+1]/div-camZ)*scale;
                        double x1=w*.5+(loop[a]/div-camX)*scale, y1=h*.5+(loop[a+1]/div-camZ)*scale;
                        if (Math.max(x0,x1)<0 || Math.min(x0,x1)>w || Math.max(y0,y1)<0 || Math.min(y0,y1)>h) continue;
                        c.mapLine(x0,y0,x1,y1,.7,0xe1e3dc,.28f);
                    }
                }
            }
            for (int i=0;i<n;i++) {
                var r=rows.getCompound(i);
                double x=w*.5+(r.getInt("x")/div-camX)*scale, y=h*.5+(r.getInt("z")/div-camZ)*scale;
                anchors[i]=-1;
                if (x<0 || x>w || y<0 || y>h) continue;
                // At regional scale a cluster of sector names collapses to the town / defence marker.
                if (perBlock<.055 && (labels.activeSiege || i!=0)) continue;
                int pos=labels.badge((int)Math.round(x),(int)Math.round(y),10);
                if (pos<0) continue;
                anchors[i]=pos;
                int bx=labels.x(pos),by=labels.y(pos);
                if (Math.abs(bx-x)>1 || Math.abs(by-y)>1) c.mapLine(x,y,bx,by,.85,0xe3e8e7,.68f);
                double v=r.getShort("v")/1000.0;
                int rgb=color(r);
                double[] disc=SiegeHud.circle(bx,by,7);
                c.fill(disc,0x0a0c0f,.88f);
                c.stroke(disc,true,1.2,rgb,1f);
                if (Math.abs(v)<1 && Math.abs(v)>.005)
                    c.stroke(SiegeHud.arc(bx,by,9.5,Math.abs(v),v<0),false,1.4,rgb,1f);
            }
        } finally {
            c.end();
        }
        Font font=mc.font;
        for (int i=0;i<n;i++) {
            int pos=anchors[i];
            if (pos<0) continue;
            var r=rows.getCompound(i);
            int k=r.getByte("kind"),x=labels.x(pos),y=labels.y(pos);
            String glyph=k==4 ? r.getString("letter") : k>=0 && k<SiegeHud.GLYPH.length ? SiegeHud.GLYPH[k] : "?";
            g.drawString(font,glyph,x-font.width(glyph)/2,y-4,0xfff0f3f6,false);
            String name=perBlock<.055 ? "交战中" : SiegeHud.sectorName(r);
            if (t.contains("defenseLeft") && !labels.activeSiege && i==0) name="守城 "+(t.getInt("defenseLeft")+59)/60+"分 · "+name;
            labels.priority(g,font,name,x,y,19);
        }
    }

    private static void spanRow(GuiGraphics g, int[] row, int y0, int y1, int w, double camX, double scale, double div, int argb) {
        for (int k = 0; k + 1 < row.length; k += 2) {
            int x0 = (int) Math.round(w * .5 + (row[k] / div - camX) * scale), x1 = (int) Math.round(w * .5 + (row[k + 1] / div - camX) * scale);
            if (x1 <= x0 || x1 <= 0 || x0 >= w) continue;
            g.fill(Math.max(0, x0), Math.max(0, y0), Math.min(w, x1), y1, argb);
        }
    }
}
