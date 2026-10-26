package com.yourname.radaraddon.client.worldmap;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 可复用视角：平移 / 缩放 / 屏幕↔世界。墙屏以后直接拿这块。 */
public final class WorldMapView {

    public double camX;
    public double camZ;
    /** 屏幕像素 / 方块。1 = 满分辨率。 */
    public double pxPerBlock = 0.5;

    public void center(double x, double z) {
        if (Double.isFinite(x) && Double.isFinite(z)) {
            camX = x;
            camZ = z;
        }
    }

    public void panPixels(double dx, double dy) {
        if (!valid() || !Double.isFinite(dx) || !Double.isFinite(dy)) return;
        camX -= dx / pxPerBlock;
        camZ -= dy / pxPerBlock;
    }

    public void zoomAt(double mx, double my, int mapX, int mapY, int mapW, int mapH, double factor) {
        if (!valid() || !Double.isFinite(factor) || factor <= 0) return;
        Vec3 before = screenToWorld(mx, my, mapX, mapY, mapW, mapH);
        pxPerBlock = Mth.clamp(pxPerBlock * factor, 0.008, 8.0);
        if (before == null) return;
        Vec3 after = screenToWorld(mx, my, mapX, mapY, mapW, mapH);
        if (after == null) return;
        camX += before.x - after.x;
        camZ += before.z - after.z;
    }

    public int chooseLod() {
        int lod = 0;
        while (lod < WorldMapCoords.MAX_LOD && (WorldMapCoords.TILE << lod) * pxPerBlock < 140) {
            lod++;
        }
        return lod;
    }

    /** A very large panel must not turn one render into hundreds of tile lookups. */
    public int chooseLod(int width, int height) {
        int lod = chooseLod();
        while (lod < WorldMapCoords.MAX_LOD) {
            double pixels = WorldMapCoords.span(lod) * pxPerBlock;
            double tiles = (Math.ceil(Math.max(0, width) / pixels) + 1)
                    * (Math.ceil(Math.max(0, height) / pixels) + 1);
            if (tiles <= 48) break;
            lod++;
        }
        return lod;
    }

    public boolean valid() {
        return Double.isFinite(camX) && Double.isFinite(camZ)
                && Double.isFinite(pxPerBlock) && pxPerBlock > 0;
    }

    public Vec3 screenToWorld(double mx, double my, int mapX, int mapY, int mapW, int mapH) {
        if (!valid() || !Double.isFinite(mx) || !Double.isFinite(my) || mapW <= 0 || mapH <= 0) return null;
        if (mx < mapX || my < mapY || mx >= mapX + mapW || my >= mapY + mapH) return null;
        double wx = camX + (mx - (mapX + mapW * 0.5)) / pxPerBlock;
        double wz = camZ + (my - (mapY + mapH * 0.5)) / pxPerBlock;
        return new Vec3(wx, WorldMapEngine.INSTANCE.heightAt(Mth.floor(wx), Mth.floor(wz)), wz);
    }

    public int[] worldToScreen(double wx, double wz, int mapX, int mapY, int mapW, int mapH) {
        int sx = mapX + (int) Math.round((wx - camX) * pxPerBlock + mapW * 0.5);
        int sy = mapY + (int) Math.round((wz - camZ) * pxPerBlock + mapH * 0.5);
        return new int[]{sx, sy};
    }

    public void worldToScreenF(double wx, double wz, int mapX, int mapY, int mapW, int mapH, float[] out) {
        out[0] = (float) (mapX + (wx - camX) * pxPerBlock + mapW * 0.5);
        out[1] = (float) (mapY + (wz - camZ) * pxPerBlock + mapH * 0.5);
    }
}
