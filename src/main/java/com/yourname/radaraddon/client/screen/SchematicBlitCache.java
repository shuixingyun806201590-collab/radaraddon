package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把图纸像素烘焙成一张 GL 贴图，每帧一次 blit 代替成千上万次 fill。
 * 观感：最近邻放大，透明处仍露纸色。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class SchematicBlitCache {

    private static final int MAX_SLOTS = 32;
    private static int nextId;

    private static final Map<GpuKey, Slot> SLOTS = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<GpuKey, Slot> eldest) {
            if (size() <= MAX_SLOTS) return false;
            eldest.getValue().release();
            return true;
        }
    };

    private SchematicBlitCache() {}

    public record GpuKey(int argbId, int argbLen, int elevId, int layerId,
                         int mask, boolean overlay, int hiElev, int gw, int gh) {}

    public static final class Slot {
        final ResourceLocation id;
        final DynamicTexture tex;
        final NativeImage image;
        final int gw;
        final int gh;
        int minC, maxC, minR, maxR;
        boolean blank = true;

        Slot(int gw, int gh) {
            this.gw = gw;
            this.gh = gh;
            this.image = new NativeImage(NativeImage.Format.RGBA, gw, gh, false);
            this.tex = new DynamicTexture(this.image);
            this.tex.setFilter(false, false);
            this.id = new ResourceLocation("radaraddon", "dynamic/schem_" + (nextId++));
            Minecraft.getInstance().getTextureManager().register(this.id, this.tex);
        }

        void release() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.getTextureManager().release(id);
        }

        public void setPixelArgb(int x, int y, int argb) {
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;
            image.setPixelRGBA(x, y, (a << 24) | (b << 16) | (g << 8) | r);
        }

        void clearTransparent() {
            for (int y = 0; y < gh; y++) {
                for (int x = 0; x < gw; x++) {
                    image.setPixelRGBA(x, y, 0);
                }
            }
        }

        public void upload() {
            tex.upload();
            tex.setFilter(false, false);
        }
    }

    public static Slot getIfPresent(GpuKey key) {
        return SLOTS.get(key);
    }

    public static Slot obtain(GpuKey key, int gw, int gh) {
        Slot s = SLOTS.get(key);
        if (s != null && s.gw == gw && s.gh == gh) return s;
        if (s != null) {
            SLOTS.remove(key);
            s.release();
        }
        s = new Slot(gw, gh);
        SLOTS.put(key, s);
        return s;
    }

    public static boolean contains(GpuKey key) {
        return SLOTS.containsKey(key);
    }

    public static void blitContent(GuiGraphics g, Slot s, int destX, int destY, int destW, int destH, float alpha) {
        if (s == null || s.blank || destW < 1 || destH < 1) return;
        int u = s.minC;
        int v = s.minR;
        int uw = s.maxC - s.minC + 1;
        int vh = s.maxR - s.minR + 1;
        if (uw < 1 || vh < 1) return;
        float a = Mth.clamp(alpha, 0f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, a);
        g.blit(s.id, destX, destY, destW, destH, (float) u, (float) v, uw, vh, s.gw, s.gh);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    public static void clear() {
        for (Slot s : SLOTS.values()) s.release();
        SLOTS.clear();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
