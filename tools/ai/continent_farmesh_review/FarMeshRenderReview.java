package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.*;
import java.nio.ByteBuffer;
import java.util.*;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/** Actual CPU builder output, not a replacement renderer. The external BufferBuilder fixture captures attributes only. */
public final class FarMeshRenderReview {
    private static int checks;
    private static void require(boolean ok,String why) {checks++; if(!ok)throw new AssertionError(why);}
    private static short[] filled(int count,int y){short[] a=new short[count];Arrays.fill(a,(short)y);return a;}
    private static DhGroundTile colours(DhGroundTile t) {
        int[] kind=DhGroundColours.kinds(t);
        byte[] codes=new byte[kind.length];
        for(int i=0;i<codes.length;i++)codes[i]=DhGroundColours.code(0,kind[i]);
        return new DhGroundTile(t.tier,t.tx,t.tz,t.sea,t.floor,t.heights,t.biomes,new short[]{0},codes,t.truth,t.corners,
                t.cornerFrom,t.heightFrom,t.cornerWater,t.fine,t.heightWater);
    }
    private static DhGroundTile flat(int ground,int water,boolean truth) {
        short[] h=filled(100,ground),c=filled(121,ground),cw=filled(121,water),hw=filled(100,water);
        return colours(new DhGroundTile(0,0,0,(short)63,(short)-64,h,new short[64],null,null,null,c,
                truth?new byte[121]:null,truth?new byte[100]:null,cw,null,hw));
    }
    private static int ground(int x,int z){return z>0&&z<8?90:110;}
    private static int water(int x,int z){return z>0&&z<8?100:DhGroundTile.NO_WATER;}
    private static DhGroundTile river(int tx) {
        short[] h=new short[100],c=new short[121],cw=new short[121],hw=new short[100];
        for(int i=-1;i<=8;i++)for(int j=-1;j<=8;j++){
            int x=tx*64+i*8+4,z=j*8+4,k=DhGroundTile.at(i,j);h[k]=(short)ground(x,z);hw[k]=(short)water(x,z);
        }
        for(int i=-1;i<=9;i++)for(int j=-1;j<=9;j++){
            int x=tx*64+i*8,z=j*8,k=(i+1)*11+j+1;c[k]=(short)ground(x,z);cw[k]=(short)water(x,z);
        }
        DhGroundTile tile=new DhGroundTile(0,tx,0,(short)63,(short)-64,h,new short[64],null,null,null,c,null,null,cw,null,hw);
        DhGroundFine fine=DhGroundFine.make(FarMeshRenderReview::ground,tile,1,true,true);
        short[] wx=filled(72,DhGroundTile.NO_WATER),wz=filled(72,DhGroundTile.NO_WATER);
        for(int i=0;i<8;i++)for(int j=0;j<=8;j++)if(fine.hasEdgeX(i,j))wx[DhGroundFine.edgeXAt(i,j)]=(short)water(tx*64+i*8+4,j*8);
        for(int i=0;i<=8;i++)for(int j=0;j<8;j++)if(fine.hasEdgeZ(i,j))wz[DhGroundFine.edgeZAt(i,j)]=(short)water(tx*64+i*8,j*8+4);
        return colours(tile.withFine(fine.withWater(wx,wz)));
    }
    private static ByteBuffer build(DhGroundTile t) {
        BufferBuilder b=new BufferBuilder(8192);b.begin(null,null);
        boolean[] water=new boolean[1];
        int count=DhGroundMeshBuild.tile(b,t,0,0,0,false,false,k->true,null,0,null,null,water);
        require(count==b.vertices(),"CPU builder vertex accounting");
        return b.end().vertexBuffer();
    }
    private static boolean water(ByteBuffer b,int v){return (b.get(v*32+23)&255)<128;}
    private static double surface(ByteBuffer b,double x,double z,boolean wet) {
        int vertices=b.remaining()/32;
        for(int q=0;q+2<vertices;q+=3){
            if(water(b,q)!=wet)continue;
            double ax=b.getFloat(q*32),az=b.getFloat(q*32+8),bx=b.getFloat((q+1)*32),bz=b.getFloat((q+1)*32+8),cx=b.getFloat((q+2)*32),cz=b.getFloat((q+2)*32+8);
            double den=(bz-cz)*(ax-cx)+(cx-bx)*(az-cz);if(Math.abs(den)<1e-10)continue;
            double a=((bz-cz)*(x-cx)+(cx-bx)*(z-cz))/den,beta=((cz-az)*(x-cx)+(ax-cx)*(z-cz))/den,gamma=1-a-beta;
            if(a < -1e-6 || beta < -1e-6 || gamma < -1e-6)continue;
            return a*b.getFloat(q*32+4)+beta*b.getFloat((q+1)*32+4)+gamma*b.getFloat((q+2)*32+4);
        }
        return Double.NaN;
    }
    public static void main(String[] args) {
        DhGroundTile high=flat(96,100,false);
        ByteBuffer highMesh=build(high);
        int waterVertices=0;
        for(int v=0;v<highMesh.remaining()/32;v++)if(water(highMesh,v)){
            waterVertices++;require(Math.abs(highMesh.getFloat(v*32+4)-101.05)<1e-4,"renderer flattened high river to sea");
        }
        require(waterVertices==64*6,"uniform local water unnecessarily multiplied geometry");
        ByteBuffer dry=build(flat(40,DhGroundTile.NO_WATER,true));
        for(int v=0;v<dry.remaining()/32;v++)require(!water(dry,v),"explicit true dry basin was flooded at sea");
        DhGroundTile left=river(-1),right=river(0);
        ByteBuffer lm=build(left),rm=build(right);
        require(Math.abs(surface(lm,0,4,true)-101.05)<1e-4,"rendered left tile broke a narrow river at its fine edge");
        require(Math.abs(surface(rm,0,4,true)-101.05)<1e-4,"rendered right tile broke a narrow river at its fine edge");
        require(Math.abs(DhGroundWater.surface(left,8,0.5)-101.05)<1e-8,"colour water disagrees at last-cell fine midpoint");
        for(int i=0;i<8;i++)for(int j=0;j<8;j++)for(double u:new double[]{0.2,0.5,0.8})for(double v:new double[]{0.2,0.5,0.8}){
            double x=-64+(i+u)*8,z=(j+v)*8;
            require(Math.abs(surface(lm,x,z,false)-(DhGroundColours.height(left,i+u,j+v)+1))<1e-5,
                    "actual adaptive ground triangles differ from server colour heights");
        }
        Registry<Biome> biomes=new Registry<>();biomes.add(0,new Biome(0.5f,0x3f76e4,0x70a344,0x60a040));
        Map<Integer,DhGroundLook> looks=new HashMap<>();
        int[] highPixels=DhGroundMeshColours.pixels(high,biomes,looks);
        for(int k=1024;k<2048;k++)require((highPixels[k]>>>24)<128,"high water texture was classified land");
        int[] dryPixels=DhGroundMeshColours.pixels(flat(40,DhGroundTile.NO_WATER,true),biomes,looks);
        for(int k=1024;k<2048;k++)require((dryPixels[k]>>>24)==255,"known dry texture retained water alpha");
        int[] riverPixels=DhGroundMeshColours.pixels(left,biomes,looks);
        require((riverPixels[1024+31*32+1]>>>24)<128,"fine-edge narrow-river texture lost water");
        var column=new DhGroundTruthApply.Column(-60,4,90,DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0);
        DhGroundTile drained=DhGroundTruthApply.apply(List.of(column),k->k==left.key()?left:null,0).get(left.key());
        require(drained.fine==null,"water-only truth correction kept unchecked fine river water");
        require(Double.isNaN(DhGroundWater.surface(drained,0.5,0.5)),"water-only true dry middle stayed wet");
        FarMeshSeamReview.run();
        System.out.println("CPU_RENDER PASS checks="+checks+" high_water_y=101.05 uniform_water_vertices="+waterVertices
                +" narrow_river_shared_edge=true fine_ground_colour_agreement=true GPU_executed=false");
    }
}
