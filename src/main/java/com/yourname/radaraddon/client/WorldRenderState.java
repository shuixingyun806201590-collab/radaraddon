package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Restores the actual caller state, including an Oculus framebuffer; never binds a new target. */
public final class WorldRenderState implements AutoCloseable {
    private final int[] viewport = new int[4], scissor = new int[4];
    private final boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend=GL11.glIsEnabled(GL11.GL_BLEND),
            cull=GL11.glIsEnabled(GL11.GL_CULL_FACE), clipped=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
            depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    private final int depthFunction=GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
            rgbEquation=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB),alphaEquation=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA),
            srcRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dstRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
            srcAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),dstAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA),
            drawFbo=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),readFbo=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
            program=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
    private final Matrix4f projection=new Matrix4f(RenderSystem.getProjectionMatrix());
    private final VertexSorting sorting=RenderSystem.getVertexSorting();
    private final ShaderInstance shader=RenderSystem.getShader();
    private final float[] color=RenderSystem.getShaderColor().clone();
    private final float fogStart=RenderSystem.getShaderFogStart(),fogEnd=RenderSystem.getShaderFogEnd();
    private final int[] textures=new int[12];
    private final int activeTexture=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
    private final int activeBinding=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    private final int[] boundTextures = new int[6]; // Includes cloud prefix and its captured scene depth for transparent effects.
    private final boolean[] colorWrite = new boolean[4];
    public WorldRenderState() {
        this(true);
    }

    public WorldRenderState(boolean resetModelView) {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport); GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX,scissor);
        for(int i=0;i<textures.length;i++) textures[i]=RenderSystem.getShaderTexture(i);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            for (int i=0; i<4; i++) colorWrite[i] = mask.get(i) != 0;
        }
        for (int i=0; i<boundTextures.length; i++) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0+i);
            boundTextures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        GlStateManager._activeTexture(activeTexture);
        RenderSystem.getModelViewStack().pushPose();
        if (resetModelView) {
            RenderSystem.getModelViewStack().setIdentity();
            RenderSystem.applyModelViewMatrix();
        }
    }
    @Override public void close() {
        RenderSystem.getModelViewStack().popPose(); RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection,sorting);
        RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        if(clipped) RenderSystem.enableScissor(scissor[0],scissor[1],scissor[2],scissor[3]);
        else {
            RenderSystem.disableScissor();
            GL11.glScissor(scissor[0],scissor[1],scissor[2],scissor[3]);
        }
        // Mods sometimes call GL directly, bypassing Mojang's scissor cache.
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST) != clipped) {
            if (clipped) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        if(depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if(blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        if(cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.colorMask(colorWrite[0],colorWrite[1],colorWrite[2],colorWrite[3]);
        RenderSystem.depthMask(depthWrite); RenderSystem.depthFunc(depthFunction);
        GL20.glBlendEquationSeparate(rgbEquation,alphaEquation);
        GlStateManager._blendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
        RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
        RenderSystem.setShaderFogStart(fogStart); RenderSystem.setShaderFogEnd(fogEnd);
        for(int i=0;i<textures.length;i++) RenderSystem.setShaderTexture(i,textures[i]);
        for(int i=0;i<boundTextures.length;i++) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0+i);
            GlStateManager._bindTexture(boundTextures[i]);
        }
        GlStateManager._activeTexture(activeTexture);
        GlStateManager._bindTexture(activeBinding);
        RenderSystem.setShader(()->shader);
        // RenderType output shards may have selected a target; restore exactly what entered.
        if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=drawFbo) GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,drawFbo);
        if(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=readFbo) GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFbo);
        GlStateManager._glUseProgram(program);
    }
}
