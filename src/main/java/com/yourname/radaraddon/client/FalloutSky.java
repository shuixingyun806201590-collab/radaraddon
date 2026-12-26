package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/** Two depth-tested low rolling decks. A fixed field of ash wraps in world space, so walking
 * through the plume has parallax without spawning hundreds of particle entities per tick. */
final class FalloutSky {
    private static final ResourceLocation CLOUD =
            new ResourceLocation("radaraddon","textures/particle/fallout_cloud.png");
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("fallout",65536);
    private static final Vector3f RIGHT = new Vector3f(), UP = new Vector3f();
    private static final int STEPS=40;
    private static final double[] COS=new double[STEPS+1], SIN=new double[STEPS+1];
    private static final long[] lights=new long[48];
    private static final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private static int scan, count, replace;
    private static final float[] X=new float[1100], Y=new float[X.length], Z=new float[X.length];
    static {
        for (int i=0;i<=STEPS;i++) {
            COS[i]=Math.cos(i*2*Math.PI/STEPS);
            SIN[i]=Math.sin(i*2*Math.PI/STEPS);
        }
        var rng=new java.util.Random(92615);
        for (int i=0;i<X.length;i++) {
            X[i]=rng.nextFloat()*32;
            Y[i]=rng.nextFloat()*20;
            Z[i]=rng.nextFloat()*32;
        }
    }
    private FalloutSky() {}

    static void clear() { count=scan=replace=0; }

