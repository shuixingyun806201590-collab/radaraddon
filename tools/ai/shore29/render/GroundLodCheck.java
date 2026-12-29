package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.farshell.GroundImage;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import com.yourname.radaraddon.client.eo.EoCameraMath;

public final class GroundLodCheck implements VertexConsumer {
    float minX = 100, maxX = -100, minZ = 100, maxZ = -100, height;
    int count, colors;
    boolean textured;
    public VertexConsumer vertex(double x,double y,double z){
        minX=Math.min(minX,(float)x); maxX=Math.max(maxX,(float)x);
        minZ=Math.min(minZ,(float)z); maxZ=Math.max(maxZ,(float)z);
        height=Math.max(height,(float)y);
        if(!Double.isFinite(x+y+z))throw new AssertionError("nonfinite");
        return this;
    }
    public VertexConsumer color(int r,int g,int b,int a) {
        if (a!=255||(!textured && r+g+b>740))throw new AssertionError("unpainted");
        colors=colors*31+((r*256+g)*256+b);return this;
    }
    public VertexConsumer uv(float u,float v) {return this;}
    public VertexConsumer overlayCoords(int u,int v) {return this;}
    public VertexConsumer uv2(int u,int v) {return this;}
    public VertexConsumer normal(float x,float y,float z){return this;}
    public void defaultColor(int r,int g,int b,int a) {}
    public void unsetDefaultColor() {}
    public void endVertex(){++count;}

    private static void checkMesh(String name) throws java.io.IOException {
        var assets=java.nio.file.Path.of("src/main/resources/assets/radaraddon");
        String texture=name.replace("_lod2","")+".png";
        if(!java.nio.file.Files.isRegularFile(assets.resolve("textures/vehicle").resolve(texture)))
            throw new AssertionError(texture);
        var json=java.nio.file.Files.readString(assets.resolve("vehicle_models").resolve(name+".json"));
        var out=new GroundLodCheck();
        out.textured=true;
        var pose=new com.mojang.blaze3d.vertex.PoseStack();
        for(var node:com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("nodes"))
            new VehicleNode(node.getAsJsonObject()).draw(pose,out,0,0,VehiclePose.REST);
        if(out.count==0||out.count%4!=0||out.height<=0)throw new AssertionError(name);
        System.out.println(name+" triangles="+out.count/4);
    }

    private static void vehicles() throws java.io.IOException {
        String[] names={"tor","gepard","smerch","t72"};
        long[] roots=new long[8];
        byte[] skins=new byte[8];
        for(int i=0;i<8;i++){
            roots[i]=BlockPos.asLong(-191-i,64,17);
            skins[i]=GroundImage.vehicleSkin(GroundImage.TOR+i%4,i%4,3,i>=4);
        }
        GroundScene.accept(new GroundImage(new ResourceLocation("minecraft","overworld"),roots,skins),0);
        if(GroundScene.vehicleLevel(800,1)!=1||GroundScene.vehicleLevel(1501,3)!=3)
            throw new AssertionError("zoom or outer range");
        var projection=new Matrix4f().perspective((float)Math.toRadians(70),1.6f,.05f,512);
        for(int distance:new int[]{180,191,220,300,1500}){
            GroundScene.begin(projection,1,true,70);
            for(int i=0;i<8;i++){
                int level=GroundScene.proxyLevel(i,distance);
                String expected=names[i%4]+(i>=4?"_wreck":"")+"_lod2";
                if(level!=2||!expected.equals(GroundGeometry.vehicleModel(GroundGeometry.model(skins[i]),level)))
                    throw new AssertionError(expected+" at "+distance);
                if(distance==191)checkMesh(expected);
                if(distance<=384 && (GroundScene.nativeLevel(BlockPos.of(roots[i]),skins[i]&7,distance,-1)<0
                        ||GroundScene.proxyLevel(i,distance)!=-1))throw new AssertionError("double draw "+i);
            }
            GroundScene.end();
        }
        GroundScene.begin(projection,2,true,70);
        if(GroundScene.proxyLevel(0,2501)!=-1)throw new AssertionError("range");
        if(GroundScene.nativeLevel(BlockPos.of(roots[0]),GroundImage.GEPARD,180,-1)<0
                || GroundScene.proxyLevel(0,180)!=-1)throw new AssertionError("replacement");
        GroundScene.end();
        GroundScene.begin(projection,41,true,70);
        if(GroundScene.active())throw new AssertionError("stale snapshot");
        GroundScene.end();
        System.out.println("8 vehicles x 5 ranges, BER handoff and expiry passed");
    }

    public static void main(String[] args) throws java.io.IOException {
        vehicles();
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
