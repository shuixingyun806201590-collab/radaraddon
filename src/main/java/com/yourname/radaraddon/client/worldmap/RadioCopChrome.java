package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/**
 * 战术电台 COP 装饰：顶栏芯片、距离环、罗盘、选中射线、读数板。
 * 顶层类，禁止塞进 Screen / EventBus。
 */
public final class RadioCopChrome {

    public static final int HEADER_H = 26;
    public static final int HIT_R = 22;

    private RadioCopChrome() {}

    public static void drawStatusRail(GuiGraphics g, Font font, int x, int y,
                                      int iff, String callsign, int marks) {
        int px = x;
        px = chip(g, font, px, y, "RADIO", RadarWorkstationUi.MIL_PHOS);
        String iffT = iff <= 0 ? "IFF ----" : String.format("IFF %04d", iff);
        px = chip(g, font, px, y, iffT, iff <= 0 ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS);
        String cs = callsign == null || callsign.isBlank() ? "----" : callsign;
        px = chip(g, font, px, y, cs, RadarWorkstationUi.MIL_TEXT);
        px = chip(g, font, px, y, "MARK " + marks + "/3", RadarWorkstationUi.MIL_TEXT);
        chip(g, font, px, y, "TTL 15m", RadarWorkstationUi.MIL_MUTED);
    }

    public static void drawMapFrame(GuiGraphics g, int mapX, int mapY, int mapW, int mapH) {
        int col = RadarWorkstationUi.MIL_PHOS_DIM;
        g.fill(mapX, mapY, mapX + mapW, mapY + 2, col);
        g.fill(mapX, mapY + mapH - 2, mapX + mapW, mapY + mapH, col);
        g.fill(mapX, mapY, mapX + 2, mapY + mapH, col);
        g.fill(mapX + mapW - 2, mapY, mapX + mapW, mapY + mapH, col);
        int L = 18;
        int ph = RadarWorkstationUi.MIL_PHOS;
        g.fill(mapX, mapY, mapX + L, mapY + 3, ph);
        g.fill(mapX, mapY, mapX + 3, mapY + L, ph);
        g.fill(mapX + mapW - L, mapY, mapX + mapW, mapY + 3, ph);
        g.fill(mapX + mapW - 3, mapY, mapX + mapW, mapY + L, ph);
        g.fill(mapX, mapY + mapH - 3, mapX + L, mapY + mapH, ph);
        g.fill(mapX, mapY + mapH - L, mapX + 3, mapY + mapH, ph);
        g.fill(mapX + mapW - L, mapY + mapH - 3, mapX + mapW, mapY + mapH, ph);
        g.fill(mapX + mapW - 3, mapY + mapH - L, mapX + mapW, mapY + mapH, ph);
    }

    public static void drawRangeAndCompass(GuiGraphics g, Font font, int mapX, int mapY, int mapW, int mapH,
                                            WorldMapView view, double ox, double oz, float yawDeg) {
        if (g == null || view == null) return;
        int[] s = view.worldToScreen(ox, oz, mapX, mapY, mapW, mapH);
        int cx = s[0];
        int cy = s[1];
        int[] rings = {500, 1000, 2000};
        int[] cols = {0xAA3CFF6A, 0x883CFF6A, 0x663CFF6A};
        for (int i = 0; i < rings.length; i++) {
            int m = rings[i];
            int r = (int) Math.round(m * view.pxPerBlock);
            if (r < 20 || r > Math.max(mapW, mapH) + 80) continue;
            ring(g, cx, cy, r, i == 0 ? 2 : 1, cols[i]);
            String lab = m + "m";
            int lx = cx + r + 4;
            int ly = cy - 5;
            if (lx + font.width(lab) < mapX + mapW && ly > mapY && ly < mapY + mapH - 10) {
                g.fill(lx - 2, ly - 1, lx + font.width(lab) + 2, ly + 10, 0xAA050810);
                g.drawString(font, lab, lx, ly, RadarWorkstationUi.MIL_PHOS, false);
            }
        }
        int tickR = 52;
        for (int i = 0; i < 12; i++) {
            double brg = i * 30.0;
            double rad = Math.toRadians(brg);
            double dx = Math.sin(rad);
            double dy = -Math.cos(rad);
            int len = i == 0 ? 16 : (i % 3 == 0 ? 10 : 5);
            int x0 = cx + (int) (dx * (tickR - len));
            int y0 = cy + (int) (dy * (tickR - len));
            int x1 = cx + (int) (dx * tickR);
            int y1 = cy + (int) (dy * tickR);
            thickLine(g, x0, y0, x1, y1, i == 0 ? 2 : 1,
                    i == 0 ? RadarWorkstationUi.MIL_PHOS : 0xAA4A7058);
        }
        g.fill(cx - 6, cy - tickR - 14, cx + 8, cy - tickR - 2, 0xCC050810);
        g.drawString(font, "N", cx - 3, cy - tickR - 12, RadarWorkstationUi.MIL_PHOS, false);
        thickLine(g, cx - 18, cy, cx + 18, cy, 1, 0x553CFF6A);
        thickLine(g, cx, cy - 18, cx, cy + 18, 1, 0x553CFF6A);
        RadioNatoSymbology.drawOwnship(g, cx, cy, yawDeg);
    }

