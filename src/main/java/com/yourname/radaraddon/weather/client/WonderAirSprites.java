package com.yourname.radaraddon.weather.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.FarEffectView;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import static com.yourname.radaraddon.weather.RegionalWeatherField.smooth;

/** One terrain-tested batch for near and distant landmarks. All phases are evaluated
 * from game time. No per-sprite simulation, GL resources or per-frame lists. */
final class WonderAirSprites {
    private static final ResourceLocation VAPOR = new ResourceLocation("radaraddon","textures/misc/vapor_puff.png");
    private static final int MAX = 128;
    private final ImmediateMeshGuard mesh = new ImmediateMeshGuard("wonder-air",16384);
    private final float[] px = new float[MAX], py = new float[MAX], pz = new float[MAX],
            sx = new float[MAX], sy = new float[MAX];
    private final int[] colors = new int[MAX];
    private int count, stride;
    private double eyeX, eyeY, eyeZ, time;
    private float fx, fy, fz, range, light, mist;
    private boolean depth;

    void begin(Camera camera, double tick, int stride, float view, float valley, float angle) {
        count=0;
        this.stride = stride;
        time = tick/20;
        mist = valley;
        light = AtmosphereMixer.valleyLight(angle);
        depth = FarFxDepth.available();
        range = depth ? 3000 : view;
        var eye = camera.getPosition();
        eyeX=eye.x; eyeY=eye.y; eyeZ=eye.z;
        var look = camera.getLookVector();
        fx=look.x; fy=look.y; fz=look.z;
    }

    private static double cycle(double v) { return v-Math.floor(v); }

    private void puff(double x, double y, double z, double width, double height, int tint, double opacity) {
        if (count >= MAX/stride || opacity < .012) return;
        x -= eyeX; y -= eyeY; z -= eyeZ;
        double d2 = x*x + y*y + z*z;
        if (d2 > range*range || d2 < 1 || (x*fx+y*fy+z*fz) < -width) return;
        px[count]=(float)x; py[count]=(float)y; pz[count]=(float)z;
        sx[count]=(float)width; sy[count]=(float)height;
        colors[count++]=tint | (Math.min(255,(int)(opacity*255))<<24);
    }

    private int shade(int r,int g,int b) {
        return ((int)(r*light)<<16) | ((int)(g*light)<<8) | (int)(b*light);
    }

    void pool(double x,double h,double z) {
        double d = (x-eyeX)*(x-eyeX)+(z-eyeZ)*(z-eyeZ);
        double fade = smooth(9,576,d) * smooth(94*94,64*64,d);
        puff(x+3*Mth.sin((float)(time*.23+z)),h,z,36,6,shade(218,230,236),.28*mist*fade);
    }

