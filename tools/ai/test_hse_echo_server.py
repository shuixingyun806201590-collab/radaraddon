"""Run the production Forge handlers with narrow world/transport doubles, including allocation counts."""
from pathlib import Path
from tempfile import TemporaryDirectory
import argparse
import os
import subprocess

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
PKG = "com.yourname.radaraddon"
ECHO = PKG + ".weaponecho"
stubs = {}


def stub(cls, body):
    package, name = cls.rsplit(".", 1)
    stubs[cls.replace(".", "/") + ".java"] = "package " + package + ";\n" + body.replace("$", name)


stub("net.minecraft.world.phys.Vec3", """public class $ {
 public final double x,y,z; public $(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double distanceToSqr($ p){double dx=x-p.x,dy=y-p.y,dz=z-p.z;return dx*dx+dy*dy+dz*dz;} }""")
stub("net.minecraft.world.entity.Entity", """import net.minecraft.world.phys.Vec3;
 import net.minecraft.server.level.ServerLevel; public class $ {
 public final java.util.UUID uuid=java.util.UUID.randomUUID(); public ServerLevel world;
 public Vec3 p=new Vec3(0,0,0); public java.util.UUID getUUID(){return uuid;} public int getId(){return uuid.hashCode();}
 public Vec3 getDeltaMovement(){com.yourname.radaraddon.flight.MunitionKinematics.samples++;return p;} public Vec3 position(){return p;} public int getBlockX(){return (int)p.x;} public int getBlockZ(){return (int)p.z;}
 public boolean isAlive(){return true;} public boolean isAddedToWorld(){return true;}
 public Object level(){return world;} public $ getType(){return this;} public String toShortString(){return "test";}
 public float getYRot(){return 0;} public float getXRot(){return 0;} }""")
entity = "net.minecraft.world.entity.Entity"
level = "net.minecraft.server.level.ServerLevel"
player = "net.minecraft.server.level.ServerPlayer"
stub("net.minecraft.world.entity.projectile.Projectile",f"public class $ extends {entity} {{public {entity} getOwner(){{return null;}}}}")
stub(level, """public class $ {public long now;
 public final java.util.ArrayList<ServerPlayer> players=new java.util.ArrayList<>();
 public long getGameTime(){return now;} public java.util.List<ServerPlayer> players(){return players;}
 public $ dimension(){return this;} public Object location(){return this;} }""")
stub(player, f"""public class $ extends {entity} {{public final $ server=this;
 public ServerLevel getLevel(Object dim){{return world;}} public double distanceToSqr(double x,double y,double z){{
 double dx=p.x-x,dy=p.y-y,dz=p.z-z;return dx*dx+dy*dy+dz*dz;}} }}""")
stub("net.minecraft.core.registries.BuiltInRegistries","public class $ {public static final $ ENTITY_TYPE=new $();public int getId(Object e){return 1;}}")
stub(PKG+".RadarAddonMod", "public class $ {public static final $ LOGGER=new $();public void warn(String s,Object a){}}")
stub(PKG+".flight.MunitionKinematics", f"""import net.minecraft.world.phys.Vec3; public class $ {{
 public static int samples;public static Vec3 worldPos({entity} e){{return e.position();}}
 public static Vec3 worldDelta({entity} e){{samples++;return e.position();}}
 public static Vec3 toWorldDir({entity} e,Vec3 v){{return v;}} }}""")
stub(PKG+".vs2.VsPhysics",f"public class $ {{public static boolean isLiveLevel(Object level){{return true;}} public static net.minecraft.world.phys.Vec3 viewerPosition({player} p){{return p.position();}}}}")
stub(PKG+".BreadMissileVsSafety","public class $ {public static long launchShipId(Object entity){return 0;}}")
stub(PKG+".bread.BombFallAudio","public class $ {public static byte whistleCode(Object entity){return 0;}}")
stub(PKG+".vs2.VS2ReflectionHelper","public class $ {public static boolean isOfficialShipyardChunk(Object level,int x,int z){return false;}}")
stub(PKG+".munition.MissileBurnout", "public class $ {"+ "".join("public static boolean "+m+"(Object e){return false;}" for m in ("applies","waterApplies","exhaustVisible"))+"}")
stub(PKG+".munition.runtime.MunitionRuntime","public class $ {public static boolean managed(Object e){return false;}}")
stub(ECHO+".WeaponEchoTags","public class $ {"+ "".join("public static boolean "+m+"(Object e){return true;}" for m in ("visible","firstParty","covered"))+"}")
stub(ECHO+".WeaponEchoPacket", """public record $(Object dim,long tick,java.util.List<? extends WeaponEchoPose> rows,
 java.util.List<java.util.UUID> removed){public $ {rows=rows.stream().map(WeaponEchoPose::snapshot).toList();removed=java.util.List.copyOf(removed);}}""")
