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
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** One depth snapshot and one bounded, non-additive projection for the whole volley. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class TankFlashLight {
    private static final int LIMIT=8;
    private static final float RADIUS=2.5f, DROP=5;
    private static final ImmediateMeshGuard VOLUME=new ImmediateMeshGuard("tank.light",512);
    // Outward winding. Bits of each corner select high X, Y and Z respectively.
    private static final int[] FACES={0,2,3,1, 4,5,7,6, 0,1,5,4, 2,6,7,3, 0,4,6,2, 1,3,7,5};
    private static final int[] VIEWPORT=new int[4];
    private static final Vec3[] positions=new Vec3[LIMIT];
    private static final float[] powers=new float[LIMIT];
    private static TextureTarget copy;
    private static ShaderInstance shader;
    private static int falloff,count;
    private static boolean captured;

    @SubscribeEvent public static void register(RegisterShadersEvent e) throws IOException {
        e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","tank_light"),
                DefaultVertexFormat.POSITION),s -> shader=s);
    }
    static void release() {
        captured=false;
        count=0;
        if(copy!=null) copy.destroyBuffers();
        copy=null;
        if(falloff!=0) RenderSystem.deleteTexture(falloff);
        falloff=0;
    }

    /** Radial texture indexed by horizontal distance. Texel centres 0, 128 and 256 are exact knots. */
    private static int makeFalloff() {
        float[] alpha=new float[257];
        for(int i=0;i<alpha.length;i++) {
            double r=i/256.0, t=1-r;
            // Flat derivative at both ends, and zero curvature at the outside edge.
            alpha[i]=(float)(t*t*t*(.28+.84*r-.24*r*r));
        }
        int texture=GL11.glGenTextures();
        int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int rows=GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int pixels=GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_R32F,alpha.length,1,0,GL11.GL_RED,GL11.GL_FLOAT,alpha);
        } finally {
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,rows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,pixels);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,previous);
        }
        return texture;
    }

    static boolean capture(RenderLevelStageEvent e) {
        count=0;
        captured=false;
        if(shader==null || ShaderPipelineCompat.packInUse()) return false;
        var main=Minecraft.getInstance().getMainRenderTarget();
        int draw=GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if(!main.useDepth || draw!=main.frameBufferId || main.width<=0 || main.height<=0) return false;
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,VIEWPORT);
        if(VIEWPORT[0]!=0 || VIEWPORT[1]!=0 || VIEWPORT[2]!=main.width || VIEWPORT[3]!=main.height
                || GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) return false;
        Matrix4f project=new Matrix4f(e.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
                .mul(e.getPoseStack().last().pose());
        Matrix4f inverse=new Matrix4f(project).invert();
        if(!inverse.isFinite()) return false;
        int read=GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try {
            if(copy==null || copy.width!=main.width || copy.height!=main.height || copy.isStencilEnabled()!=main.isStencilEnabled()) {
                release();
                copy=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                if(main.isStencilEnabled()) copy.enableStencil();
            }
            if(falloff==0) falloff=makeFalloff();
            copy.copyDepthFrom(main);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
        }
        shader.safeGetUniform("Project").set(project);
        shader.safeGetUniform("Unproject").set(inverse);
        shader.safeGetUniform("Bounds").set(RADIUS,DROP);
        captured=true;
        return true;
    }

    /** Camera-relative fireball centres. Keep the nearest eight even when network order differs. */
    static void illuminate(Vec3 p,float power) {
        if(!captured || !(power>0) || !Float.isFinite(power) || !Double.isFinite(p.lengthSqr())) return;
        int slot=count;
        while(slot>0 && positions[slot-1].lengthSqr()>p.lengthSqr()) {
            if(slot<LIMIT) {
                positions[slot]=positions[slot-1];
                powers[slot]=powers[slot-1];
            }
            slot--;
        }
        if(slot==LIMIT) return;
        positions[slot]=p;
        powers[slot]=Math.min(1,power);
        count=Math.min(LIMIT,count+1);
    }

    static void flush() {
        if(!captured) return;
        captured=false;
        if(count==0 || !VOLUME.tryEnter()) return;
        try {
            Matrix4f a=new Matrix4f().zero(), b=new Matrix4f().zero();
            Vector4f light=new Vector4f();
            float x0=Float.POSITIVE_INFINITY, y0=x0, z0=x0, x1=-x0, y1=-x0, z1=-x0;
            for(int i=0;i<count;i++) {
                Vec3 p=positions[i];
                light.set((float)p.x,(float)p.y,(float)p.z,powers[i]);
                (i<4?a:b).setColumn(i%4,light);
                x0=Math.min(x0,light.x-RADIUS); x1=Math.max(x1,light.x+RADIUS);
                y0=Math.min(y0,light.y-DROP);   y1=Math.max(y1,light.y);
                z0=Math.min(z0,light.z-RADIUS); z1=Math.max(z1,light.z+RADIUS);
            }
            shader.safeGetUniform("LightsA").set(a);
            shader.safeGetUniform("LightsB").set(b);
            shader.safeGetUniform("Count").set(count);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0,copy.getDepthTextureId());
            RenderSystem.setShaderTexture(1,falloff);
            RenderSystem.enableBlend();
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            var out=VOLUME.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
            for(int v:FACES) out.vertex((v&1)==0?x0:x1,(v&2)==0?y0:y1,(v&4)==0?z0:z1).endVertex();
            VOLUME.drawIfBuilding();
        } finally { VOLUME.discardQuiet(); VOLUME.exit(); }
    }
}
