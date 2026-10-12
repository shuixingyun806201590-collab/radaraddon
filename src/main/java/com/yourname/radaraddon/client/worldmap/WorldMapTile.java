package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 一张 256² 贴图。L0 另存高度和 chunk 填充位；高层由 L0 折上去。
 */
public final class WorldMapTile {

    public final int lod, rx, rz;
    public final int[] argb = new int[WorldMapCoords.PIXELS];
    @Nullable public final short[] height;
    private final long[] chunkMask = new long[4];
    private boolean gpuDirty = true;
    private boolean diskDirty;
    private boolean content;
    private long lastUseMs;
    @Nullable private NativeImage image;
    @Nullable private DynamicTexture texture;
    @Nullable private ResourceLocation texId;

    WorldMapTile(int lod, int rx, int rz) {
        this.lod = lod;
        this.rx = rx;
        this.rz = rz;
        this.height = lod == 0 ? new short[WorldMapCoords.PIXELS] : null;
        java.util.Arrays.fill(argb, WorldMapSampler.BLANK);
        if (this.height != null) java.util.Arrays.fill(this.height, (short) 64);
        this.lastUseMs = System.currentTimeMillis();
    }

    public long key() {
        return WorldMapCoords.key(lod, rx, rz);
    }

    public void touch() {
        lastUseMs = System.currentTimeMillis();
    }

    public long lastUseMs() {
        return lastUseMs;
    }

    public boolean isDiskDirty() {
        return diskDirty;
    }

    public void markDiskDirty() {
        diskDirty = true;
        gpuDirty = true;
    }

    public void clearDiskDirty() {
        diskDirty = false;
    }

    public boolean chunkFilled(int lcx, int lcz) {
        int i = (lcz << 4) | lcx;
        return (chunkMask[i >> 6] & (1L << (i & 63))) != 0;
    }

    public void markChunkFilled(int lcx, int lcz) {
        int i = (lcz << 4) | lcx;
        chunkMask[i >> 6] |= 1L << (i & 63);
    }

    long[] chunkMask() {
        return chunkMask;
    }

    void setChunkMask(long[] src) {
        System.arraycopy(src, 0, chunkMask, 0, 4);
    }

    public int pixel(int lx, int lz) {
        return argb[lz * WorldMapCoords.TILE + lx];
    }

    public void setPixel(int lx, int lz, int color, int y) {
        int i = lz * WorldMapCoords.TILE + lx;
        argb[i] = color;
        if (height != null) height[i] = (short) y;
        gpuDirty = true;
        diskDirty = true;
        if (!WorldMapSampler.isBlank(color)) content = true;
    }

    public void setArgb(int i, int color) {
        argb[i] = color;
        gpuDirty = true;
        diskDirty = true;
        if (!WorldMapSampler.isBlank(color)) content = true;
    }

    public boolean hasContent() {
        return content;
    }

    void markHasContent() {
        content = true;
    }

    @Nullable
    public ResourceLocation ensureGpu() {
        touch();
        if (texture == null) {
            image = new NativeImage(NativeImage.Format.RGBA, WorldMapCoords.TILE, WorldMapCoords.TILE, false);
            texture = new DynamicTexture(image);
            String path = "worldmap/l" + lod + "/"
                    + (rx < 0 ? "n" : "p") + Math.abs(rx) + "_"
                    + (rz < 0 ? "n" : "p") + Math.abs(rz);
            texId = new ResourceLocation("radaraddon", path);
            Minecraft.getInstance().getTextureManager().register(texId, texture);
            gpuDirty = true;
        }
        if (gpuDirty) {
            upload();
            gpuDirty = false;
        }
        return texId;
    }

    private void upload() {
        if (image == null) return;
        int n = WorldMapCoords.PIXELS;
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            int a = (c >>> 24) & 0xFF;
            int r = (c >>> 16) & 0xFF;
            int g = (c >>> 8) & 0xFF;
            int b = c & 0xFF;
            int x = i % WorldMapCoords.TILE;
            int z = i / WorldMapCoords.TILE;
            image.setPixelRGBA(x, z, (a << 24) | (b << 16) | (g << 8) | r);
        }
        com.yourname.radaraddon.client.ShaderPipelineCompat.aroundTextureUpload(texture::upload);
    }

    public void closeGpu() {
        if (texId != null) {
            Minecraft.getInstance().getTextureManager().release(texId);
            texId = null;
        }
        texture = null;
        image = null;
        gpuDirty = true;
    }
}
