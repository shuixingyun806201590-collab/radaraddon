package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.dhground.client.cloud.CloudShear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/** Only depth-tested nearby ash and warm point lights. All cloud and ground haze is volumetric. */
final class FalloutSky {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("fallout",65536);
    private static final Vector3f RIGHT = new Vector3f(), UP = new Vector3f();
    private static final long[] lights=new long[48];
    private static final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private static int scan, count, replace;
    // Opposite faces of this world-aligned tile lie beyond the visible shell.
    // The fixed particle seeds are shared for the lifetime of the client.
    private static final int TILE=36;
    private static final float[] X=new float[2560], Y=new float[X.length], Z=new float[X.length];
    static {
        var rng=new java.util.Random(92615);
        for (int i=0;i<X.length;i++) {
            X[i]=rng.nextFloat()*TILE;
            Y[i]=rng.nextFloat()*TILE;
            Z[i]=rng.nextFloat()*TILE;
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
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var out=MESH.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            ash(out,eye,event,level,strength);
            for (int i=0;i<count;i++) {
                long key=lights[i];
                double x=BlockPos.getX(key)+.5-eye.x,y=BlockPos.getY(key)+.56-eye.y,z=BlockPos.getZ(key)+.5-eye.z;
                double d=Math.sqrt(x*x+y*y+z*z);
                if (d<1 || d>=33) continue;
                double offset=1-.68/d;
                float glow=(float)(strength*Math.min(1,(33-d)*.22));
                for (int j=1;j<=5;j++)
                    diamond(out,x*offset,y*offset,z*offset,.17*j,0xffa347,(int)(glow*(48-8*j)));
            }
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            MESH.exit();
        }
    }

    private static double wrap(double d,double period) {
        return d-period*Math.floor(d/period+.5);
    }

    private static double fade(double value) {
        double v=Math.max(0,Math.min(1,value));
        return v*v*(3-2*v);
    }

    private static void ash(BufferBuilder out,Vec3 eye,RenderLevelStageEvent event,ClientLevel level,float s) {
        Minecraft mc=Minecraft.getInstance();
        int limit=switch (mc.options.particles().get()) {
            case MINIMAL -> 320;
            case DECREASED -> 1280;
            default -> X.length;
        };
        long tick=level.getGameTime();
        float partial=event.getPartialTick();
        double t=(tick+(double)partial)*.05;
        // Follow the same low wind as the rain. Integrate its drift analytically
        // so a low frame rate, a pause or crossing a block cannot reset a flake.
        double windX=-(6.0*t+CloudShear.lowX(tick,partial));
        double windZ=-(1.8*t+CloudShear.lowZ(tick,partial));
        var look=event.getCamera().getLookVector();
        var proj=event.getProjectionMatrix();
        double px=Math.abs(proj.m00()),py=Math.abs(proj.m11());
        double pixelAngle=2.0/Math.max(1,py*mc.getMainRenderTarget().viewHeight);
        float daylight=Mth.clamp(.5f+1.1f*Mth.cos(level.getSunAngle(partial)),0,1);
        int value=138+(int)(74*daylight);
        int pale=(value+1)<<16 | value<<8 | (value-6);
        var chunks=level.getChunkSource();
        for (int i=0;i<limit;i++) {
            double phase=X[i]+t*(.58+.041*(i%11));
            double swirl=.13+.038*(i%8);
            double drift=.042+.004*(i%9);
            double sin=Math.sin(phase),cos=Math.cos(phase);
            double x=wrap(X[i]+windX*drift+swirl*cos-eye.x,TILE);
            double y=wrap(Y[i]-t*(.23+.029*(i%13))+.095*sin-eye.y,TILE);
            double z=wrap(Z[i]+windZ*drift+swirl*sin-eye.z,TILE);
            double d2=x*x+y*y+z*z;
            if (d2<=4 || d2>=324) continue;
            double depth=x*look.x+y*look.y+z*look.z;
            if (depth<=0) continue;
            double u=(x*RIGHT.x+y*RIGHT.y+z*RIGHT.z)*px/depth;
            double v=(x*UP.x+y*UP.y+z*UP.z)*py/depth;
            if (Math.abs(u)>1.02 || Math.abs(v)>1.02) continue;
            // Keep the reticle clear with a feathered angular exclusion.
            double center=(d2-depth*depth)/(depth*depth);
            if (center<=.0016) continue;
            int bx=Mth.floor(eye.x+x),bz=Mth.floor(eye.z+z);
            var chunk=chunks.getChunk(bx>>4,bz>>4,ChunkStatus.FULL,false);
            if (chunk==null) continue;
            double above=eye.y+y-(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1);
            if (above<=0) continue;
            double dist=Math.sqrt(d2);
            double weight=s*fade((dist-2)*.7)*fade((18-dist)*.25)
                    *fade((center-.0016)/.0048)*fade(above*2);
            int alpha=(int)(weight*(112+11*(i%5)));
            if (alpha<3) continue;
            // A soft diamond maintains a small footprint at low render scales.
            // Only the centre carries full opacity. No enlarged opaque squares.
            double pixel=depth*pixelAngle;
            double r=Math.max(pixel*1.12,Math.min(.023+.0038*(i%8),pixel*2.04));
            int tone=i%2==0 ? pale : i%3==0 ? 0x545555 : 0x343638;
            flake(out,x,y,z,r,cos,sin,tone,alpha);
        }
    }

    // Two quads share the centre. Their four triangles interpolate to zero
    // alpha at the perimeter, including when a tilted tip grazes a pixel.
    private static void flake(BufferBuilder out,double x,double y,double z,double r,
                              double cos,double sin,int color,int alpha) {
        for (int side=-1; side<=1; side+=2) {
            vertex(out,x,y,z,0,0,color,alpha);
            vertex(out,x,y,z,r*cos,r*sin,color,0);
            vertex(out,x,y,z,-side*r*.68*sin,side*r*.68*cos,color,0);
            vertex(out,x,y,z,-r*cos,-r*sin,color,0);
        }
    }

    private static void diamond(BufferBuilder out,double x,double y,double z,double size,int color,int alpha) {
        for (int j=0;j<4;j++) {
            double a=j==0?-size:j==2?size:0;
            double b=j==1?size:j==3?-size:0;
            vertex(out,x,y,z,a,b,color,alpha);
        }
    }

    private static void vertex(BufferBuilder out,double x,double y,double z,double a,double b,int color,int alpha) {
        out.vertex(x+RIGHT.x*a+UP.x*b,y+RIGHT.y*a+UP.y*b,z+RIGHT.z*a+UP.z*b)
                .color(color>>16,color>>8&255,color&255,alpha).endVertex();
    }
}
