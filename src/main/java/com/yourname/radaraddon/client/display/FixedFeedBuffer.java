package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** A read-only GUI texture view over an independently sized sensor framebuffer. */
final class FixedFeedBuffer extends AbstractTexture {
    private final ResourceLocation id;
    private final int width, height;
    private TextureTarget target;
    private boolean valid;

    FixedFeedBuffer(ResourceLocation id, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
    }

    void copy(RenderTarget main) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null) target = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        int w = main.viewWidth, h = main.viewHeight;
        long cw = Math.min(w, (long)h * width / height);
        long ch = Math.min(h, (long)w * height / width);
        int x = (w-(int)cw)/2, y = (h-(int)ch)/2;
        blit(main, target, x, y, x+(int)cw, y+(int)ch, GL11.GL_LINEAR);
        if (mc.getTextureManager().getTexture(id, null) != this) mc.getTextureManager().register(id, this);
        valid = true;
    }

    /** Called in a WorldRenderState scope. Neither framebuffer is bound to zero or resized. */
    static void blit(RenderTarget src, RenderTarget dst, int x0, int y0, int x1, int y1, int filter) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
        int previous = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        // A pack may have changed scissoring directly. Leave both Minecraft's state
        // cache and the actual caller state untouched by this bounded GL operation.
        boolean clipped = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            if (clipped) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            if (previous != GL30.GL_COLOR_ATTACHMENT0) GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL30.glBlitFramebuffer(x0,y0,x1,y1,0,0,dst.viewWidth,dst.viewHeight,GL11.GL_COLOR_BUFFER_BIT,filter);
        } finally {
            if (previous != GL30.GL_COLOR_ATTACHMENT0) GL11.glReadBuffer(previous);
            if (clipped) GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
    }

    boolean valid() { return valid && colorId() > 0; }
    int colorId() { return target == null ? 0 : target.getColorTextureId(); }
    void invalidate() { valid = false; }
    void releaseTarget() {
        invalidate();
        if (target != null) { target.destroyBuffers(); target = null; }
    }

    @Override public int getId() { return target != null ? target.getColorTextureId() : super.getId(); }
    @Override public void load(ResourceManager manager) {}
}
