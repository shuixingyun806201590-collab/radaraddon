package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Restores the actual caller state, including an Oculus framebuffer; never binds a new target. */
final class ReplayMeshesState implements AutoCloseable {
    private final int[] viewport = new int[4], scissor = new int[4];
    private final boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend=GL11.glIsEnabled(GL11.GL_BLEND),
            cull=GL11.glIsEnabled(GL11.GL_CULL_FACE), clipped=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
            depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    private final int depthFunction=GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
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
    ReplayMeshesState() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport); GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX,scissor);
        for(int i=0;i<textures.length;i++) textures[i]=RenderSystem.getShaderTexture(i);
        RenderSystem.getModelViewStack().pushPose();
        RenderSystem.getModelViewStack().setIdentity(); RenderSystem.applyModelViewMatrix();
    }
    @Override public void close() {
        RenderSystem.getModelViewStack().popPose(); RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection,sorting);
        RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        if(clipped) RenderSystem.enableScissor(scissor[0],scissor[1],scissor[2],scissor[3]); else RenderSystem.disableScissor();
        if(depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if(blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        if(cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.depthMask(depthWrite); RenderSystem.depthFunc(depthFunction);
        GlStateManager._blendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
        RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
        RenderSystem.setShaderFogStart(fogStart); RenderSystem.setShaderFogEnd(fogEnd);
        for(int i=0;i<textures.length;i++) RenderSystem.setShaderTexture(i,textures[i]);
        RenderSystem.setShader(()->shader);
        // RenderType output shards may have selected a target; restore exactly what entered.
        if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=drawFbo) GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,drawFbo);
        if(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=readFbo) GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFbo);
        GlStateManager._glUseProgram(program);
    }
}
