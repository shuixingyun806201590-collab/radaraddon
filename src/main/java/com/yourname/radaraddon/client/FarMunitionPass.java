package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** Keep the native model, textures and depth ordering beyond the vanilla clip plane.
 * Composite its pixels after the far terrain supplies depth for this exact camera. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class FarMunitionPass {
    private static final float NEAR=1, FAR=16384;
    private static final Matrix4f farProjection=new Matrix4f(), sceneProjection=new Matrix4f();
    private static final Vector4f clip=new Vector4f();
    private static final ImmediateMeshGuard quad=new ImmediateMeshGuard("farMunitionComposite",256);
    private static TextureTarget target;
    private static boolean pending;
    private static float left=1,bottom=1,right=-1,top=-1;
    private static int drawFbo, readFbo;
    private static final int[] viewport=new int[4];
    private static float fogStart, fogEnd;
    private static boolean sceneDepthMask;
    private static VertexSorting sorting;
    private FarMunitionPass() {}

    public static boolean beyond(RenderLevelStageEvent e,double x,double y,double z,double extent) {
        if(!FarFxDepth.modelsEnabled()) return false;
        var camera=e.getCamera().getPosition();
        clip.set((float)(x-camera.x),(float)(y-camera.y),(float)(z-camera.z),1);
        e.getPoseStack().last().pose().transform(clip);
        RenderSystem.getModelViewMatrix().transform(clip);
        var projection=e.getProjectionMatrix();
        projection.transform(clip);
        // Test in eye units: clip.z and clip.w become nearly indistinguishable at range.
        float far=projection.m32()/(projection.m22()+1);
        float pad=(float)Math.max(16,extent);
        boolean visible=far>0 && clip.w+extent>=far && clip.w>pad && clip.w<FAR-pad
                && Math.abs(clip.x)<clip.w+pad*Math.abs(projection.m00())
                && Math.abs(clip.y)<clip.w+pad*Math.abs(projection.m11());
        if(visible){
            float sx=clip.x/clip.w, sy=clip.y/clip.w;
            float dx=pad*(1+Math.abs(projection.m00()))/(clip.w-pad);
            float dy=pad*(1+Math.abs(projection.m11()))/(clip.w-pad);
            left=Math.min(left,Math.max(-1,sx-dx)); right=Math.max(right,Math.min(1,sx+dx));
            bottom=Math.min(bottom,Math.max(-1,sy-dy)); top=Math.max(top,Math.min(1,sy+dy));
        }
        return visible;
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.START) {pending=false; left=bottom=1; right=top=-1;}
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        if(RenderSystem.isOnRenderThread())release();else RenderSystem.recordRenderCall(FarMunitionPass::release);
    }
    private static void release() {
        if(target!=null){target.destroyBuffers();target=null;}
        pending=false;
    }

    public static void begin(MultiBufferSource.BufferSource buffers) {
        buffers.endBatch();
        var mc=Minecraft.getInstance();
        var main=mc.getMainRenderTarget();
        drawFbo=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        readFbo=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        sceneProjection.set(RenderSystem.getProjectionMatrix());
        sorting=RenderSystem.getVertexSorting();
        fogStart=RenderSystem.getShaderFogStart();
        fogEnd=RenderSystem.getShaderFogEnd();
        sceneDepthMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        // Subpixel geometry can fall between pixel centres for many frames. Sample its real
        // silhouette more densely at small resolutions, with a bounded offscreen surface.
        int scale=1;
        long pixels=(long)main.width*main.height;
        while(scale<4 && pixels*(scale+1)*(scale+1)<=16_777_216L) scale++;
        int width=main.width*scale,height=main.height*scale;
        if(target==null || target.width!=width || target.height!=height) {
            if(target!=null) target.destroyBuffers();
            target=new TextureTarget(width,height,true,Minecraft.ON_OSX);
            target.setClearColor(0,0,0,0);
            pending=false;
        }
        RenderSystem.depthMask(true);
        if(!pending) target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        farProjection.set(sceneProjection).m22(-(FAR+NEAR)/(FAR-NEAR)).m32(-2*FAR*NEAR/(FAR-NEAR));
        RenderSystem.setProjectionMatrix(farProjection,sorting);
        RenderSystem.setShaderFogStart(FAR*.75f);
        RenderSystem.setShaderFogEnd(FAR);
        FarFxDepth.request();
        pending=true;
    }
    public static void end(MultiBufferSource.BufferSource buffers) {
        try {buffers.endBatch();}
        finally {
            RenderSystem.setProjectionMatrix(sceneProjection,sorting);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.depthMask(sceneDepthMask);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,drawFbo);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFbo);
            RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void composite(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || !pending
                || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        pending=false;
        if(!FarFxDepth.available() || !quad.tryEnter())return;
        if(!FarEffectView.beginEffects()){quad.exit();return;}
        var shader=RenderSystem.getShader();
        int t0=RenderSystem.getShaderTexture(0),t1=RenderSystem.getShaderTexture(1),t2=RenderSystem.getShaderTexture(2);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int func=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        int sr=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dr=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sa=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),da=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL); RenderSystem.depthMask(false);
            RenderSystem.disableCull(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
            FarFxDepth.modelShader(NEAR,FAR);
            RenderSystem.setShaderTexture(0,target.getColorTextureId());
            RenderSystem.setShaderTexture(2,target.getDepthTextureId());
            var b=quad.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            b.vertex(left,bottom,1).uv((left+1)/2,(bottom+1)/2).endVertex();
            b.vertex(right,bottom,1).uv((right+1)/2,(bottom+1)/2).endVertex();
            b.vertex(right,top,1).uv((right+1)/2,(top+1)/2).endVertex();
            b.vertex(left,top,1).uv((left+1)/2,(top+1)/2).endVertex();
            quad.drawIfBuilding();
        } finally {
            quad.discardQuiet(); quad.exit();
            RenderSystem.setShaderTexture(0,t0); RenderSystem.setShaderTexture(1,t1); RenderSystem.setShaderTexture(2,t2);
            RenderSystem.setShader(()->shader); RenderSystem.depthFunc(func); RenderSystem.depthMask(mask);
            GlStateManager._blendFuncSeparate(sr,dr,sa,da);
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            FarEffectView.endEffects();
        }
    }
}