    public static void drawLos(GuiGraphics g, int x0, int y0, int x1, int y1) {
        thickLine(g, x0, y0, x1, y1, 2, RadarWorkstationUi.MIL_AMBER);
    }

    public static void drawHalo(GuiGraphics g, int cx, int cy, int col) {
        ring(g, cx, cy, HIT_R, 2, (col & 0x00FFFFFF) | 0xAA000000);
        ring(g, cx, cy, HIT_R + 4, 1, (col & 0x00FFFFFF) | 0x55000000);
    }

    public static void drawReadout(GuiGraphics g, Font font, int mapX, int mapY, int mapW,
                                    String kind, String name, double x, double y, double z, Vec3 origin) {
        if (g == null || font == null) return;
        int dist = distM(origin, x, z);
        double brg = brgDeg(origin, x, z);
        int px = mapX + mapW - 196;
        int py = mapY + 10;
        g.fill(px, py, px + 188, py + 48, 0xDD050810);
        g.fill(px, py, px + 3, py + 48, RadarWorkstationUi.MIL_AMBER);
        g.drawString(font, kind + "  " + name, px + 8, py + 4, RadarWorkstationUi.MIL_AMBER, false);
        g.drawString(font, String.format("%d m", dist), px + 8, py + 16, RadarWorkstationUi.MIL_PHOS, false);
        g.drawString(font, String.format("%03.0f°", brg), px + 72, py + 16, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, String.format("GRID %d %d   Y %.0f", (int) x, (int) z, y),
                px + 8, py + 30, RadarWorkstationUi.MIL_MUTED, false);
    }

    public static void drawBottomBar(GuiGraphics g, Font font, int mapX, int mapY, int mapW, int mapH,
                                      WorldMapView view, int mouseX, int mouseY) {
        int by = mapY + mapH - 18;
        g.fill(mapX, by - 3, mapX + mapW, mapY + mapH, 0xBB020810);
        int barM = view.pxPerBlock >= 0.2 ? 200 : (view.pxPerBlock >= 0.05 ? 1000 : 4000);
        int barPx = (int) Math.round(barM * view.pxPerBlock);
        int bx = mapX + 8;
        g.fill(bx, by + 10, bx + Math.max(16, barPx), by + 13, RadarWorkstationUi.MIL_PHOS);
        g.drawString(font, barM + " m", bx, by, RadarWorkstationUi.MIL_PHOS, false);
        Vec3 cur = view.screenToWorld(mouseX, mouseY, mapX, mapY, mapW, mapH);
        String grid = cur == null ? "GRID ---- ----" : String.format("GRID %d %d", (int) cur.x, (int) cur.z);
        g.drawString(font, grid, mapX + 78, by, RadarWorkstationUi.MIL_TEXT, false);
        RadioNatoSymbology.drawLegend(g, font, mapX + 196, by);
        g.drawString(font, "右键兵牌", mapX + mapW - 58, by, RadarWorkstationUi.MIL_MUTED, false);
    }

    /** Narrow embedded maps need the same instrument strip without overlapping the legend. */
    public static void drawBottomBar(GuiGraphics g,Font font,int x,int y,int w,int h,
                                      WorldMapView view,int mx,int my,String hint){
        int by=y+h-20;
        g.fill(x,by,x+w,by+20,0xEB020810);
        int meters=1;
        while(meters*view.pxPerBlock<22)meters*=2;
        int length=(int)Math.round(meters*view.pxPerBlock);
        int left=x+7;
        g.fill(left,by+14,left+length,by+16,RadarWorkstationUi.MIL_PHOS);
        g.drawString(font,meters+" m",left,by+3,RadarWorkstationUi.MIL_PHOS,false);
        var cur=view.screenToWorld(mx,my,x,y,w,h);
        String grid=cur==null?"GRID --":"GRID "+(int)Math.floor(cur.x)+" "+(int)Math.floor(cur.z);
        left+=52;
        g.drawString(font,font.plainSubstrByWidth(grid,Math.max(0,w-63)),left,by+5,RadarWorkstationUi.MIL_TEXT,false);
        left+=font.width(grid)+12;
        int right=x+w-8;
        if(left+font.width(hint)<right){
            right-=font.width(hint);
            g.drawString(font,hint,right,by+5,RadarWorkstationUi.MIL_MUTED,false);
        }
        if(right-left>=136)RadioNatoSymbology.drawLegend(g,font,left,by+3);
    }

