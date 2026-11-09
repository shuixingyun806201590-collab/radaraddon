package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.company.strike.StrikePhotoCodec;
import com.yourname.radaraddon.company.strike.StrikePhotoPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * STRIKE-1 侦察照片：解码 → 调色（颗粒/暗角）→ 动态贴图。顶层类，禁止塞进 Screen。
 * 也缓存电台快照里收到的照片字节（轻量同步不带字节时用）。
 */
public final class ReconPhotoTextures {

    private static final int MAX_TEXTURES = 8;
    private static final Map<UUID, ReconPhotoTextureEntry> TEX = new HashMap<>();
    private static final Map<UUID, byte[]> BYTES = new HashMap<>();

    private ReconPhotoTextures() {}

    public static void remember(UUID key, byte[] packed) {
        if (key == null || packed == null || packed.length == 0) return;
        if (BYTES.size() >= 16 && !BYTES.containsKey(key)) BYTES.clear();
        BYTES.put(key, packed);
    }

    public static byte[] bytes(UUID key) {
        return key == null ? null : BYTES.get(key);
    }

    /** 照片贴图，坏数据返回 null。 */
    public static ResourceLocation texture(UUID key, byte[] packed, long seed) {
        if (key == null || packed == null || packed.length == 0) return null;
        int hash = Arrays.hashCode(packed);
        ReconPhotoTextureEntry e = TEX.get(key);
        if (e != null && e.hash == hash) {
            e.used = System.nanoTime();
            return e.id;
        }
        byte[] idx = StrikePhotoCodec.decode(packed);
        if (idx == null) return null;
        int size = (int) Math.round(Math.sqrt(idx.length));
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int c = StrikePhotoPalette.argb(idx[y * size + x], x, y, size, seed);
                img.setPixelRGBA(x, y, (c & 0xff00ff00) | ((c >>> 16) & 255) | ((c & 255) << 16));
            }
        }
        if (e != null) {
            TEX.remove(key);
            Minecraft.getInstance().getTextureManager().release(e.id);
        }
        evict();
        DynamicTexture tex = new DynamicTexture(img);
        ResourceLocation id = new ResourceLocation("radaraddon", "dynamic/recon_photo_" + key.toString().replace("-", ""));
        Minecraft.getInstance().getTextureManager().register(id, tex);
        ReconPhotoTextureEntry ne = new ReconPhotoTextureEntry(id, tex, hash, size);
        ne.used = System.nanoTime();
        TEX.put(key, ne);
        return id;
    }

    private static void evict() {
        while (TEX.size() >= MAX_TEXTURES) {
            UUID oldest = null;
            long t = Long.MAX_VALUE;
            for (Map.Entry<UUID, ReconPhotoTextureEntry> me : TEX.entrySet()) {
                if (me.getValue().used < t) { t = me.getValue().used; oldest = me.getKey(); }
            }
            if (oldest == null) return;
            ReconPhotoTextureEntry e = TEX.remove(oldest);
            Minecraft.getInstance().getTextureManager().release(e.id);
        }
    }

    /** 断开连接/换世界时调用。 */
    public static void clear() {
        for (Iterator<ReconPhotoTextureEntry> it = TEX.values().iterator(); it.hasNext(); ) {
            ReconPhotoTextureEntry e = it.next();
            Minecraft.getInstance().getTextureManager().release(e.id);
            it.remove();
        }
        BYTES.clear();
    }
}
