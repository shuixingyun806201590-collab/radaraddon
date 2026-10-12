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
        camX = x;
        camZ = z;
    }

    public void panPixels(double dx, double dy) {
        camX -= dx / pxPerBlock;
        camZ -= dy / pxPerBlock;
    }

    public void zoomAt(double mx, double my, int mapX, int mapY, int mapW, int mapH, double factor) {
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

    public Vec3 screenToWorld(double mx, double my, int mapX, int mapY, int mapW, int mapH) {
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
