"""Project-service boundaries only; all net.minecraft and Gson/fastutil classes come from the official MC 1.20.1 runtime."""
P = 'com/yourname/radaraddon/'
FIXTURES = {
P+'RadarAddonMod.java': '''package com.yourname.radaraddon; public final class RadarAddonMod {public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("native-village-checks");}''',
P+'vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2; public final class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object l){return l!=null;} public static boolean isShipyardClaimChunk(Object l,int x,int z){return false;}}''',
P+'dh/DhPoiServer.java': '''package com.yourname.radaraddon.dh;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.campaign.NativeVillageChecks;
public final class DhPoiServer {public static boolean enabled=true,budget=true,viewer=true; public static boolean available(ServerLevel l){return enabled&&viewer;} public static boolean hasBudget(ServerLevel l){return budget;}
public static boolean observes(ServerLevel l,double x,double z,double extent){return enabled&&viewer;} public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){return NativeVillageChecks.prepare(l,x,z,owner);}
public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){NativeVillageChecks.release(l,x,z,owner);} public static void changed(ServerLevel l,int x,int z){NativeVillageChecks.changed(l,x,z);}}''',
P+'dhground/DhGroundObjectServer.java': '''package com.yourname.radaraddon.dhground; import java.util.UUID;import net.minecraft.server.level.ServerLevel;
public final class DhGroundObjectServer {public static boolean observes(ServerLevel l,double x,double z,double e){return false;} public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){throw new AssertionError("native village used legacy preparation");} public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){throw new AssertionError("native village used legacy release");} public static void changed(ServerLevel l,int x,int z){}}''',
P+'dhground/DhGroundConfig.java': '''package com.yourname.radaraddon.dhground;public final class DhGroundConfig {public static boolean meshObjectsCities(){return false;} public static boolean meshObjectsGenerate(){return false;} public static double meshObjectsGenerationMaxMspt(){return 35;}}''',
P+'campaign/road/RoadKind.java': '''package com.yourname.radaraddon.campaign.road;public final class RoadKind {public static boolean built(byte kind){return true;} public static boolean elevated(byte kind){return false;}}''',
P+'campaign/road/RoadGraph.java': '''package com.yourname.radaraddon.campaign.road; public final class RoadGraph {public final java.util.List<RoadEdge> edges=new java.util.ArrayList<>();}''',
P+'campaign/BoundaryFixtures.java': '''package com.yourname.radaraddon.campaign;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.Vec3;
class CampaignConfig {double roads;double get(String key){return roads;}}
class CampaignSavedData {int zoneCount(){return 4;}static CampaignSavedData get(ServerLevel l){return new CampaignSavedData();}boolean enabled=true,paused;long clock;final CampaignConfig config=new CampaignConfig();final Map<Integer,CampaignNode> nodes=new LinkedHashMap<>();final Map<Long,CampaignUnit> units=new LinkedHashMap<>();}
class CampaignVillageData {final Map<String,CampaignVillageSite> sites=new LinkedHashMap<>();final Set<Long> owned=new HashSet<>();final Map<Long,BlockState> paths=new HashMap<>();int dirty;void setDirty(){dirty++;}static CampaignVillageData get(ServerLevel l){return ((NativeVillageChecks.ProbeLevel)l).data;}}
class CampaignUnit {boolean retired;CampaignKind kind=new CampaignKind();Vec3 pos=Vec3.ZERO;boolean alive(){return true;}static void vector(net.minecraft.nbt.CompoundTag t,String n,Vec3 v){}static Vec3 vector(net.minecraft.nbt.CompoundTag t,String n){return Vec3.ZERO;}}
class CampaignKind {boolean mobile(){return false;}}
class CampaignVehicles {static boolean vehicle(CampaignKind k){return false;}}
class CampaignBases {static double distance=1000;static double nearFlat(ServerLevel l,Vec3 p){return distance;}static int extent(CampaignKind k){return 10;}}
class CampaignConstruction {
 static boolean active,spare;
 static boolean enabled(ServerLevel l){return active;}
 static boolean spareConstruction(ServerLevel l){return active&&spare;}
 static boolean roadsideTurn(ServerLevel l){return false;}
 static boolean valid(ServerLevel l,int x,int z){return true;}
 static boolean prepare(ServerLevel l,UUID owner,long key){
  if(!enabled(l))throw new AssertionError("unexpected construction claim");
  return NativeVillageChecks.prepare(l,(int)key,(int)(key>>>32),owner);
 }
 static void release(ServerLevel l,UUID owner,long key){NativeVillageChecks.release(l,(int)key,(int)(key>>>32),owner);}
 static void release(ServerLevel l,UUID owner){
  for(long key:Set.copyOf(((NativeVillageChecks.ProbeLevel)l).holds.getOrDefault(owner,Set.of())))release(l,owner,key);
 }
}
class CampaignBudget {static boolean permitted=true;static long nanos=Long.MAX_VALUE;static long remaining(){return nanos;}static boolean take(){return permitted;}static boolean room(){return permitted;}}
class CampaignFortifications {static boolean tick(ServerLevel l,CampaignSavedData d,CampaignVillageData v){return false;}}
class CampaignProtection {static boolean locked(ServerLevel l,BlockPos p){return ((NativeVillageChecks.ProbeLevel)l).protectedCells.contains(p.asLong());}}
class CampaignTerrain {static boolean protectedArea(ServerLevel l,int x,int z){return false;}}
class CampaignRoadQuery {static final int ROAD=1;static boolean ready=true;static com.yourname.radaraddon.campaign.road.RoadGraph graph;
static boolean isPlanned(ServerLevel l,int x,int z){return false;}static boolean isRoad(ServerLevel l,int x,int z){return false;}static int builtClass(ServerLevel l,int x,int z){return 0;}
static boolean planningReady(ServerLevel l){return ready;}static com.yourname.radaraddon.campaign.road.RoadGraph graph(ServerLevel l,int zone){return graph;}
static RoadParamsFixture params(){return new RoadParamsFixture();}}
class RoadParamsFixture {int verge=1,cutWiden=1,batter=1,treeReach=1;}
class FixtureSettlements {boolean tick(ServerLevel l,CampaignSavedData d,CampaignVillageData data){throw new AssertionError("unexpected roadside work");}}
class CampaignRoadBuilder {final FixtureSettlements settlements=new FixtureSettlements();com.yourname.radaraddon.campaign.road.RoadLine line(com.yourname.radaraddon.campaign.road.RoadEdge e){throw new AssertionError("far work forced road line build");}com.yourname.radaraddon.campaign.road.RoadLine cachedLine(com.yourname.radaraddon.campaign.road.RoadEdge e){return null;}}
class CampaignRoads {static boolean undoing(int zone){return false;}static CampaignRoadBuilder builder(int zone){return new CampaignRoadBuilder();}}
'''
}