stub(ECHO+".NativeFlightPacket", """public record $(Object dim,long tick,java.util.List<NativeFlightSample> rows) {
 public $ {rows=java.util.List.copyOf(rows);} }""")
stub(PKG+".munition.runtime.net.MunitionNetwork", f"""import {ECHO}.WeaponEchoPacket;import {ECHO}.NativeFlightPacket;
 public class $ {{public static WeaponEchoPacket last;public static int packets;
 public static long mountedShip(Object player){{return 0;}}
 public static NativeFlightPacket nativeBatch;public static int nativePackets;
 public static void sendNativeFlight(Object player,NativeFlightPacket p){{nativeBatch=p;nativePackets++;}}
 public static void sendEcho(Object player,WeaponEchoPacket p){{last=p;packets++;}} }}""")
stub("net.minecraftforge.eventbus.api.EventPriority","public enum $ {LOWEST,NORMAL}")
stub("net.minecraftforge.eventbus.api.SubscribeEvent","public @interface $ {EventPriority priority() default EventPriority.NORMAL;}")
stub("net.minecraftforge.fml.common.Mod",'public class $ {public @interface EventBusSubscriber {String modid();}}')
stub("net.minecraftforge.event.TickEvent", """public class $ {public enum Phase{END}
 public static class LevelTickEvent{public Object level; public Phase phase=Phase.END;}}""")
for kind in ("Join","Leave"):
    stub("net.minecraftforge.event.entity.Entity"+kind+"LevelEvent", f"""public class $ {{
     public {entity} e; public Object getLevel(){{return e.level();}} public {entity} getEntity(){{return e;}} }}""")
stub("net.minecraftforge.event.entity.player.PlayerEvent", f"""public class $ {{
 public {entity} player,target;public {entity} getEntity(){{return player;}}public {entity} getTarget(){{return target;}}
 public Object getFrom(){{return null;}}public static class StartTracking extends PlayerEvent{{}} public static class StopTracking extends PlayerEvent{{}} 
 public static class PlayerLoggedOutEvent extends PlayerEvent{{}} public static class PlayerChangedDimensionEvent extends PlayerEvent{{}}  }}""")
stub("net.minecraftforge.event.level.LevelEvent","public class $ {public static class Unload {public Object getLevel(){return null;}}}")
stub("net.minecraftforge.event.server.ServerStoppedEvent","public class $ {}")

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--fastutil", type=Path)
args = parser.parse_args()
if args.fastutil is None:
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    jars = sorted((cache / "caches/modules-2/files-2.1/it.unimi.dsi/fastutil").glob("*/*/fastutil-*.jar"))
    args.fastutil = next((p for p in reversed(jars) if p.stem[-1].isdigit()), None)
if not args.fastutil: parser.error("provide --fastutil with the Minecraft fastutil jar")
with TemporaryDirectory() as folder:
    tmp = Path(folder)
    for name, body in stubs.items():
        target = tmp/name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(body, encoding="utf-8")
    src = SRC / ECHO.replace(".", "/")
    files = [src / ("WeaponEcho"+k+".java") for k in ("Server","Policy","Candidate","World","Audience","Row","Pose")]
    files.append(src / "NativeFlightSample.java")
    files += [SRC / PKG.replace(".", "/") / "munition/runtime/net/MunitionSyncPolicy.java",
              ROOT / "tools/ai/hse/EchoServerChecks.java"]
    subprocess.run(["javac","-encoding","UTF-8","--release","17","-cp",str(args.fastutil),
                    "-d",folder,*map(str,files),*map(str,tmp.rglob("*.java"))],check=True)
    subprocess.run(["java","-Xbatch","-cp",os.pathsep.join([folder,str(args.fastutil)]),"EchoServerChecks"], check=True)

