package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.farshell.client.ShellClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import java.io.IOException;

/** Uses the same framebuffer guard and depth products as distant effects, without touching terrain budgets. */
@Mod.EventBusSubscriber(value=Dist.CLIENT,modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ShellPass {
    private static final DhGroundGlState gl=new DhGroundGlState();
    private static ShaderInstance shader;
    private ShellPass(){}
    @SubscribeEvent public static void register(RegisterShadersEvent e)throws IOException{
        e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","far_shell"),
                DefaultVertexFormat.POSITION_COLOR),s->shader=s);
    }
    public static boolean available(){
        return shader!=null&&!ParticleWaterDepth.skipFrame()&&!ShaderPipelineCompat.shadowPass();
    }
    public static void draw(RenderLevelStageEvent e){
        if(!available())return;
        var p=e.getProjectionMatrix();
        float n=p.m32()/(p.m22()-1),f=3000;
        if(!(n>0&&n<f)||p.m23()>=0)return;
        var far=new Matrix4f(p).m22(-(f+n)/(f-n)).m32(-2*f*n/(f-n));
        var view=new Matrix4f(RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose());
        var main=Minecraft.getInstance().getMainRenderTarget();
        gl.save();
        var old=RenderSystem.getShader();
        try{
            if(FarFxDepth.dhTexture()==0)FarFxDepth.captureDh(e.getPartialTick());
            int dh=FarFxDepth.dhTexture(),mesh=FarFxDepth.texture();
            shader.setSampler("MeshDepth",mesh);
            shader.setSampler("DhDepth",dh);
            shader.safeGetUniform("SceneZ").set(p.m22(),p.m32());
            shader.safeGetUniform("MeshPlanes").set(mesh==0?0:FarFxDepth.nearPlane(),FarFxDepth.farPlane());
            shader.safeGetUniform("DhPlanes").set(dh==0?0:FarFxDepth.dhNear(),FarFxDepth.dhFar());
            shader.safeGetUniform("FxViewport").set((float)main.viewWidth,(float)main.viewHeight);
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();RenderSystem.depthMask(true);
            ShellClient.draw(e,shader,view,far);
        }finally{
            VertexBuffer.unbind();RenderSystem.setShader(()->old);
            RenderSystem.depthMask(gl.depthMask);
            if(gl.cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            if(gl.blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(gl.depthTest)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            gl.restore();gl.syncCaches();
        }
    }
}
