package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.gal.GalPortraits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** One textured mesh and one vector pass. The client keeps the original line art. */
final class MiluProjection {
    final MiluRig rig=new MiluRig();
    private static final int[] U=axis(1200,440,720);
    private static final int[] V=axis(1600,340,540);
    private final float[] px=new float[U.length*V.length], py=new float[px.length];

    private final MiluIris left=new MiluIris(0), right=new MiluIris(1);
    private final float[] ix=new float[right.u.length], iy=new float[right.u.length];

    private static int[] axis(int end,int start,int stop) {
        return java.util.stream.IntStream.rangeClosed(0,end)
                .filter(i->i==end || i%40==0 || i>=start-280 && i<start && i%20==0 || i>=start && i<=stop && i%5==0).toArray();
    }

    void draw(GuiGraphics g,int x,int y,int w,int h,float alpha) {
        var tex=GalPortraits.tex("idle");
        Minecraft.getInstance().getTextureManager().getTexture(tex).setFilter(true,false);
        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(x,y,0);
            g.pose().scale(w/1200f,h/1600f,1);
            Matrix4f matrix=g.pose().last().pose();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,alpha);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0,tex);
            BufferBuilder b=Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            int n=U.length;
            for (int j=0;j<V.length;j++) for (int i=0;i<n;i++) {
                int k=j*n+i;
                rig.pose(U[i],V[j]);
                px[k]=(float)rig.x;
                py[k]=(float)rig.y;
                if (i==0 || j==0) continue;
                // Reserve the original mouth's blank surround for the lip curves.
                if (U[i]>580 && U[i]<=620 && V[j]>515 && V[j]<=540) continue;
                vertex(b,matrix,k-n-1,i-1,j-1);
                vertex(b,matrix,k-1,i-1,j);
                vertex(b,matrix,k,i,j);
                vertex(b,matrix,k-n,i,j-1);
            }
            BufferUploader.drawWithShader(b.end());
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.disableCull();
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            eye(b,matrix,left);
            eye(b,matrix,right);
            lips(b,matrix);
            if (rig.shine>.01) {
                rig.pose(610,727);
                oval(b,matrix,rig.x,rig.y,31+rig.shine*12,40+rig.shine*12,0x70ffad,(int)(rig.shine*75));
                oval(b,matrix,rig.x,rig.y,8,10,0xe0ffed,(int)(rig.shine*240));
            }
            BufferUploader.drawWithShader(b.end());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().popPose();
        }
    }

    private void vertex(BufferBuilder b,Matrix4f m,int k,int i,int j) {
        b.vertex(m,px[k],py[k],0).uv(U[i]/1200f,V[j]/1600f).endVertex();
    }

    private void eye(BufferBuilder b,Matrix4f m,MiluIris iris) {
        int ex=iris.ex, ey=iris.ey;
        double open=rig.openness;
        if (open<.38) {
            int opacity=(int)(230*(1-open/.38));
            for (int i=-8;i<8;i++) {
                lid(b,m,ex,ey,i,0,opacity);
                lid(b,m,ex,ey,i,3,opacity);
                lid(b,m,ex,ey,i+1,3,opacity);
                lid(b,m,ex,ey,i+1,0,opacity);
            }
        }
        if (open<.09) return;
        iris.shade(rig.pupilX,rig.pupilY,open);
        int opacity=(int)(255*Math.min(1,(open-.09)/.19));
        int stride=MiluIris.ROWS;
        for(int k=0;k<iris.u.length;k++) {
            rig.pose(ex+iris.u[k],ey+iris.v[k]);
            ix[k]=(float)rig.x;
            iy[k]=(float)rig.y;
            if(k<stride || k%stride==0) continue;
            irisPoint(b,m,iris,k-stride-1,opacity);
            irisPoint(b,m,iris,k-stride,opacity);
            irisPoint(b,m,iris,k,opacity);
            irisPoint(b,m,iris,k-1,opacity);
        }
    }

    private void irisPoint(BufferBuilder b,Matrix4f m,MiluIris iris,int k,int opacity) {
        color(b,m,ix[k],iy[k],iris.rgb[k],opacity);
    }

    private void lid(BufferBuilder b,Matrix4f m,double ex,double ey,int i,int offset,int opacity) {
        rig.pose(ex+5*i,ey-1.1*i);
        color(b,m,rig.x,rig.y+offset-1.5,0xc1ffd0,opacity);
    }

    private void lips(BufferBuilder b,Matrix4f m) {
        double half=10+rig.smile*7;
        for (int i=0;i<16;i++) {
            double a=i/8.-1, c=a+.125;
            lipPoint(b,m,a,half,false);
            lipPoint(b,m,a,half,true);
            lipPoint(b,m,c,half,true);
            lipPoint(b,m,c,half,false);
        }
    }

    private void lipPoint(BufferBuilder b,Matrix4f m,double t,double half,boolean lower) {
        double curve=1-t*t;
        rig.pose(600+half*t,526-2*t+curve*(rig.smile*4+(lower ? 8 : -5)*rig.mouth)+(lower ? 1.8 : 0));
        color(b,m,rig.x,rig.y,0xb6ffd3,244);
    }

    private static void oval(BufferBuilder b,Matrix4f m,double x,double y,double rx,double ry,int rgb,int alpha) {
        for(int i=0;i<14;i++) {
            double a=i*Math.PI/14,c=(i+1)*Math.PI/14;
            double u=x+rx*Math.cos(a), v=x+rx*Math.cos(c);
            double l=ry*Math.sin(a),r=ry*Math.sin(c);
            color(b,m,u,y-l,rgb,alpha);
            color(b,m,v,y-r,rgb,alpha);
            color(b,m,v,y+r,rgb,alpha);
            color(b,m,u,y+l,rgb,alpha);
        }
    }

    private static void color(BufferBuilder b,Matrix4f m,double x,double y,int rgb,int a) {
        b.vertex(m,(float)x,(float)y,0).color(rgb>>16,(rgb>>8)&255,rgb&255,a).endVertex();
    }
}