    private static boolean warm(BlockState state) {
        return state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.LANTERN)
                || state.is(Blocks.GLOWSTONE) || state.is(Blocks.SHROOMLIGHT) || state.is(Blocks.FIRE)
                || state.is(Blocks.REDSTONE_LAMP) || state.is(Blocks.CAMPFIRE);
    }

    /** Visit at most one already resident section per tick. Skip the entire palette if no light source. */
    static void tick(ClientLevel level, Vec3 eye) {
        for (int i=count-1;i>=0;i--) {
            pos.set(lights[i]);
            if (!pos.closerToCenterThan(eye,34) || !level.hasChunkAt(pos)
                    || !warm(level.getBlockState(pos)) || level.getBlockState(pos).getLightEmission()==0)
                lights[i]=lights[--count];
        }
        int n=scan++ % 75;
        int cx=(Mth.floor(eye.x)>>4)+n%5-2, cz=(Mth.floor(eye.z)>>4)+(n/5)%5-2;
        int sy=(Mth.floor(eye.y)>>4)+n/25-1;
        int index=level.getSectionIndexFromSectionY(sy);
        if (index<0 || index>=level.getSectionsCount()) return;
        var chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
        if (chunk==null) return;
        var section=chunk.getSection(index);
        if (section.hasOnlyAir() || !section.maybeHas(FalloutSky::warm)) return;
        int added=0;
        search: for (int p=0;p<4096;p++) {
            int x=p&15,y=p>>8,z=(p>>4)&15;
            var state=section.getBlockState(x,y,z);
            if (!warm(state) || state.getLightEmission()==0) continue;
            pos.set((cx<<4)+x,(sy<<4)+y,(cz<<4)+z);
            if (!pos.closerToCenterThan(eye,32)) continue;
            long key=pos.asLong();
            for (int i=0;i<count;i++) if (key==lights[i]) continue search;
            lights[count<lights.length ? count++ : replace++%lights.length]=key;
            if (++added==8) break;
        }
    }

    static void draw(RenderLevelStageEvent event, ClientLevel level, float strength) {
        if (ParticleWaterDepth.skipFrame() || !MESH.tryEnter()) return;
        try (WorldRenderState state=new WorldRenderState(false)) {
            RenderSystem.getModelViewStack().mulPoseMatrix(event.getPoseStack().last().pose());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1,1,1,1);
            var camera=event.getCamera();
            var eye=camera.getPosition();
            RIGHT.set(1,0,0).rotate(camera.rotation());
            UP.set(0,1,0).rotate(camera.rotation());
            double time=(level.getGameTime()+(double)event.getPartialTick())*.05;
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,CLOUD);
            var out=MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
            double range=Mth.lerp(strength,133,52);
            deck(out,eye,range,time,strength,.98f);
            deck(out,eye,range*.87,-time*.56,strength,.52f);
            MESH.drawIfBuilding();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            out=MESH.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            // Far terrain and shader packs have their own fog equations. Depth-test a lower
            // hemisphere too, otherwise the horizon and distant ground cut through the haze.
            groundHaze(out,range,strength);
            ash(out,eye,time,strength);
            for (int i=0;i<count;i++) {
                long key=lights[i];
                double x=BlockPos.getX(key)+.5-eye.x,y=BlockPos.getY(key)+.56-eye.y,z=BlockPos.getZ(key)+.5-eye.z;
                double d=Math.sqrt(x*x+y*y+z*z);
                if (d<1 || d>=33) continue;
                double offset=1-.68/d;
                float glow=(float)(strength*Math.min(1,(33-d)*.22));
                for (int j=1;j<=5;j++)
                    quad(out,x*offset,y*offset,z*offset,.17*j,0xffa347,(int)(glow*(48-8*j)),true);
            }
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            MESH.exit();
        }
    }

    private static void deck(BufferBuilder out,Vec3 eye,double r,double t,float s,float opacity) {
        double u=(eye.x/150-t*.013)%1,v=(eye.z/150+t*.006)%1;
        for (int band=0;band<6;band++) {
            for (int i=0;i<STEPS;i++) {
                point(out,i,band,r,u,v,s,opacity);
                point(out,i+1,band,r,u,v,s,opacity);
                point(out,i+1,band+1,r,u,v,s,opacity);
                point(out,i,band+1,r,u,v,s,opacity);
            }
        }
    }

    private static void point(BufferBuilder out,int i,int b,double r,double u,double v,float s,float opacity) {
        double h=(b-1)*.2;
        double radius=Math.sqrt(1-h*h);
        double x=COS[i]*radius,z=SIN[i]*radius;
        float alpha=b==0?0:b==1?.62f:1f;
        int k=(int)(255-80*Math.max(h,0));
        double uv=(opacity>.6f ? 1.15 : 1.9)/(1.1+h);
        out.vertex(x*r,h*r*.69,z*r).uv((float)(u+x*uv),(float)(v+z*uv))
                .color(k,k,k,(int)(255*alpha*s*opacity)).endVertex();
    }

    private static void groundHaze(BufferBuilder out,double range,float s) {
        for (int band=0;band<5;band++) {
            double y0=-1+band*.25, y1=y0+.25;
            for (int i=0;i<STEPS;i++) {
                mistPoint(out,i,y0,range,s);
                mistPoint(out,i+1,y0,range,s);
                mistPoint(out,i+1,y1,range,s);
                mistPoint(out,i,y1,range,s);
            }
        }
    }

    private static void mistPoint(BufferBuilder out,int i,double y,double range,float s) {
        double r=range*Math.sqrt(1-y*y);
        int alpha=(int)(s*(y>0 ? 0 : y==0 ? 157 : 228));
        out.vertex(r*COS[i],y*range,r*SIN[i]).color(138,103,53,alpha).endVertex();
    }

    private static double wrap(double d,double period) {
        return d-period*Math.floor(d/period+.5);
    }

    private static void ash(BufferBuilder out,Vec3 eye,double t,float s) {
        int limit=switch (Minecraft.getInstance().options.particles().get()) {
            case MINIMAL -> 140;
            case DECREASED -> 550;
            default -> X.length;
        };
        limit=(int)(limit*Math.sqrt(s));
        for (int i=0;i<limit;i++) {
            double x=wrap(X[i]+t*(1.05+.035*(i%9))-eye.x,32);
            double y=wrap(Y[i]-t*(.68+.073*(i%13))-eye.y,20);
            double z=wrap(Z[i]+.39*t-eye.z,32);
            double d2=x*x+y*y+z*z;
            if (d2<.12 || d2>225) continue;
            double fade=Math.min(1,Math.min((225-d2)/70,(10-Math.abs(y))*.65));
            quad(out,x,y,z,.012+.003*(i%8),i%4==0?0x291e16:0xc9b994,(int)(s*fade*205),false);
        }
    }

    private static void quad(BufferBuilder out,double x,double y,double z,double size,int color,int alpha,boolean diamond) {
        for (int j=0;j<4;j++) {
            double a=diamond ? (j==0?-size:j==2?size:0) : (j<2?-size:size);
            double b=diamond ? (j==1?size:j==3?-size:0) : (j==0||j==3?-.78*size:.78*size);
            out.vertex(x+RIGHT.x*a+UP.x*b,y+RIGHT.y*a+UP.y*b,z+RIGHT.z*a+UP.z*b)
                    .color(color>>16,color>>8&255,color&255,alpha).endVertex();
        }
    }
}
