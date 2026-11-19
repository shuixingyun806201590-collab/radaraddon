package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.CrewSightRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * User 11-19 ("这个炮镜效果也不行": the round field's edge was a stair-stepped circle of row fills): the crew sight's round field
 * as one high-resolution alpha mask ({@link CrewSightRules#maskAlpha}: clear inside, a smooth dark rim, black outside, the edge
 * blended over about a pixel) drawn with linear filtering, so the circle is smooth at any size; black fills outside its square.
 * Made once on first use (client, render thread). Client only. Top-level.
 */
public final class CrewSightMask {
    private CrewSightMask() {}

    /** Mask texture size (pixels; square). */
    static final int SIZE = 1024;
    static final ResourceLocation ID = new ResourceLocation(RadarAddonMod.MOD_ID, "crew_sight_mask");
    private static boolean made, failed;

    private static boolean make() {
        if (made || failed) return made;
        try {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, SIZE, SIZE, false);
            double c = (SIZE - 1) / 2.0, r = SIZE / 2.0 - 2, soft = 1.5 / r;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    double d = Math.sqrt((x - c) * (x - c) + (y - c) * (y - c)) / r;
                    int a = (int) Math.round(CrewSightRules.maskAlpha(d, soft) * 255);
                    img.setPixelRGBA(x, y, a << 24);                        // black (ABGR), alpha only
                }
            }
            DynamicTexture tex = new DynamicTexture(img);
            tex.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(ID, tex);
            made = true;
        } catch (RuntimeException | LinkageError ex) {
            failed = true;
            RadarAddonMod.LOGGER.warn("[CREW] crew sight mask texture could not be made - the plain field edge is used", ex);
        }
        return made;
    }

    /**
     * The round field of diameter {@code d} (GUI units) centred on the screen: the mask in its square, black outside it.
     * False if the mask could not be made (the caller draws its plain edge).
     */
    public static boolean draw(GuiGraphics g, int d) {
        if (!make()) return false;
        int w = g.guiWidth(), h = g.guiHeight();
        int x0 = w / 2 - d / 2, y0 = h / 2 - d / 2, x1 = x0 + d, y1 = y0 + d;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(ID, x0, y0, d, d, 0, 0, SIZE, SIZE, SIZE, SIZE);
        if (x0 > 0) g.fill(0, 0, x0, h, 0xFF000000);
        if (x1 < w) g.fill(x1, 0, w, h, 0xFF000000);
        if (y0 > 0) g.fill(Math.max(0, x0), 0, Math.min(w, x1), y0, 0xFF000000);
        if (y1 < h) g.fill(Math.max(0, x0), y1, Math.min(w, x1), h, 0xFF000000);
        return true;
    }
}
