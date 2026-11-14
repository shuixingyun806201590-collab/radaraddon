package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Opt-in, unlit translucent world geometry. Oculus BASIC and TEXTURED_COLOR both discard soft alpha. */
final class WorldColorBuffer extends BufferBuilder {
    private static final ResourceLocation WHITE = new ResourceLocation("radaraddon", "textures/misc/ds_white.png");
    private final int[] shaderTextures = new int[3], boundTextures = new int[3];
    private final boolean glow;
    private boolean packed, textured, emissive;
    private float u, v;
    private final Vector3f up = new Vector3f(0f, 1f, 0f);

    WorldColorBuffer(int capacity) { this(capacity, false); }

    /** @param glow untextured batches are self-lit information (marks, beams), not lit matter (dust, smoke) */
    WorldColorBuffer(int capacity, boolean glow) {
        super(capacity);
        this.glow = glow;
    }

    @Override
    public void begin(VertexFormat.Mode mode, VertexFormat format) {
        beginMaterial(mode, format, false);
    }

    void beginMaterial(VertexFormat.Mode mode, VertexFormat format, boolean texturePass) {
        textured = texturePass && format == DefaultVertexFormat.POSITION_TEX_COLOR;
        packed = (format == DefaultVertexFormat.POSITION_COLOR || textured) && ShaderPipelineCompat.packInUse();
        // The pack's unlit program for marks; colours are prepared for its gain in color(). Other packs stay lit.
        emissive = packed && glow && !textured && ShaderPipelineCompat.emissivePack();
        // The entity program lights by normal; keep it on world up whichever way the camera looks.
        if (packed) WorldUpNormal.forShader(RenderSystem.getInverseViewRotationMatrix(), RenderSystem.getModelViewMatrix(), up);
        super.begin(mode, packed ? DefaultVertexFormat.NEW_ENTITY : format);
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        if (!emissive) return super.color(red, green, blue, alpha);
        return super.color(PackEmissive.mark(red), PackEmissive.mark(green), PackEmissive.mark(blue), alpha);
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        if (!packed || !textured) return super.uv(u, v);
        // Original textured callers emit position, uv, color; the entity input expects position, color, uv.
        this.u = u;
        this.v = v;
        return this;
    }

    @Override
    public void endVertex() {
        if (packed) {
            super.uv(textured ? u : .5f, textured ? v : .5f);
            overlayCoords(OverlayTexture.NO_OVERLAY);
            uv2(LightTexture.FULL_BRIGHT);
            normal(up.x, up.y, up.z);
        }
        super.endVertex();
    }

    void draw(RenderedBuffer batch) {
        if (!packed) {
            BufferUploader.drawWithShader(batch);
            return;
        }
        if (batch.isEmpty() || ShaderPipelineCompat.shadowPass()) {
            batch.release();
            return;
        }

        // One small snapshot per batch, not per primitive. ExtendedShader.apply selects its
        // world FBO; ExtendedShader.clear binds main. Overlay and light use units 1 and 2.
        ShaderInstance oldShader = RenderSystem.getShader();
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        for (int i = 0; i < shaderTextures.length; i++) {
            shaderTextures[i] = RenderSystem.getShaderTexture(i);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
            boundTextures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        GlStateManager._activeTexture(active);
        try {
            Minecraft mc = Minecraft.getInstance();
            mc.gameRenderer.overlayTexture().setupOverlayColor();
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            if (!textured) RenderSystem.setShaderTexture(0, WHITE);
            // This chooses an alpha-test-free program; unlike RenderType.entitySolid its state
            // shards do not run, so the caller keeps its blend factors and depth/write policy.
            // Self-lit marks use the eyes shader: same layout, alpha kept above 0.0001, no scene lighting.
            if (emissive) RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
            else RenderSystem.setShader(GameRenderer::getRendertypeEntitySolidShader);
            BufferUploader.drawWithShader(batch);
        } finally {
            RenderSystem.setShader(() -> oldShader);
            for (int i = 0; i < shaderTextures.length; i++) {
                RenderSystem.setShaderTexture(i, shaderTextures[i]);
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
                GlStateManager._bindTexture(boundTextures[i]);
            }
            GlStateManager._activeTexture(active);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glUseProgram(program);
        }
    }
}