    void site(WonderLandmark s, boolean cave, boolean silent) {
        if (count >= MAX/stride) return;
        double dx=s.x()-eyeX, dz=s.z()-eyeZ, d2=dx*dx+dz*dz;
        int family=s.id()/8;
        if (s.beaconY()>0) {
            double dist = Math.sqrt((s.beaconX()-eyeX)*(s.beaconX()-eyeX)
                    +(s.beaconZ()-eyeZ)*(s.beaconZ()-eyeZ));
            double radius=.97+.0019*dist;
            puff(s.beaconX()+.5,s.beaconY()+.55,s.beaconZ()+.5,radius,radius,0xffda87,.92);
            puff(s.beaconX()+.5,s.beaconY()+.55,s.beaconZ()+.5,radius*2.4,radius*1.7,0xf6ad4d,.34);
        }
        if (family == 1 && d2 < (range+100)*(range+100) && s.effectY()>0) {
            int gray=shade(133,130,127);
            for (int n=0; n<24; n+=stride) {
                double u=cycle(time*.046 + n/24.), sway=Mth.sin((float)(n*6.3+time*.53));
                double width=4+u*12;
                puff(s.effectX()+37*u*u+3*sway,s.effectY()+u*168,s.effectZ()+9*u,
                        width,width*1.5,gray,.65*smooth(1,.48,u)*smooth(0,.08,u));
            }
        }
        if (d2>740*740) return;
        if (mist > .01f && (family == 4 || family == 5)) {
            int tint=shade(212,226,232);
            for (int i=0; i<24; i+=stride) {
                double r=s.radius()*(.22+.77*cycle(i*.227));
                float a=i*2.39996f;
                double x=s.x()+r*Mth.cos(a), z=s.z()+r*Mth.sin(a);
                double h=s.y()+6+(i%4)*2+2*Mth.sin((float)(a+.093*time));
                double distance=(x-eyeX)*(x-eyeX)+(z-eyeZ)*(z-eyeZ);
                puff(x+7*Mth.cos((float)(time*.08+a)),h,z,93,18,tint,.33*mist*smooth(49,2500,distance));
            }
        }
        if (silent) return;
        if (family != 1 && s.effectY()>0 && s.effectY()<128 && d2 < 540*540) {
            for (int i=0; i<12; i+=stride) {
                double f=cycle(i/12.0+time*.25);
                puff(s.effectX()+5*Mth.sin(i*2.39f),s.effectY()+f*9,s.effectZ()+4*f,
                        4+f*6,3+f*6,shade(226,238,245),.64*(1-f));
            }
        }
        if (family == 0 && d2 < 620*620) {
            int snow=shade(238,246,255);
            for (int i=0; i<14; i+=stride) {
                double f=cycle(i/14.+time*.135);
                puff(s.x()+103*f-50,s.y()+s.height()*.9+15*Mth.sin(i*8f)+4*f,
                        s.z()+i*4-27,12+f*7,2+f*2,snow, .40*smooth(0,.15,f)*smooth(1,.55,f));
            }
        }
        if (family == 7 && d2 < s.radius()*s.radius() && cave) {
            // Fixed world-space lattice, so dust does not travel with the camera.
            for (int n=0; n<24; n+=stride) {
                double x=Math.floor((eyeX+n*6.39)/24.)*24.-n*6.39+12;
                double z=Math.floor((eyeZ+n*4.13)/24.)*24.-n*4.13+12;
                double y=Math.floor((eyeY+n*1.37)/10.)*10.-n*1.37+5;
                double f=cycle(n*.384+time*.146);
                double d=(x-eyeX)*(x-eyeX)+(z-eyeZ)*(z-eyeZ);
                puff(x,y+f,z,.065,.09,0xdbcdff,.75*Mth.sin((float)(Math.PI*f))*smooth(144,35,d));
            }
        }
    }

    void draw(RenderLevelStageEvent event) {
        if (count == 0 || !mesh.tryEnter()) return;
        if (!FarEffectView.begin(event)) { mesh.exit();return; }
        var oldShader=RenderSystem.getShader();
        int oldTexture=RenderSystem.getShaderTexture(0), oldDepth=RenderSystem.getShaderTexture(1);
        boolean mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), blend=GL11.glIsEnabled(GL11.GL_BLEND),
                cull=GL11.glIsEnabled(GL11.GL_CULL_FACE), test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int srcRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                srcAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableCull();
            RenderSystem.setShaderTexture(0,VAPOR);
            if (depth) {
                FarFxDepth.shader(true,.003f);
                float end=RenderSystem.getShaderFogEnd();
                if (end>=range || end>=net.minecraft.client.Minecraft.getInstance().gameRenderer.getRenderDistance()-.1f && RenderSystem.getShaderFogStart()>=end*.65f)
                    RenderSystem.getShader().safeGetUniform("FieldHorizon").set(3400f);
            } else RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            var left=event.getCamera().getLeftVector();
            var up=event.getCamera().getUpVector();
            var out=mesh.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i=0;i<count;i++) {
                int c=colors[i], r=c>>>16&255, g=c>>>8&255, b=c&255, a=c>>>24;
                for (int corner=0;corner<4;corner++) {
                    int u=corner==0||corner==3?0:1, v=corner<2?1:0;
                    float w=(1-2*u)*sx[i], h=(1-2*v)*sy[i];
                    out.vertex(px[i]+left.x*w+up.x*h,py[i]+left.y*w+up.y*h,pz[i]+left.z*w+up.z*h)
                            .uv(u,v).color(r,g,b,a).endVertex();
                }
            }
            mesh.drawIfBuilding();
        } finally {
            mesh.discardQuiet(); mesh.exit();
            RenderSystem.setShaderTexture(0,oldTexture); RenderSystem.setShaderTexture(1,oldDepth);
            RenderSystem.setShader(()->oldShader);
            GlStateManager._blendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
            RenderSystem.depthMask(mask);
            if (!blend) RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull();
            if (!test) RenderSystem.disableDepthTest();
            FarEffectView.end();
        }
    }
}
