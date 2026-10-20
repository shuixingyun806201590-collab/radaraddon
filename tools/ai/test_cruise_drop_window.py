"""Execute production cruise trail and extracted BombDropSafe gates with Minecraft/flight I/O doubles.
--demo restores the old trail's 40-tick gates and requires the tick-16 assertion to fail.
"""
import argparse
import re
import subprocess
import tempfile
from pathlib import Path
from test_cruise_contact import STUBS as CONTACT, P
from test_munition_runtime import STUBS as RUNTIME
from test_weapon_destruction import tool

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"

def method(text, name):
    start = re.search(r"    (?:public )?static \w+ " + name + r"\(", text).start()
    brace = text.index("{", start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (text[end] == "{") - (text[end] == "}")
        end += 1
    return text[start:end]

def stubs():
    s = {k: v for k, v in CONTACT.items() if k.startswith("net/")}
    s.pop("net/minecraft/world/entity/projectile/AbstractArrow.java", None)
    s.update({k: v for k, v in RUNTIME.items() if k.startswith("net/minecraft/nbt/")})
    def add(path, body):
        pkg, name = path.rsplit("/", 1)
        s[path + ".java"] = "package " + pkg.replace("/", ".") + ";" + body
    add("net/minecraft/world/entity/Entity", """import net.minecraft.world.phys.*;import net.minecraft.nbt.*;
public class Entity {public int tickCount;public boolean fleet,gravity;public Vec3 p=Vec3.ZERO,v=new Vec3(1,0,0);
private CompoundTag tag=new CompoundTag();public CompoundTag getPersistentData(){return tag;}
public double getX(){return p.x;}public double getY(){return p.y;}public double getZ(){return p.z;}
public Vec3 getDeltaMovement(){return v;}public void setNoGravity(boolean b){gravity=b;}}""")
    s["net/minecraft/world/phys/Vec3.java"] = s["net/minecraft/world/phys/Vec3.java"].replace(
        "public final double x,y,z;", "public final double x,y,z;public double x(){return x;}public double y(){return y;}public double z(){return z;}")
    s["net/minecraft/core/BlockPos.java"] = s["net/minecraft/core/BlockPos.java"].replace(
        "public int getX()", "public static BlockPos containing(double x,double y,double z){return containing(new net.minecraft.world.phys.Vec3(x,y,z));}public int getX()")
    add("net/minecraft/world/level/LevelAccessor", """public interface LevelAccessor {
net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p);}""")
    add("net/minecraft/world/level/Level", """public class Level implements LevelAccessor {
public int sounds;public boolean isClientSide(){return false;}
public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();}
public void playSound(Object...args){sounds++;}public void playLocalSound(Object...args){sounds++;}}""")
    add("net/minecraft/server/level/ServerLevel", """public class ServerLevel extends net.minecraft.world.level.Level {
public net.minecraft.commands.Commands getServer(){return new net.minecraft.commands.Commands();}}""")
    add("net/minecraft/world/level/block/Blocks", """public class Blocks {public static final Blocks AIR=new Blocks();
private final net.minecraft.world.level.block.state.BlockState state=new net.minecraft.world.level.block.state.BlockState();
public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return state;}}""")
    add("net/minecraft/commands/Commands", "public class Commands {public Commands getCommands(){return this;}public void performPrefixedCommand(Object a,String b){}}")
    add("net/minecraft/commands/CommandSource", "public class CommandSource {public static final CommandSource NULL=new CommandSource();}")
    add("net/minecraft/commands/CommandSourceStack", "public class CommandSourceStack {public CommandSourceStack(Object...args){}public CommandSourceStack withSuppressedOutput(){return this;}}")
    add("net/minecraft/world/phys/Vec2", "public class Vec2 {public static final Vec2 ZERO=new Vec2();}")
    add("net/minecraft/network/chat/Component", "public class Component {public static Component literal(String t){return new Component();}}")
    add("net/minecraft/resources/ResourceLocation", "public class ResourceLocation {public ResourceLocation(String s){}}")
    add("net/minecraft/sounds/SoundSource", "public class SoundSource {public static final SoundSource NEUTRAL=new SoundSource();}")
    add("net/minecraft/util/RandomSource", "public class RandomSource {public static RandomSource create(){return new RandomSource();}}")
    add("net/minecraft/util/Mth", "public class Mth {public static double nextDouble(Object r,double a,double b){return a;}}")
    add("net/minecraftforge/registries/ForgeRegistries", "public class ForgeRegistries {public static final ForgeRegistries SOUND_EVENTS=new ForgeRegistries();public Object getValue(Object r){return null;}}")
    add(P+"combat/CombatRangeConfig", "public class CombatRangeConfig {public static final double CRUISE_MITL_TURN=6,CRUISE_TURN_FAR=6,CRUISE_TURN_NEAR=6;}")
    add(P+"combat/MunitionFlightBudget", "public class MunitionFlightBudget {public static void rememberLaunch(Object e){}}")
    add(P+"guidance/LaserSpotGuidance", "public class LaserSpotGuidance {public static int calls;public static boolean tryMitlGuide(Object w,Object e,double a,double b){calls++;return false;}}")
    add(P+"guidance/GuidanceAuthority", "public class GuidanceAuthority {public static boolean shouldSkipBreadHoming(Object e){return false;}}")
    add(P+"guidance/BreadPnSteer", "public class BreadPnSteer {public static int calls;public static void toward(Object e,Object a,boolean t,double c,boolean h){calls++;}}")
    add(P+"guidance/aam/CountermeasureCloud", "public class CountermeasureCloud {public static final int TYPE_BOTH=0;}")
    add(P+"guidance/aam/DecoyCloudIndex", "public class DecoyCloudIndex {public static net.minecraft.world.phys.Vec3 shootVel(Object l,net.minecraft.world.phys.Vec3 v,float a,float b){return v;}public static void spawn(Object...args){}}")
    add(P+"munition/MissileBurnout", "public class MissileBurnout {public static boolean wantsGravity(Object e){return false;}public static boolean shouldExpire(Object e,int n){return false;}public static int envelope(Object e){return 1000;}public static boolean showExhaust(Object e){return false;}}")
    add(P+"fleet/FleetRound", "public class FleetRound {public static FleetRound of(net.minecraft.world.entity.Entity e){return e.fleet?new FleetRound():null;}}")
    add(P+"bread/procedures/BombexplodeProcedure", "public class BombexplodeProcedure {public static void execute(Object...args){throw new AssertionError(\"unexpected explosion\");}}")
    add(P+"bread/entity/CruisemissiletansheEntity", "public class CruisemissiletansheEntity extends net.minecraft.world.entity.Entity{}")
    text = (SRC/"BombDropSafe.java").read_text(encoding="utf-8")
    constants = "\n".join(re.findall(r'    public static final (?:String|int) (?:NBT_DROP|RELEASE_TICKS|TIP_TICKS|CRUISE_MOTOR_TICKS|CRUISE_MOTOR_TICKS_LOCKED) = [^;]+;', text))
    functions = "\n".join(method(text, n) for n in ("isDropTagged", "inRelease", "beforeCruiseMotor", "cruiseMotorTicks", "hasAim", "suppressGuidance", "inTip"))
    add(P+"BombDropSafe", "import net.minecraft.world.entity.Entity;import net.minecraft.nbt.CompoundTag;public class BombDropSafe {\n"+constants+"\n"+functions+"\n}")
    return s

HARNESS = """package com.yourname.radaraddon;
import com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity;
import com.yourname.radaraddon.bread.procedures.CruisemissiletrailProcedure;
import com.yourname.radaraddon.guidance.*;import net.minecraft.world.phys.Vec3;
public class CruiseDropTest {
static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
static CruisemissiletansheEntity missile(int tick,boolean coordinate){
 var e=new CruisemissiletansheEntity();e.tickCount=tick;var n=e.getPersistentData();
 n.putBoolean(BombDropSafe.NBT_DROP,true);n.putBoolean("坐标模式",coordinate);n.putDouble("fadongji",tick-1);
 n.putDouble("target_x",100);n.putDouble("target_y",10);return e;
}
public static void main(String[] args){
 var level=new net.minecraft.server.level.ServerLevel();
 var e=missile(16,true);CruisemissiletrailProcedure.execute(level,0,0,0,e);
 check(BreadPnSteer.calls==1,"coordinate guidance must execute at tick 16");
 check(LaserSpotGuidance.calls==1&&level.sounds==1,"motor routing and sound share tick 16");
 check(!BombDropSafe.inTip(e),"powered cruise cannot regain vanilla gravity at tick END");
 e=missile(15,true);CruisemissiletrailProcedure.execute(level,0,0,0,e);
 check(BreadPnSteer.calls==1,"tick 15 is still safe release");
 check(BombDropSafe.inTip(e),"drop animator remains before ignition");
 e=missile(16,true);e.getPersistentData().putDouble("target_y",0);
 CruisemissiletrailProcedure.execute(level,0,0,0,e);
 check(BreadPnSteer.calls==2,"perfect alignment still publishes powered flight");
 for(String key:new String[]{"target_ship","ai_target_ship","radaraddon_gps_only"}){
  e=missile(15,false);if(key.endsWith("ship"))e.getPersistentData().putLong(key,7);else e.getPersistentData().putBoolean(key,true);
  check(BombDropSafe.suppressGuidance(e),"locked pre-16 "+key);e.tickCount=16;
  check(!BombDropSafe.suppressGuidance(e),"locked post-16 "+key);
 }
 e=missile(39,false);check(BombDropSafe.suppressGuidance(e),"unlocked keeps 40");
 e.tickCount=40;check(!BombDropSafe.suppressGuidance(e),"unlocked releases at 40");
 check(!BombDropSafe.inTip(e),"unlocked motor also ends drop animator");
 var bomb=new net.minecraft.world.entity.Entity();bomb.tickCount=40;bomb.getPersistentData().putBoolean(BombDropSafe.NBT_DROP,true);
 check(BombDropSafe.inTip(bomb),"ordinary bomb still tips at tick 40");
 bomb.tickCount=45;check(!BombDropSafe.inTip(bomb),"ordinary bomb tip ends at tick 45");
 e=missile(12,true);e.fleet=true;check(BombDropSafe.suppressGuidance(e),"release safety survives fleet exemption");
 e.tickCount=13;check(!BombDropSafe.suppressGuidance(e),"fleet retains independent ignition");
 System.out.println("PASS cruise drop entry "+checks);
}}
"""

def run(mutant=False):
    with tempfile.TemporaryDirectory(prefix="cruise-drop-") as tmp:
        dest = Path(tmp)
        files = []
        entries = stubs()
        path = "bread/procedures/CruisemissiletrailProcedure.java"
        trail = (SRC/path).read_text(encoding="utf-8")
        if mutant:
            trail = trail.replace("int motorTicks = BombDropSafe.cruiseMotorTicks(immediatesourceentity);",
                                  "int motorTicks = BombDropSafe.CRUISE_MOTOR_TICKS;")
        entries[P+path] = trail
        entries[P+"CruiseDropTest.java"] = HARNESS
        for name, text in entries.items():
            f = dest/name
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
            files.append(f)
        subprocess.run([tool("javac"), "-encoding", "UTF-8", "-d", tmp, *map(str, files)], check=True)
        result = subprocess.run([tool("java"), "-cp", tmp, "com.yourname.radaraddon.CruiseDropTest"], text=True, capture_output=True)
        if mutant:
            assert result.returncode and "coordinate guidance must execute at tick 16" in result.stderr, result.stderr
            print("PASS old 40-tick trail mutant rejected at the real coordinate entry")
        else:
            print(result.stdout, end="")
            if result.returncode:
                raise AssertionError(result.stderr)

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--demo", action="store_true")
    args = parser.parse_args()
    run()
    if args.demo:
        run(True)
