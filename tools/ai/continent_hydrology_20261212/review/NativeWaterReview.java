import com.google.gson.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.*;

/** Extra native-column checks specifically for the user's mountain lakes, depth and connected confluences. */
public final class NativeWaterReview {
    static int checks;
    static void check(boolean yes,String why){checks++;if(!yes)throw new AssertionError(why);}
    static String biome(NativeDensityReview.Generator g,int x,int y,int z){return g.biomes().getNoiseBiome(x>>2,y>>2,z>>2,g.state().sampler())
        .unwrapKey().map(k->k.location().toString()).orElse("unkeyed");}
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path pack=Path.of(args[0]),work=Path.of(args[2]);long seed=Long.parseLong(args[1]);
        ZoneTerrain.set(NativeDensityReview.table(seed));
        var gen=NativeDensityReview.generator(NativeDensityReview.load(pack,3),seed);
        boolean rebuild=args.length>3&&args[3].equals("--rebuild-guide");
        ContinentGuide guide=rebuild?NativeDensityReview.build(seed,gen):NativeDensityReview.read(work.resolve("guide-v3-"+seed+".bin"));
        if(rebuild)NativeDensityReview.save(guide,work.resolve("guide-v3-"+seed+".bin"));
        ContinentTerrain.set(guide);
        JsonObject result=new JsonObject();result.addProperty("seed",seed);JsonArray lakes=new JsonArray();
        double[] water=new double[6];int nativeWaterColumns=0,shoreEscape=0;
        for(int k=0;k<guide.lakes();k++){
            var lake=guide.lake(k);int cx=(int)Math.floor(lake.x),cz=(int)Math.floor(lake.z);
            int minRim=10000,maxRim=-10000,higher=0,interior=0;JsonArray biomes=new JsonArray();
            for(int a=0;a<32;a++){
                double theta=a*Math.PI*2/32;
                double dx=lake.rimX(theta)-lake.x,dz=lake.rimZ(theta)-lake.z;
                int sx=(int)Math.round(lake.x+dx*1.45),sz=(int)Math.round(lake.z+dz*1.45);
                int h=gen.top(sx,sz);minRim=Math.min(minRim,h);maxRim=Math.max(maxRim,h);if(h>lake.level+10)higher++;
                if(a%4==0)biomes.add(biome(gen,sx,h,sz));
                for(double q:new double[]{0,.3,.6,.9}){
                    int x=(int)Math.round(lake.x+dx*q),z=(int)Math.round(lake.z+dz*q);
                    check(guide.water(x,z,water)&&water[0]<0,"missing lake interior");
                    int actual=gen.top(x,z);nativeWaterColumns++;interior++;
                    check(actual==(int)water[1],"native bed mismatch at lake "+k+" "+x+","+z+" "+actual+" != "+water[1]);
                    check(water[2]==lake.level,"lake surface is not level");
                    if(q==0)check(lake.level-actual>=35,"giant lake centre too shallow");
                }
                // Find an actual interior shoreline block, then verify dry cardinal neighbours contain its water level.
                int bx=(int)Math.round(lake.x+dx*(1-1.0/Math.min(lake.radiusX,lake.radiusZ)));
                int bz=(int)Math.round(lake.z+dz*(1-1.0/Math.min(lake.radiusX,lake.radiusZ)));
                if(guide.water(bx,bz,water)&&water[0]<0){double wl=water[2];
                    for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){int x=bx+d[0],z=bz+d[1];
                        if(guide.water(x,z,water)&&water[0]<0)continue;
                        if(gen.top(x,z)<wl)shoreEscape++;
                    }
                }
            }
            JsonObject row=new JsonObject();row.addProperty("mountain",lake.mountain);row.addProperty("x",cx);row.addProperty("z",cz);
            row.addProperty("waterY",lake.level);row.addProperty("bedY",gen.top(cx,cz));row.addProperty("diameterX",lake.radiusX*2);
            row.addProperty("diameterZ",lake.radiusZ*2);row.addProperty("rimMinY",minRim);row.addProperty("rimMaxY",maxRim);
            row.addProperty("rimSamplesAboveWaterPlus10",higher);row.addProperty("rimSamples",32);row.add("surroundingBiomes",biomes);lakes.add(row);
            if(lake.mountain)check(maxRim>lake.level+25&&higher>=16,"mountain lake not enclosed by substantial higher ground: "+row);
        }
        int trunkSamples=0,minWidth=999,minDepth=999;JsonArray jumps=new JsonArray();int maxStep=0,pairs=0;
        for(int i=0;i<guide.riverPoints();i+=Math.max(1,guide.riverPoints()/512)){
            if(guide.pointWidth(i)<ContinentShaping.MAIN_WIDTH_MIN)continue;
            int x=Math.round(guide.pointX(i)),z=Math.round(guide.pointZ(i));
            if(!guide.water(x,z,water)||water[0]>=0||water[5]!=1)continue;
            int top=gen.top(x,z),depth=(int)water[2]-top;minDepth=Math.min(minDepth,depth);nativeWaterColumns++;
            check(depth>=20,"native trunk centre depth below 20 at "+x+","+z+": "+depth);
            int a=Math.max(0,i-1),b=Math.min(guide.riverPoints()-1,i+1);
            double dx=guide.pointX(b)-guide.pointX(a),dz=guide.pointZ(b)-guide.pointZ(a),len=Math.hypot(dx,dz);
            if(len==0)continue;double nx=-dz/len,nz=dx/len;int width=1;
            for(int side:new int[]{-1,1})for(int t=1;t<=256;t++){
                int xx=(int)Math.round(x+nx*t*side),zz=(int)Math.round(z+nz*t*side);
                if(!guide.water(xx,zz,water)||water[0]>=0)break;
                width++;
                if(t%8==0){int h=gen.top(xx,zz);nativeWaterColumns++;check(h<water[2],"planned cross-section contains dry rock");}
            }
            minWidth=Math.min(minWidth,width);check(width>=100,"native connected main channel narrower than 100: "+width);
            trunkSamples++;
        }
        // Inspect all parts of each section, not only its centre: neighbouring branches can overlap near their banks.
        for(int i=0;i<guide.riverPoints();i+=7){
            int ia=Math.max(0,i-1),ib=Math.min(guide.riverPoints()-1,i+1);
            double tx=guide.pointX(ib)-guide.pointX(ia),tz=guide.pointZ(ib)-guide.pointZ(ia),norm=Math.hypot(tx,tz);
            if(norm==0)continue;
            for(double lateral:new double[]{-.4,-.2,0,.2,.4}){
                int x=(int)Math.round(guide.pointX(i)-tz/norm*guide.pointWidth(i)*lateral);
                int z=(int)Math.round(guide.pointZ(i)+tx/norm*guide.pointWidth(i)*lateral);
                if(!guide.water(x,z,water)||water[0]>=0)continue;int wl=(int)water[2];
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})if(guide.water(x+d[0],z+d[1],water)&&water[0]<0){
                    int step=Math.abs(wl-(int)water[2]);pairs++;maxStep=Math.max(maxStep,step);
                    if(step>4&&jumps.size()<12){JsonObject e=new JsonObject();e.addProperty("x",x);e.addProperty("z",z);e.addProperty("level",wl);e.addProperty("neighbourLevel",water[2]);jumps.add(e);}
                }
            }
        }
        result.add("lakes",lakes);result.addProperty("nativeWaterColumns",nativeWaterColumns);result.addProperty("shoreEscapeSamples",shoreEscape);
        result.addProperty("trunkCrossSections",trunkSamples);result.addProperty("minimumTrunkWidth",minWidth);result.addProperty("minimumTrunkCentreDepth",minDepth);
        result.addProperty("adjacentWaterPairs",pairs);result.addProperty("maximumAdjacentWaterStep",maxStep);result.add("stepExamplesOver4",jumps);
        result.addProperty("checks",checks);Files.writeString(work.resolve("native-water-"+seed+".json"),new GsonBuilder().setPrettyPrinting().create().toJson(result)+"\n");
        System.out.println(result);check(shoreEscape==0,"unintended lake shoreline escapes");
        check(maxStep<=4,"unblended adjacent water heads over four blocks; inspect step examples");
        System.out.println("NATIVE_WATER_PASS seed="+seed+" checks="+checks);
    }
}
