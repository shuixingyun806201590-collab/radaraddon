package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** A world-camera filter which reads resolved main color and writes back color only. */
public final class WorldOpticPass {
    private final ResourceLocation resource;
    private PostChain chain;
    private RenderTarget owner;
    private int width, height;
    private boolean failed;

    public WorldOpticPass(String name) {
        resource = new ResourceLocation(RadarAddonMod.MOD_ID, "shaders/post/" + name + ".json");
    }

    public void render(boolean enabled, float partialTick) {
        if (!enabled) {
            reset();
            return;
        }
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (mc.level == null || main == null || main.width < 1 || main.height < 1) return;
        try (WorldRenderState ignored = new WorldRenderState()) {
            try {
                if (owner != main) {
                    closeChain();
                    chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, resource);
                    owner = main;
                }
                if (width != main.width || height != main.height) {
                    chain.resize(main.width, main.height);
                    width = main.width;
                    height = main.height;
                }
                processColor(chain, main, partialTick);
            } catch (Exception e) {
                failed = true;
                closeChain();
                RadarAddonMod.LOGGER.warn("[Optics] Failed to process {}", resource, e);
            }
        }
    }

    /** The final pass writes only to swap. A vanilla PostPass on main also clears its depth. */
    static void processColor(PostChain chain, RenderTarget main, float partialTick) {
        processColor(chain, main, partialTick, null);
    }

    static void processColor(PostChain chain, RenderTarget main, float partialTick,
                             com.yourname.radaraddon.client.eo.EoTgpLayout.Clip clip) {
        RenderSystem.disableScissor();
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        RenderSystem.colorMask(true, true, true, true);
        chain.process(partialTick);
        RenderTarget filtered = chain.getTempTarget("swap");
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, filtered.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
        // Only restrict the final colour copy. The caller's WorldRenderState restores both box and enable.
        if (clip != null) RenderSystem.enableScissor(clip.x(), clip.y(), clip.width(), clip.height());
        GL30.glBlitFramebuffer(0, 0, filtered.viewWidth, filtered.viewHeight, 0, 0, main.viewWidth, main.viewHeight,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }

    public void reset() {
        failed = false;
        if (chain == null) return;
        try (WorldRenderState ignored = new WorldRenderState()) {
            closeChain();
        }
    }

    private void closeChain() {
        PostChain old = chain;
        chain = null;
        owner = null;
        width = height = 0;
        if (old != null) old.close();
    }
}
