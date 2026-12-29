package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;

/** One copy of opaque depth per nearby volley. Reconstruct only visible surfaces, including moving armor. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class TankFlashLight {
    private static final ImmediateMeshGuard TRIANGLE=new ImmediateMeshGuard("tank.light",256);
    private static TextureTarget copy;
    private static ShaderInstance shader;

    @SubscribeEvent public static void register(RegisterShadersEvent e) throws IOException {
        e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","tank_light"),
                DefaultVertexFormat.POSITION),s -> shader=s);
    }
    static void release() {
        if(copy!=null) copy.destroyBuffers();
        copy=null;
    }
    static boolean capture(RenderLevelStageEvent e) {
        if(shader==null || ShaderPipelineCompat.packInUse()) return false;
        var main=Minecraft.getInstance().getMainRenderTarget();
        int draw=GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if(!main.useDepth || draw!=main.frameBufferId || main.width<=0 || main.height<=0) return false;
        int read=GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try {
            if(copy==null || copy.width!=main.width || copy.height!=main.height || copy.isStencilEnabled()!=main.isStencilEnabled()) {
                release();
                copy=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                if(main.isStencilEnabled()) copy.enableStencil();
            }
            copy.copyDepthFrom(main);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
        }
        Matrix4f inverse=new Matrix4f(e.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
                .mul(e.getPoseStack().last().pose()).invert();
        shader.safeGetUniform("Unproject").set(inverse);
        return true;
    }
    static void illuminate(Vec3 p,float power) {
        if(!TRIANGLE.tryEnter()) return;
        try {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0,copy.getDepthTextureId());
            shader.safeGetUniform("Pulse").set((float)p.x,(float)p.y,(float)p.z,power);
            var out=TRIANGLE.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION);
            out.vertex(-1,-1,0).endVertex();
            out.vertex(3,-1,0).endVertex();
            out.vertex(-1,3,0).endVertex();
            TRIANGLE.drawIfBuilding();
        } finally { TRIANGLE.discardQuiet(); TRIANGLE.exit(); }
    }
}
