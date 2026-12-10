"""Compile boundaries for the unchanged campaign services around the actual CampaignCityBuild entry."""
P = "com/yourname/radaraddon/"


def expand(fixtures):
    boundary = fixtures[P + "campaign/BoundaryFixtures.java"]
    begin = boundary.index("class CampaignCityData {")
    end = boundary.index("class CampaignSavedData", begin)
    boundary = boundary[:begin] + """class CampaignCityData {
 static final int SLOTS=24,NONE=0,SITED=1,BUILDING=2,BUILT=3,UNDONE=4,GUNS_PLANNED=1;
 static final String[] STATES={"none","sited","building","built","undone"};
 int[] state=new int[24],x=new int[24],z=new int[24],radius=new int[24],planner=new int[24],ex=new int[24],ez=new int[24],ey=new int[24];
 long[] seed=new long[24]; boolean[] own=new boolean[24];
 com.yourname.radaraddon.campaign.city.CityHeights[] heights=new com.yourname.radaraddon.campaign.city.CityHeights[24];
 java.util.Set<Long>[] fixtures=new java.util.Set[24], doneChunks=new java.util.Set[24];
 CampaignCityData(){for(int i=0;i<24;i++){fixtures[i]=new java.util.HashSet<>();doneChunks[i]=new java.util.HashSet<>();}}
 static CampaignCityData get(ServerLevel level){throw new UnsupportedOperationException("no saved data test");}
 static int zoneOf(int slot){return slot/3;} boolean sited(int slot){return state[slot]>=SITED;} boolean replanAllowed(int slot){return true;}
 void reject(int slot){state[slot]=NONE;} void setDirty(){} void clearGuns(int slot){}
 void fixtures(int slot,long[] positions){fixtures[slot].clear();for(long p:positions)fixtures[slot].add(p);}
 void guns(int slot,int state,Object planned,Object live){}
}
""" + boundary[end:]
    begin = boundary.index("class CampaignCityBuild {")
    end = boundary.index("class CampaignRoadJournal", begin)
    boundary = boundary[:begin] + boundary[end:]
    boundary = boundary.replace("int zone=100;", "int zone=100; boolean loaded; CampaignRoadJournal(){} CampaignRoadJournal(int zone){this.zone=zone;} void load(ServerLevel l){loaded=true;} int size(){return placed.size();} int undo(ServerLevel l,int budget){return 0;}")
    boundary += """
class CampaignRoadData {static final int ZONES=8; com.yourname.radaraddon.campaign.road.RoadGraph[] graphs=new com.yourname.radaraddon.campaign.road.RoadGraph[8];static CampaignRoadData get(ServerLevel l){return new CampaignRoadData();}}
class CampaignCityLock {static int writing=-1;static final boolean[] UNDO=new boolean[24];}
class CampaignCities {
 static final int CAPITAL_WAY_IN=32,CAPITAL_MIN_HOUSES=1,CITY_ID=100;
 static final com.yourname.radaraddon.campaign.city.CityParams PARAMS=new com.yourname.radaraddon.campaign.city.CityParams();
 static com.yourname.radaraddon.campaign.city.CityTerrain genTerrain(ServerLevel l){return new com.yourname.radaraddon.campaign.city.CityHeights(0,0,1,63);}
 static void tell(ServerLevel l,int slot,String message){} static boolean capitalTriesLeft(){return false;}
 static void capitalFailed(ServerLevel l,int slot,int x,int z,String message){} static boolean capitalHeld(){return false;} static String searching(){return null;}
}
class CampaignRoadVerify {static boolean allowed(int area,com.yourname.radaraddon.campaign.road.RoadEdge edge){return true;}}
class CampaignIntel {static net.minecraft.world.phys.Vec3 playerPos(net.minecraft.server.level.ServerPlayer p){return p.position();}}
class CampaignCityAnnounce {static void clear(){}}
class CampaignCityRoofFix {static void clear(){}}
class CampaignCityWireFix {static void clear(){}}
class CampaignCityRepair {static void clear(){} static String status(int slot){return "";}}
class CampaignCityClimate {static void clear(){} static Object at(ServerLevel l,int x,int z,int radius,com.yourname.radaraddon.campaign.city.CityHeights heights){return null;}}
class CampaignCityGuns {static void dropped(int slot){} static String words(CampaignCityData data,int slot){return "";}}
"""
    fixtures[P + "campaign/BoundaryFixtures.java"] = boundary
    plan = fixtures[P + "campaign/city/CityPlan.java"]
    plan = plan.replace("public int cx,cz,radius;", "public int cx,cz,radius; public String name=\"Fixture town\",kind=\"town\",province=\"plain\"; public CityAirport airport; public java.util.List<Object> houses=new java.util.ArrayList<>(),guns=new java.util.ArrayList<>(); public java.util.List<String> log=new java.util.ArrayList<>(); public java.util.Map<Long,int[]> airportBanks=new java.util.HashMap<>(); public String styleWords(){return \"\";} public String squareWords(){return \"\";} public String portWords(){return \"\";}")
    plan = plan.replace("public void forEach(Each each){} public int size(){return 0;}", "public void forEach(Each each){each.accept(cx,64,cz,\"minecraft:stone\");} public int size(){return 1;}")
    fixtures[P + "campaign/city/CityPlan.java"] = plan
    fixtures[P + "campaign/city/CityPlanner.java"] = """package com.yourname.radaraddon.campaign.city;
public final class CityPlanner {
public static final int ENTRY_SLACK=0,VERSION=43;
public static boolean compatible(int version){return true;} public static void forVersion(CityParams p,int version){}
public static CityPlan plan(CityHeights h,CityParams p,int x,int z,int ex,int ez,int ey,long seed){CityPlan plan=new CityPlan();plan.cx=x;plan.cz=z;plan.radius=p.radius;plan.palette.add("minecraft:stone");return plan;}
public static String[] who(CityHeights h,CityParams p,int x,int z,long seed){return new String[]{"Fixture town","town","plain"};}}
"""
    additions = {
        "campaign/city/CityParams.java": "public final class CityParams {public static final int CAPITAL_SAVED=300;public int radius,province,version;public boolean capital;public Object climate;public CityParams copy(){return new CityParams();}}",
        "campaign/city/CityIdentity.java": "public final class CityIdentity {public static String zh(String kind,String province,boolean capital){return kind;}}",
        "campaign/city/CityAirport.java": "public final class CityAirport {public static final double AC=60;public int x(int a,int b){return a;}public int z(int a,int b){return b;}}",
        "campaign/city/CityEarthworks.java": "public final class CityEarthworks {public static final int CUT=0;}",
        "campaign/city/CityBlocks.java": "public final class CityBlocks {public static String alternative(String id){return null;}public static String fallback(String id){return \"minecraft:stone\";}}",
        "campaign/city/CitySiting.java": "public final class CitySiting {public static int[] townEntry(CityTerrain t,int x,int z,int r,double a){return new int[]{x,z};}public static int[] townWayIn(int[] p,int r){return p;}}",
        "campaign/road/RoadGraph.java": "public final class RoadGraph {public java.util.List<RoadEdge> edges=new java.util.ArrayList<>();}",
        "campaign/road/RoadEdge.java": "public final class RoadEdge {public int a,b,id;public int[] px=new int[0],py=new int[0],pz=new int[0],kind=new int[0];public boolean usable(){return true;}}",
        "campaign/road/RoadKind.java": "public final class RoadKind {public static final int APRON=1;public static boolean built(int kind){return true;}}",
        "munition/terrain/LeasePurpose.java": "public enum LeasePurpose {PREPARATION}",
        "munition/terrain/AmmoChunkLeases.java": "public final class AmmoChunkLeases {public static int requested;public static void release(net.minecraft.server.level.ServerLevel l,java.util.UUID owner){}public static void request(net.minecraft.server.level.ServerLevel l,java.util.UUID owner,net.minecraft.world.level.ChunkPos p,LeasePurpose purpose,int priority){requested++;}}",
    }
    for path, code in additions.items(): fixtures[P + path] = "package com.yourname.radaraddon." + path.rsplit("/", 1)[0].replace("/", ".") + ";\n" + code
    fixtures["net/minecraftforge/server/ServerLifecycleHooks.java"] = "package net.minecraftforge.server; public final class ServerLifecycleHooks {public static net.minecraft.server.MinecraftServer getCurrentServer(){return null;}}"
    return fixtures
