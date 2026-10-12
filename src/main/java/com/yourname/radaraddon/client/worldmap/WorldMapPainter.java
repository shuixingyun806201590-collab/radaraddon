package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** 把当前视角下的 LOD 贴图 blit 到矩形。 */
public final class WorldMapPainter {

    private WorldMapPainter() {}

    public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        int lod = view.chooseLod();
        int span = WorldMapCoords.span(lod);
        double left = view.camX - (w * 0.5) / view.pxPerBlock;
        double top = view.camZ - (h * 0.5) / view.pxPerBlock;
        double right = view.camX + (w * 0.5) / view.pxPerBlock;
        double bottom = view.camZ + (h * 0.5) / view.pxPerBlock;
        int tx0 = WorldMapCoords.tile(Mth.floor(left), lod);
        int tz0 = WorldMapCoords.tile(Mth.floor(top), lod);
        int tx1 = WorldMapCoords.tile(Mth.floor(right), lod);
        int tz1 = WorldMapCoords.tile(Mth.floor(bottom), lod);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        g.enableScissor(x, y, x + w, y + h);
        try {
            WorldMapEngine eng = WorldMapEngine.INSTANCE;
            for (int tz = tz0; tz <= tz1; tz++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    if (!blitTile(g, eng, lod, tx, tz, span, x, y, w, h, view) && lod > 0) {
                        int childSpan = span >> 1;
                        blitTile(g, eng, lod - 1, tx * 2, tz * 2, childSpan, x, y, w, h, view);
                        blitTile(g, eng, lod - 1, tx * 2 + 1, tz * 2, childSpan, x, y, w, h, view);
                        blitTile(g, eng, lod - 1, tx * 2, tz * 2 + 1, childSpan, x, y, w, h, view);
                        blitTile(g, eng, lod - 1, tx * 2 + 1, tz * 2 + 1, childSpan, x, y, w, h, view);
                    }
                }
            }
            drawGrid(g, x, y, w, h, view);
        } finally {
            g.disableScissor();
        }
    }

    private static boolean blitTile(GuiGraphics g, WorldMapEngine eng, int lod, int tx, int tz,
                                    int span, int x, int y, int w, int h, WorldMapView view) {
        WorldMapTile tile = eng.peekResident(lod, tx, tz);
        if (tile == null || !tile.hasContent()) return false;
        ResourceLocation id = tile.ensureGpu();
        if (id == null) return false;
        double wx0 = (double) tx * span;
        double wz0 = (double) tz * span;
        int sx = x + (int) Math.round((wx0 - view.camX) * view.pxPerBlock + w * 0.5);
        int sy = y + (int) Math.round((wz0 - view.camZ) * view.pxPerBlock + h * 0.5);
        int dw = Math.max(1, (int) Math.round(span * view.pxPerBlock));
        int dh = Math.max(1, (int) Math.round(span * view.pxPerBlock));
        if (sx + dw < x || sy + dh < y || sx > x + w || sy > y + h) return true;
        g.blit(id, sx, sy, dw, dh, 0f, 0f, WorldMapCoords.TILE, WorldMapCoords.TILE,
                WorldMapCoords.TILE, WorldMapCoords.TILE);
        return true;
    }

    private static void drawGrid(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        if (view.pxPerBlock < 0.08) return;
        int step = view.pxPerBlock >= 0.4 ? WorldMapCoords.TILE : WorldMapCoords.span(1);
        int x0 = (int) Math.floor((view.camX - w * 0.5 / view.pxPerBlock) / step) * step;
        int z0 = (int) Math.floor((view.camZ - h * 0.5 / view.pxPerBlock) / step) * step;
        int x1 = (int) Math.ceil((view.camX + w * 0.5 / view.pxPerBlock) / step) * step;
        int z1 = (int) Math.ceil((view.camZ + h * 0.5 / view.pxPerBlock) / step) * step;
        int col = view.pxPerBlock >= 0.4 ? 0x223CFF6A : 0x153CFF6A;
        for (int wx = x0; wx <= x1; wx += step) {
            int sx = x + (int) Math.round((wx - view.camX) * view.pxPerBlock + w * 0.5);
            if (sx < x || sx > x + w) continue;
            g.fill(sx, y, sx + 1, y + h, col);
        }
        for (int wz = z0; wz <= z1; wz += step) {
            int sy = y + (int) Math.round((wz - view.camZ) * view.pxPerBlock + h * 0.5);
            if (sy < y || sy > y + h) continue;
            g.fill(x, sy, x + w, sy + 1, col);
        }
    }
}
