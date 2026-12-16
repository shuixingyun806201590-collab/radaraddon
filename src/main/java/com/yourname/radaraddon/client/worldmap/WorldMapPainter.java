package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Resident terrain only. Coarse coverage stays visible through unsurveyed fine pixels. */
public final class WorldMapPainter {
    private static final int MAX_TILE_PROBES = 96;
    private static final int UNKNOWN = 0xFF101D27;

    private WorldMapPainter() {}

    public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        draw(g,x,y,w,h,view,null);
    }
    static void draw(GuiGraphics g,int x,int y,int w,int h,WorldMapView view,RadioTerrain style) {
        if (w <= 0 || h <= 0) return;
        if(style!=null && style.tactical)style.begin();
        g.enableScissor(x, y, x + w, y + h);
        try {
            g.fill(x, y, x + w, y + h, UNKNOWN);
            if (view == null || !view.valid()) return;
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            WorldMapEngine eng = WorldMapEngine.INSTANCE;
            int preferred = view.chooseLod(w, h);
            double left = view.camX - w * 0.5 / view.pxPerBlock;
            double top = view.camZ - h * 0.5 / view.pxPerBlock;
            double right = view.camX + w * 0.5 / view.pxPerBlock;
            double bottom = view.camZ + h * 0.5 / view.pxPerBlock;
            int probes = 0;
            // Transparent unknown pixels preserve the lower-resolution coverage underneath.
            for (int lod = WorldMapCoords.MAX_LOD; lod >= preferred && probes < MAX_TILE_PROBES; lod--) {
                int span = WorldMapCoords.span(lod);
                int tx0 = WorldMapCoords.tile(Mth.floor(left), lod);
                int tz0 = WorldMapCoords.tile(Mth.floor(top), lod);
                int tx1 = WorldMapCoords.tile(Mth.floor(right), lod);
                int tz1 = WorldMapCoords.tile(Mth.floor(bottom), lod);
                for (int tz = tz0; tz <= tz1 && probes < MAX_TILE_PROBES; tz++) {
                    for (int tx = tx0; tx <= tx1 && probes < MAX_TILE_PROBES; tx++) {
                        probes++;
                        blitTile(g, eng, lod, tx, tz, span, x, y, w, h, view,style);
                    }
                }
            }
            if(style==null || style.grid)drawGrid(g,x,y,w,h,view,style!=null);
        } finally {
            g.disableScissor();
        }
    }

    private static void blitTile(GuiGraphics g, WorldMapEngine eng, int lod, int tx, int tz,
                                 int span, int x, int y, int w, int h, WorldMapView view,RadioTerrain style) {
        WorldMapTile tile = eng.peekResident(lod, tx, tz);
        if (tile == null || !tile.hasContent()) return;
        // Adjacent edges share rounding, avoiding one-pixel gaps at fractional zoom.
        double wx0 = (double) tx * span;
        double wz0 = (double) tz * span;
        int sx = x + (int) Math.round((wx0 - view.camX) * view.pxPerBlock + w * 0.5);
        int sy = y + (int) Math.round((wz0 - view.camZ) * view.pxPerBlock + h * 0.5);
        int ex = x + (int) Math.round((wx0 + span - view.camX) * view.pxPerBlock + w * 0.5);
        int ey = y + (int) Math.round((wz0 + span - view.camZ) * view.pxPerBlock + h * 0.5);
        if (ex <= x || ey <= y || sx >= x + w || sy >= y + h || ex <= sx || ey <= sy) return;
        boolean shaded=style!=null && style.tactical;
        ResourceLocation id=shaded?style.texture(tile):tile.ensureGpu();
        // Reuse a previously uploaded colour tile while its first tactical pass is pending.
        // Do not spend the terrain upload budget twice on a cold GPS.
        if(id==null && shaded){id=tile.residentTexture();shaded=false;}
        if(id==null)return;
        int size=shaded?RadioRelief.side(lod):WorldMapCoords.TILE;
        g.blit(id,sx,sy,ex-sx,ey-sy,0f,0f,size,size,size,size);
    }

    private static void drawGrid(GuiGraphics g, int x, int y, int w, int h, WorldMapView view,boolean radio) {
        double step = WorldMapPresentation.rulerMeters(view.pxPerBlock,radio?96:150);
        int color=radio?0x24cde6d3:0x2465A0AD;
        if (step <= 0) return;
        double left = view.camX - w * 0.5 / view.pxPerBlock;
        double top = view.camZ - h * 0.5 / view.pxPerBlock;
        double firstX = Math.ceil(left / step) * step;
        double firstZ = Math.ceil(top / step) * step;
        // Fixed bounds protect accidentally oversized GUI rectangles too.
        for (int i = 0; i < 96; i++) {
            int sx = x + (int) Math.round((firstX + i * step - view.camX) * view.pxPerBlock + w * 0.5);
            if (sx >= x + w) break;
            if (sx >= x) g.fill(sx, y, sx + 1, y + h, color);
        }
        for (int i = 0; i < 96; i++) {
            int sy = y + (int) Math.round((firstZ + i * step - view.camZ) * view.pxPerBlock + h * 0.5);
            if (sy >= y + h) break;
            if (sy >= y) g.fill(x, sy, x + w, sy + 1, color);
        }
    }
}
