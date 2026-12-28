package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.eo.EoCameraMath;

public final class GroundLodCheck implements VertexConsumer {
    float minX = 100, maxX = -100, minZ = 100, maxZ = -100, height;
    int count, colors;
    public VertexConsumer vertex(double x,double y,double z){
        minX=Math.min(minX,(float)x); maxX=Math.max(maxX,(float)x);
        minZ=Math.min(minZ,(float)z); maxZ=Math.max(maxZ,(float)z);
        height=Math.max(height,(float)y);
        if(!Double.isFinite(x+y+z))throw new AssertionError("nonfinite");
        return this;
    }
    public VertexConsumer color(int r,int g,int b,int a) {
        if (a!=255||r+g+b>740)throw new AssertionError("unpainted");
        colors=colors*31+((r*256+g)*256+b);return this;
    }
    public VertexConsumer uv(float u,float v) {return this;}
    public VertexConsumer overlayCoords(int u,int v) {return this;}
    public VertexConsumer uv2(int u,int v) {return this;}
    public VertexConsumer normal(float x,float y,float z){return this;}
    public void defaultColor(int r,int g,int b,int a) {}
    public void unsetDefaultColor() {}
    public void endVertex(){++count;}

    public static void main(String[] args) {
        double[] threshold={32,96,260};
        for(int i=0;i<3;++i){
            double d=threshold[i];
            if(GroundLod.choose(d,-1)!=i+1||GroundLod.choose(d-.1,-1)!=i||
                    GroundLod.choose(d*1.101,i)!=i+1||GroundLod.choose(d*.899,i+1)!=i)
                throw new AssertionError("threshold "+d);
            for(int n=-99;n<=99;n++)for(int old=i;old<=i+1;old++)
                if(GroundLod.choose(d*(1+n*.001),old)!=old)throw new AssertionError("jitter");
        }
        for (int i=0;i<EoCameraMath.POD_FOV.length;++i){
            double fov=EoCameraMath.POD_FOV[i];
            double projection=1/Math.tan(Math.toRadians(fov)*.5);
            double distance=800*GroundLod.ratio(projection,EoCameraMath.POD_FOV[0]);
            if(Math.abs(distance*EoCameraMath.MAGNIFICATION[i]-800)>1e-6)throw new AssertionError("FOV");
            System.out.printf("pod %.0fx %.2f m LOD%d%n",EoCameraMath.MAGNIFICATION[i],distance,GroundLod.choose(distance,3));
        }
        if(GroundLod.choose(80,3)!=1||GroundLod.choose(800,0)!=3||GroundLod.choose(10,3)!=0)
            throw new AssertionError("band skip");
        for(int model=0;model<6;model++){
            int previous=0;
            for(int side=0;side<4;side++){
                var out=new GroundLodCheck();
                GroundSilhouette.build(new GroundPaint(out,out,0x777733+side,0x773366+side),model,false);
                float width=out.maxX-out.minX,length=out.maxZ-out.minZ;
                if(out.count%24!=0||out.count<100||width<2.8||width>5||length<7||length>15||
                        out.height<2.5||out.height>10||out.colors==previous)throw new AssertionError("geometry "+model);
                previous=out.colors;
                if(side==0)System.out.printf("model %d: %.2f x %.2f x %.2f quads=%d%n",model,width,length,out.height,out.count/4);
            }
        }
    }
}
