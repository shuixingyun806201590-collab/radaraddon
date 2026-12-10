package flightperf;

import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.worldgen.zone.*;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.*;
import java.lang.reflect.*;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Disposable-world preflight only: checks the actual modded runtime against the previous detached column path. */
final class FlightHeightValidation {
    static CompletableFuture<String> result;
    static Object field(Object value,String name)throws Exception {
        Field f=value.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(value);
    }
    static Method method(Class<?> type,Class<?> result,Class<?>... parameters) {
        return Arrays.stream(type.getMethods()).filter(m->m.getReturnType()==result&&Arrays.equals(m.getParameterTypes(),parameters)).findFirst().orElseThrow();
    }
    static void start(ServerLevel level) {
        var capture=AmmoVanillaHeightCapture.tryCapture(level);
        if(capture==null)throw new IllegalStateException("Actual height capture unavailable");
        CityTerrain cityTerrain;
        Method cityBefore;
        try {
            if("1".equals(System.getenv("FLIGHT_VALIDATE_CITY"))) {
                Class<?> noise=Class.forName("com.yourname.radaraddon.campaign.CampaignCityNoise");
                Method approved=noise.getDeclaredMethod("capture",ServerLevel.class);approved.setAccessible(true);
                if(approved.invoke(null,level)==null)throw new IllegalStateException("Actual city cache capture unavailable");
                Class<?> cities=Class.forName("com.yourname.radaraddon.campaign.CampaignCities");
                Method entry=cities.getDeclaredMethod("genTerrain",ServerLevel.class);entry.setAccessible(true);
                cityTerrain=(CityTerrain)entry.invoke(null,level);
                cityBefore=Class.forName("com.yourname.radaraddon.campaign.CampaignTerrain").getDeclaredMethod("genRaw",ServerLevel.class,int.class,int.class,Heightmap.Types.class);
                cityBefore.setAccessible(true);
            } else {cityTerrain=null;cityBefore=null;}
        } catch(ReflectiveOperationException failure) {throw new IllegalStateException("City validation setup",failure);}
        var road = new java.util.concurrent.atomic.AtomicReference<RoadTerrain>();
        result=new CompletableFuture<>();
        Thread worker=new Thread(()->{
            try {
                Object column=capture.column();
                var settings=(Holder<NoiseGeneratorSettings>)field(column,"settings");
                var noises=(HolderGetter<?>)field(column,"noises");
                long seed=(long)field(column,"seed");
                var height=(LevelHeightAccessor)field(column,"height");
                var terrain=(TerrainWorldSnapshot)field(column,"terrain");
                try(TerrainWorldScope scope=terrain==null?null:TerrainWorldSnapshot.bind(terrain)) {
                    var recipe=(NoiseGeneratorSettings)method(Holder.class,Object.class).invoke(settings);
                    RandomState state=(RandomState)method(RandomState.class,RandomState.class,NoiseGeneratorSettings.class,HolderGetter.class,long.class).invoke(null,recipe,noises,seed);
                    NoiseBasedChunkGenerator oracle=new NoiseBasedChunkGenerator((BiomeSource)field(column,"biomes"),settings);
                    Method old=method(NoiseBasedChunkGenerator.class,int.class,int.class,int.class,Heightmap.Types.class,LevelHeightAccessor.class,RandomState.class);
                    Method roadColumn=null;
                    if(road.get()!=null){roadColumn=road.get().getClass().getDeclaredMethod("column",int.class,int.class,int.class);roadColumn.setAccessible(true);}
                    int checks=0,cityChecks=0,roadChecks=0,min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
                    int[][] chunks={{8861>>4,13295>>4},{20000>>4,9000>>4},{4068>>4,9519>>4},{-1,-1}};
                    for(int[] chunk:chunks)for(int ix=0;ix<9;ix++)for(int iz=0;iz<9;iz++) {
                        int x=(chunk[0]<<4)+(ix==8?15:ix*2),z=(chunk[1]<<4)+(iz==8?15:iz*2);
                        int expected=(int)old.invoke(oracle,x,z,Heightmap.Types.valueOf("OCEAN_FLOOR_WG"),height,state);
                        int actual=capture.column().sample(x,z);
                        if(actual!=expected)throw new AssertionError("height mismatch "+x+","+z+" expected="+expected+" actual="+actual);
                        if(actual==Integer.MIN_VALUE)throw new AssertionError("unknown height");
                        min=Math.min(min,actual);max=Math.max(max,actual);checks++;
                        if(cityTerrain!=null) {
                            int gridX=x&~7,gridZ=z&~7;
                            int floor=(int)cityBefore.invoke(null,level,gridX,gridZ,Heightmap.Types.valueOf("OCEAN_FLOOR_WG"));
                            int surface=(int)cityBefore.invoke(null,level,gridX,gridZ,Heightmap.Types.valueOf("WORLD_SURFACE_WG"));
                            if(cityTerrain.ground(x,z)!=floor-1||cityTerrain.water(x,z)!=(surface>floor?surface-1:Integer.MIN_VALUE))
                                throw new AssertionError("city ground/water mismatch "+x+","+z);
                            cityChecks++;
                        }
                        if(road.get()!=null) {
                            int[] expectedPair=road.get().column(x,z);
                            for(int spacing:new int[]{2,8,32}) {
                                int[] optimized=(int[])roadColumn.invoke(road.get(),x,z,spacing);
                                if(!Arrays.equals(expectedPair,optimized))throw new AssertionError("road paired height mismatch "+x+","+z+" spacing="+spacing);
                                roadChecks++;
                            }
                        }
                    }
                    if(max==min)throw new AssertionError("fixture has no varied terrain heights");
                    result.complete("HEIGHT_RUNTIME_PASS checks="+checks+" min="+min+" max="+max+" snapshot="+(terrain!=null)+" cityEntryChecks="+cityChecks+" roadChecks="+roadChecks);
                }
            } catch(Throwable failure) {result.completeExceptionally(failure);}
        },"radaraddon-base-height-validation");
        if(cityTerrain!=null)try {
            Class<?> roadNoise=Class.forName("com.yourname.radaraddon.campaign.CampaignRoadNoise");
            Method approved=roadNoise.getDeclaredMethod("capture",ServerLevel.class,Class.forName("com.yourname.radaraddon.campaign.road.RoadArea"),Thread.class);
            approved.setAccessible(true);
            road.set((RoadTerrain)approved.invoke(null,level,null,worker));
            if(road.get()==null)throw new IllegalStateException("Actual road cache capture unavailable");
        }catch(ReflectiveOperationException failure){throw new IllegalStateException("Road validation setup",failure);}
        worker.setDaemon(true);worker.start();
    }
}
