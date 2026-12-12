"""Explicit project-boundary signatures for focused API compilation.

These are NOT Minecraft/Forge/VS/TAOV implementations. Minecraft and Forge come
from real jars. Do not put this generated directory on a production classpath.
Every facade is listed and hashed in the compiler evidence.
"""
from pathlib import Path

PREFIX = "com/yourname/radaraddon/"
SOURCES = {
    "RadarAddonMod": 'public final class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("IFV8-check"); }',
    "IffRegistry": 'public final class IffRegistry { public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;} }',
    "ai/ship/core/ShipCores": 'public final class ShipCores { public static java.util.UUID ownerOf(net.minecraft.world.level.Level l,long id){return null;} }',
    "campaign/CampaignIntel": 'public final class CampaignIntel { public static net.minecraft.world.phys.Vec3 playerPos(net.minecraft.server.level.ServerPlayer p){return null;} public static long playerShip(net.minecraft.server.level.ServerPlayer p){return 0;} }',
    "compat/taov/TaovAllyIff": 'public final class TaovAllyIff { public static boolean isFriendlyPlayer(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.server.level.ServerPlayer p){return false;} public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return false;} }',
    "arena/TaovAiBridge": 'public final class TaovAiBridge { public static boolean pooled(long id){return false;} }',
    "vs2/VsPhysics": '''public final class VsPhysics {
        public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l!=null;}
        public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;}
        public static long shipId(Object s){return 0;}
        public static Object shipById(net.minecraft.world.level.Level l,long id){return null;}
        public static Object loadedShipById(net.minecraft.world.level.Level l,long id){return null;}
        public static net.minecraft.world.phys.Vec3 worldPos(Object s){return null;}
        public static net.minecraft.world.phys.AABB worldBounds(Object s){return null;}
        public static net.minecraft.world.phys.Vec3 pointVelocity(Object s,net.minecraft.world.phys.Vec3 p){return null;}
        public static Object seatedShip(net.minecraft.world.entity.Entity e){return null;}
        public static Object entityShip(net.minecraft.world.entity.Entity e){return null;}
    }''',
    "vs2/VS2ReflectionHelper": '''public final class VS2ReflectionHelper {
        public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.world.level.Level l){return null;}
        public static net.minecraft.world.phys.AABB getShipyardAABB(Object s){return null;}
    }''',
    "vs2/WorldShipRayHit": 'public record WorldShipRayHit(long shipId) {}',
    "vs2/WorldShipRayClip": 'public final class WorldShipRayClip { public static WorldShipRayHit clip(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long skip){return null;} public static WorldShipRayHit clipShips(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long skip){return null;} }',
    "ai/ground/GroundPilot": 'public final class GroundPilot { public GroundState lastState(){return null;} }',
    "ai/ground/GroundState": 'public record GroundState(double yaw) {}',
    "ai/ground/GroundPilots": '''public final class GroundPilots {
        public static GroundPilot pilot(long id){return null;}
        public static void forget(long id){}
        public static void coreTick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d,String model){}
        public static void coreBroken(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d){}
        public static void coreUnloaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}
    }''',
    "ai/ground/GroundTacSight": '''public final class GroundTacSight {
        public static GroundTacSight of(net.minecraft.server.level.ServerLevel l){return null;}
        public void own(long id,net.minecraft.world.phys.AABB box){}
    }''',
    "ai/ground/GroundOpticalSight": '''public final class GroundOpticalSight {
        public GroundOpticalSight(net.minecraft.server.level.ServerLevel l,GroundTacSight s){}
        public boolean rayClear(double ax,double ay,double az,double bx,double by,double bz){return false;}
    }''',
    "ai/ground/body/GroundBlueprint": '''public final class GroundBlueprint {
        public String name;
        public java.util.List<net.minecraft.core.BlockPos> positions=new java.util.ArrayList<>();
        public static GroundBlueprint load(net.minecraft.server.level.ServerLevel l,String n){return null;}
    }''',
    "ai/ground/body/GroundTankBuild": '''public final class GroundTankBuild {
        public net.minecraft.server.level.ServerLevel level;
        public GroundBlueprint bp;
        public boolean done,ok,turretFailed,taov;
        public String result,turretWhy,taovKey;
        public long shipId;
        public net.minecraft.core.BlockPos telYard;
        public GroundTankBuild(net.minecraft.server.level.ServerLevel l,GroundBlueprint b,net.minecraft.world.phys.Vec3 p,double yaw){level=l;bp=b;}
        public void tick(){}
        public static net.minecraft.core.BlockPos origin(GroundBlueprint b,net.minecraft.world.phys.Vec3 p){return null;}
    }''',
    "ai/ground/body/GroundTaovSpawn": 'public final class GroundTaovSpawn { public static String keyFor(String b){return null;} public static boolean available(String k){return false;} }',
    "ai/ground/GroundTacTest": 'public final class GroundTacTest { public static boolean forget(long id){return false;} }',
    "ai/ground/GroundCrewHits": 'public final class GroundCrewHits { public static void forget(long id){} }',
    "ai/ground/GroundNavGoto": 'public final class GroundNavGoto { public static void stop(long id){} }',
    "ai/ground/gun/GroundGunRegistry": 'public final class GroundGunRegistry { public static void forget(long id){} }',
    "ai/ground/gun/GroundTurretArmor": 'public final class GroundTurretArmor { public static void forget(long id){} }',
    "vehicle/wheel/TrackRowWatch": 'public final class TrackRowWatch { public static void forget(long id){} }',
    "vehicle/wheel/TrackCrushQueue": 'public final class TrackCrushQueue { public static void forget(long id){} }',
    "ai/ground/core/GroundCoreRegistry": 'public final class GroundCoreRegistry { public static java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<?>> CORE_BE=()->null; }',
    "ai/ground/core/GroundCoreBlockEntity": 'public class GroundCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity { public GroundCoreBlockEntity(){super(null,null,null);} public void setIfvCombatBlocked(boolean blocked){} }',
    "ai/ground/core/GroundCores": 'public final class GroundCores { public static void loaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){} public static void removed(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){} }',
    "ai/ground/tac/GroundRcwsAim": '''public final class GroundRcwsAim {
        public static final int IDLE=0,AIMING=1,GUIDING=2;
        public int state; public long jobTarget; public double cmdYaw,cmdPitch,lockTol;
        public static double yawDeg(double x,double y,double z){return 0;}
        public static double pitchDeg(double x,double y,double z){return 0;}
        public static double angleDeg(double ax,double ay,double az,double bx,double by,double bz){return 0;}
        public static double tolerance(double range,double radius){return 0;}
        public void seed(double yaw,double pitch){} public double slew(double yaw,double pitch){return 0;}
        public boolean busy(){return false;} public boolean ready(long tick,int missiles){return false;}
        public void start(long tick,long target){} public void lockFailed(long tick){} public void end(long tick){}
        public boolean aimTimedOut(long tick){return false;} public boolean guideDone(long tick){return false;}
        public void launched(long tick,double range){}
    }''',
    "rcws/GunPodCbc": 'public final class GunPodCbc { public static net.minecraft.world.phys.Vec3 shipVelPerTick(Object s,net.minecraft.world.phys.Vec3 p){return null;} }',
    "rcws/RcwsStationMenu": 'public final class RcwsStationMenu {}',
    "rcws/RcwsCrewControl": 'public final class RcwsCrewControl { public static boolean manual(RcwsStationBlockEntity st){return false;} }',
    "crew/CrewGun": 'public final class CrewGun { public static boolean crewOwnsMount(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;} }',
    "rcws/RcwsStationBlockEntity": '''public final class RcwsStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
        public static final int CANNON_BOX=100;
        public RcwsStationBlockEntity(){super(null,null,null);}
        public boolean heavy(){return true;} public boolean pod(){return false;}
        public net.minecraft.world.phys.Vec3 worldMuzzle(){return null;}
        public net.minecraft.world.phys.Vec3 worldLook(){return null;}
        public long lockShip(){return 0;} public void clearLock(){} public boolean lasing(){return false;}
        public void toggleLaser(net.minecraft.server.level.ServerLevel l){}
        public int gunAmmo(){return 0;} public int gunLeft(){return 0;} public boolean loadGun(int amount){return false;}
        public void aimWorld(net.minecraft.server.level.ServerLevel l,float yaw,float pitch,boolean laser){}
        public void fireGun(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer p){}
        public int heatAmmo(){return 0;} public void lockAlongSight(net.minecraft.server.level.ServerLevel l){}
        public void fireHeat(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer p){}
    }''',
}


def write(root: Path):
    files=[]
    for name, body in SOURCES.items():
        package="com.yourname.radaraddon"+("."+name.rsplit("/",1)[0].replace("/",".") if "/" in name else "")
        path=root/(PREFIX+name+".java")
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text("package "+package+";\n"+body+"\n")
        files.append(path)
    # CLASS-retained metadata only, never a Minecraft/Forge API replacement.
    annotation=root/"org/jetbrains/annotations/Nullable.java"
    annotation.parent.mkdir(parents=True,exist_ok=True)
    annotation.write_text("package org.jetbrains.annotations; @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS) @java.lang.annotation.Target({java.lang.annotation.ElementType.METHOD,java.lang.annotation.ElementType.PARAMETER,java.lang.annotation.ElementType.FIELD,java.lang.annotation.ElementType.TYPE_USE}) public @interface Nullable {}\n")
    files.append(annotation)
    return files
