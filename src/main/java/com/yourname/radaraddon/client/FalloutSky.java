package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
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
    private static final float[] X=new float[1100], Y=new float[X.length], Z=new float[X.length];
    static {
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
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var out=MESH.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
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
            double phase=X[i]+t*(.54+.036*(i%11));
            double swirl=.16+.042*(i%8);
            double x=wrap(X[i]+t*(.19+.013*(i%9))+swirl*Math.cos(phase)-eye.x,32);
            double y=wrap(Y[i]-t*(.27+.031*(i%13))+.07*Math.sin(phase*1.3)-eye.y,20);
            double z=wrap(Z[i]+.12*t+swirl*Math.sin(phase)-eye.z,32);
            double d2=x*x+y*y+z*z;
            if (d2<.64 || d2>225) continue;
            double fade=Math.min(1,Math.min((225-d2)/70,(10-Math.abs(y))*.65));
            // Cap projected size even when a flake passes very close to the eye.
            double radius=Math.min(.004+.0011*(i%8),.00175*Math.sqrt(d2));
            int tone=i%5==0 ? 0xa7a5a0 : i%3==0 ? 0x656563 : 0x494947;
            quad(out,x,y,z,radius,tone,(int)(s*fade*(89+9*(i%5))),false);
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
