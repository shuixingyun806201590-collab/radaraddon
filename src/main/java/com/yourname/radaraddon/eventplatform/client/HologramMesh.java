package com.yourname.radaraddon.eventplatform.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.renderer.GameRenderer;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix4f;

/** Two static meshes per active projection. Geometry is replaced on vehicle changes only. */
final class HologramMesh implements AutoCloseable {
    private static final BufferBuilder BUILDER=new BufferBuilder(32768);
    private static final int[][] FACES={{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}};
    private static final int[] SHADES={146,196,98,255,176,225};
    private VertexBuffer hull, cage;
    private final Matrix4f transform = new Matrix4f();

    // The samples use sixteenths, so the usual 12-bit block Y would wrap at 256 blocks.
    private static long key(int x,int y,int z) {
        return ((x&0x1fffffL)<<42) | ((y&0x1fffffL)<<21) | (z&0x1fffffL);
    }

    void load(CompoundTag packet) {
        close();
        int[] data=packet.getIntArray("points");
        if (data.length==0 || data.length>8192*3 || data.length%3!=0) return;
        var cells=new LongOpenHashSet(data.length/3);
        for (int i=0;i<data.length;i+=3) cells.add(key(data[i],data[i+1],data[i+2]));
        BUILDER.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for (int i=0;i<data.length;i+=3) {
            int x=data[i],y=data[i+1],z=data[i+2];
            for (int face=0;face<6;face++) {
                int d=(face&1)==0 ? -16 : 16;
                long adjacent=key(x+(face<2?d:0),y+(face/2==1?d:0),z+(face>=4?d:0));
                if (cells.contains(adjacent)) continue;
                int value=SHADES[face];
                for (int n:FACES[face])
                    BUILDER.vertex(x/16.+((n&1)==0?-.48:.48), y/16.+((n&2)==0?-.48:.48), z/16.+((n&4)==0?-.48:.48))
                            .color(value,value,value,158).endVertex();
            }
        }
        hull=upload();
        double a=packet.getDouble("hx"),b=packet.getDouble("hy"),c=packet.getDouble("hz");
        BUILDER.begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
        for (int i=-1;i<=1;i+=2) for (int j=-1;j<=1;j+=2) {
            line(-a,b*i,c*j,a,b*i,c*j,235);
            line(a*i,-b,c*j,a*i,b,c*j,235);
            line(a*i,b*j,-c,a*i,b*j,c,235);
        }
        int divisions=Math.max(2,Math.min(20,(int)Math.max(a,c)));
        for (int i=1;i<divisions;i++) {
            double ratio=2.*i/divisions-1;
            line(-a,-b+.04,c*ratio,a,-b+.04,c*ratio,110);
            line(a*ratio,-b+.04,-c,a*ratio,-b+.04,c,110);
        }
        cage=upload();
    }

    private static void line(double x,double y,double z,double x2,double y2,double z2,int alpha) {
        BUILDER.vertex(x,y,z).color(255,255,255,alpha).endVertex();
        BUILDER.vertex(x2,y2,z2).color(255,255,255,alpha).endVertex();
    }

    private static VertexBuffer upload() {
        var vertices=BUILDER.endOrDiscardIfEmpty();
        if (vertices==null) return null;
        VertexBuffer gpu=new VertexBuffer(VertexBuffer.Usage.STATIC);
        gpu.bind();
        try { gpu.upload(vertices); }
        finally { VertexBuffer.unbind(); }
        return gpu;
    }

    void draw(Matrix4f pose, int color) {
        if (hull==null || cage==null) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableCull();
        transform.set(RenderSystem.getModelViewMatrix()).mul(pose);
        var saved=RenderSystem.getShaderColor();
        float r=saved[0], g=saved[1], b=saved[2], a=saved[3];
        RenderSystem.setShaderColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,
                ShaderPipelineCompat.packInUse()?1f:.76f);
        var shader=GameRenderer.getPositionColorShader();
        try {
            hull.bind();
            hull.drawWithShader(transform,RenderSystem.getProjectionMatrix(),shader);
            cage.bind();
            cage.drawWithShader(transform,RenderSystem.getProjectionMatrix(),shader);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(r,g,b,a);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    @Override public void close() {
        if (hull!=null) hull.close();
        if (cage!=null) cage.close();
        hull=cage=null;
    }
}
