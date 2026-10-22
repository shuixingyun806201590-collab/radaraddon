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
        // Re-sampling the same ground used to dirty the tile every pass: a GPU re-upload and a disk write for nothing.
        if (argb[i] == color && (height == null || height[i] == (short) y)) return;
        argb[i] = color;
        if (height != null) height[i] = (short) y;
        gpuDirty = true;
        diskDirty = true;
        if (!WorldMapSampler.isBlank(color)) content = true;
    }

    public void setArgb(int i, int color) {
        if (argb[i] == color) return;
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

    /** Tile uploads allowed per ~frame: a map panel full of new or changed tiles used to upload them all in one frame (HUD spikes). */
    private static final int UPLOADS_PER_FRAME = 3;
    private static long uploadWindowNs;
    private static int uploadsInWindow;

    private static boolean uploadAllowed() {
        long now = System.nanoTime();
        if (now - uploadWindowNs > 12_000_000L) {
            uploadWindowNs = now;
            uploadsInWindow = 0;
        }
        return uploadsInWindow++ < UPLOADS_PER_FRAME;
    }

    /** Texture of this tile; null while it waits for its first upload (the painter falls back to finer tiles or leaves it blank). */
    @Nullable
    public ResourceLocation ensureGpu() {
        touch();
        if (gpuDirty && !uploadAllowed()) return texture == null ? null : texId;   // stale for a frame or two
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
        int t = WorldMapCoords.TILE, i = 0;
        for (int z = 0; z < t; z++) {
            for (int x = 0; x < t; x++, i++) {
                int c = argb[i];   // ARGB -> ABGR (NativeImage)
                image.setPixelRGBA(x, z, (c & 0xFF00FF00) | ((c >>> 16) & 0xFF) | ((c & 0xFF) << 16));
            }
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