    public static int distM(Vec3 origin, double x, double z) {
        if (origin == null) return 0;
        double dx = x - origin.x;
        double dz = z - origin.z;
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    public static double brgDeg(Vec3 origin, double x, double z) {
        if (origin == null) return 0;
        double dx = x - origin.x;
        double dz = z - origin.z;
        return (Math.toDegrees(Math.atan2(-dx, dz)) + 360.0) % 360.0;
    }

    public static String netLine(String callsign, String slug, int dist, double brg) {
        String cs = RadioNatoSymbology.displayLabel(callsign);
        String ship = slug == null || slug.isBlank() ? "" : " " + slug;
        return String.format("%s  %dm %03.0f°%s", cs, dist, brg, ship);
    }

    public static void fillDisc(GuiGraphics g, int cx, int cy, int r, int col) {
        if (g == null || r < 1) return;
        for (int y = -r; y <= r; y++) {
            int w = (int) Math.round(Math.sqrt((double) r * r - (double) y * y));
            if (w < 0) continue;
            g.fill(cx - w, cy + y, cx + w + 1, cy + y + 1, col);
        }
    }

    /** 扫描线圆环带。O(r)，给 HUD 轮盘用；不要逐像素扇区。 */
    public static void fillAnnulus(GuiGraphics g, int cx, int cy, int rIn, int rOut, int col) {
        if (g == null) return;
        int ro = Math.max(1, Math.max(rIn, rOut));
        int ri = Math.max(0, Math.min(rIn, rOut));
        int ro2 = ro * ro;
        int ri2 = ri * ri;
        for (int y = -ro; y <= ro; y++) {
            int y2 = y * y;
            if (y2 > ro2) continue;
            int xo = (int) Math.round(Math.sqrt((double) ro2 - y2));
            if (y2 >= ri2) {
                g.fill(cx - xo, cy + y, cx + xo + 1, cy + y + 1, col);
            } else {
                int xi = (int) Math.round(Math.sqrt((double) ri2 - y2));
                g.fill(cx - xo, cy + y, cx - xi, cy + y + 1, col);
                g.fill(cx + xi + 1, cy + y, cx + xo + 1, cy + y + 1, col);
            }
        }
    }

    public static void fillAnnulusWedge(GuiGraphics g, int cx, int cy, int rIn, int rOut,
                                         double a0, double a1, int col) {
        if (g == null) return;
        int ro = Math.max(1, Math.max(rIn, rOut));
        int ri = Math.max(0, Math.min(rIn, rOut));
        double span = a1 - a0;
        if (span < 1e-4) return;
        int steps = Math.min(36, Math.max(8, (int) Math.ceil(Math.abs(span) * ro / 8.0)));
        int thick = Math.max(3, (int) Math.ceil(Math.abs(span) * ro / steps));
        for (int i = 0; i <= steps; i++) {
            double a = a0 + span * i / (double) steps;
            int x0 = cx + (int) Math.round(Math.cos(a) * ri);
            int y0 = cy + (int) Math.round(Math.sin(a) * ri);
            int x1 = cx + (int) Math.round(Math.cos(a) * ro);
            int y1 = cy + (int) Math.round(Math.sin(a) * ro);
            thickLine(g, x0, y0, x1, y1, thick, col);
        }
    }

    public static void ring(GuiGraphics g, int cx, int cy, int r, int thick, int col) {
        if (r < 2) return;
        int n = Math.min(96, Math.max(28, r / 6));
        int t = Math.max(1, thick);
        for (int i = 0; i < n; i++) {
            double a = (Math.PI * 2 * i) / n;
            int x = cx + (int) Math.round(Math.cos(a) * r);
            int y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x - t, y - t, x + t + 1, y + t + 1, col);
        }
    }

    public static void dashedCircle(GuiGraphics g, int cx, int cy, int r, int col) {
        ring(g, cx, cy, r, 1, col);
    }

    public static void dashedLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        thickLine(g, x0, y0, x1, y1, 2, col);
    }

    public static void thickLine(GuiGraphics g, int x0, int y0, int x1, int y1, int thick, int col) {
        int dx = x1 - x0, dy = y1 - y0;
        int span = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        int step = Math.max(1, thick);
        int t = Math.max(1, thick);
        for (int i = 0; i <= span; i += step) {
            int x = x0 + dx * i / span;
            int y = y0 + dy * i / span;
            g.fill(x - t, y - t, x + t + 1, y + t + 1, col);
        }
    }

    public static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        thickLine(g, x0, y0, x1, y1, 1, col);
    }

    private static int chip(GuiGraphics g, Font font, int x, int y, String t, int col) {
        int tw = font.width(t);
        g.fill(x, y, x + tw + 12, y + 14, 0xDD0A1610);
        g.fill(x, y, x + 3, y + 14, col);
        g.drawString(font, t, x + 5, y + 3, col, false);
        return x + tw + 16;
    }
}
