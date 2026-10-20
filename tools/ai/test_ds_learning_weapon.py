"""Run the production AiNoseGun + learning gate against world/registry boundary stubs."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
JAVA = Path(r'C:\Program Files\BellSoft\LibericaJDK-17\bin')
STUBS = {
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);}
 public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);} public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}
 public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} public double lengthSqr(){return x*x+y*y+z*z;}
 public double length(){return Math.sqrt(lengthSqr());} public Vec3 normalize(){return scale(1/length());}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;} public double distanceTo(Vec3 v){return subtract(v).length();}}
''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys; public class AABB {
 public double getXsize(){return 8;} public double getYsize(){return 8;} public double getZsize(){return 8;}
 public AABB inflate(double d){return this;} public boolean contains(Vec3 v){return false;} }''',
'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources; public record ResourceLocation(String namespace,String path) {}''',
'net/minecraft/sounds/SoundEvent.java': '''package net.minecraft.sounds; public class SoundEvent {}''',
'net/minecraft/sounds/SoundSource.java': '''package net.minecraft.sounds; public enum SoundSource {BLOCKS}''',
'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt; public class CompoundTag { public void putLong(String s,long l){} }''',
'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity; import net.minecraft.nbt.CompoundTag;
public class Entity { private static final java.util.concurrent.atomic.AtomicLong SEQ=new java.util.concurrent.atomic.AtomicLong();
 private final java.util.UUID id=new java.util.UUID(1L, SEQ.incrementAndGet());
 public java.util.UUID getUUID(){return id;} public void setPos(double x,double y,double z){} public void setDeltaMovement(double x,double y,double z){}
 public CompoundTag getPersistentData(){return new CompoundTag();} }''',
'net/minecraft/world/entity/EntityType.java': '''package net.minecraft.world.entity; import net.minecraft.server.level.ServerLevel;
public class EntityType<T> { public Entity create(ServerLevel l){return new Entity();} }''',
'net/minecraft/world/entity/projectile/Projectile.java': '''package net.minecraft.world.entity.projectile; public class Projectile extends net.minecraft.world.entity.Entity {
 public void shoot(double x,double y,double z,float speed,float spread){} }''',
'rbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile.java': '''package rbasamoyai.createbigcannons.munitions.autocannon;
public class AbstractAutocannonProjectile extends net.minecraft.world.entity.projectile.Projectile {public void setLifetime(int n){} public void setTracer(boolean b){} }''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import net.minecraft.world.entity.Entity; import net.minecraft.sounds.*;
public class ServerLevel {public long tick; public boolean live=true; public int added,attempts,limit=999,sounds; public java.util.Random random=new java.util.Random(1);
 public long getGameTime(){return tick;} public boolean addFreshEntity(Entity e){attempts++; if(added>=limit)return false; added++;return true;}
 public void playSound(Object p,double x,double y,double z,SoundEvent e,SoundSource s,float a,float b){sounds++;} }''',
'net/minecraftforge/registries/TestRegistry.java': '''package net.minecraftforge.registries; import net.minecraft.resources.ResourceLocation;
public class TestRegistry<T> { public T value; public T getValue(ResourceLocation id){return value;} }''',
'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries; import net.minecraft.world.entity.*; import net.minecraft.sounds.*;
public class ForgeRegistries {public static final TestRegistry<EntityType<?>> ENTITY_TYPES=new TestRegistry<>(); public static final TestRegistry<SoundEvent> SOUND_EVENTS=new TestRegistry<>();
static {ENTITY_TYPES.value=new EntityType<>(); SOUND_EVENTS.value=new SoundEvent();} }''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.*; import net.minecraft.server.level.ServerLevel;
public class VS2ReflectionHelper {public static Vec3 own=Vec3.ZERO,nose=new Vec3(1,0,0);
public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;} public static Vec3 getRawPositionInWorld(Object s){return own;}
public static Vec3 getShipPos(Object s){return own;} public static Vec3 getShipNose(Object s){return nose;}
public static Vec3 getShipForward(Object s){return nose;} public static AABB getShipAABB(Object s){return null;} }''',
}
HARNESS = r'''
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.entity.EntityType;
public class WeaponHarness {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;}
 static int fire(AiNoseGun gun,DsLearnLease lease,ServerLevel level,long ship,Vec3 target,Vec3 velocity){
  return gun.fireLearned(lease,level,new Object(),ship,target,velocity,0.96);
 }
 public static void main(String[] args) {
  ServerLevel level=new ServerLevel(); DsLearnPilot.open(level);
  DsLearnLease lease=DsLearnPilot.attach(level,7,0);
  AiNoseGun gun=new AiNoseGun(); Vec3 near=new Vec3(100,0,0);
  level.limit=0;
  check(fire(gun,lease,level,7,near,Vec3.ZERO)==0 && level.attempts==2 && level.added==0,
    "world rejection returns zero actual spawned rounds");
  check(level.sounds==0,"rejected rounds do not play successful fire sound");
  int attempts=level.attempts;
  check(fire(gun,lease,level,7,near,Vec3.ZERO)<0 && level.attempts==attempts,"failed spawn does not retry same tick");
  level.tick=1;level.limit=1;
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)==1 && level.added==1,
    "partial entity admission counts exactly one round");
  level.tick=2;level.limit=999;
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)==2,"two admitted entities count two rounds");
  attempts=level.attempts;level.tick=3;
  check(fire(new AiNoseGun(),lease,level,7,new Vec3(350,0,0),Vec3.ZERO)<0 && level.attempts==attempts,
    "real 350m flight time is not disguised as one second");
  check(fire(new AiNoseGun(),lease,level,7,near,new Vec3(300,0,0))<0 && level.attempts==attempts,
    "moving target requiring long lead does not fire");
  check(fire(new AiNoseGun(),lease,level,7,null,Vec3.ZERO)<0,"lost target cannot fire");
  check(fire(new AiNoseGun(),lease,level,7,new Vec3(Double.NaN,0,0),Vec3.ZERO)<0,"invalid target cannot fire");
  check(fire(new AiNoseGun(),lease,level,7,near,null)<0,"unknown velocity cannot invent a legal lead");
  level.tick=4;
  VS2ReflectionHelper.nose=new Vec3(-1,0,0);
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)<0 && level.attempts==attempts,"actual unaligned nose is held");
  VS2ReflectionHelper.nose=new Vec3(1,0,0);
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)<0,"same-tick alignment change cannot replace decision");
  level.tick=5; ForgeRegistries.ENTITY_TYPES.value=null;
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)<0 && level.attempts==attempts,"missing weapon types are unavailable");
  ForgeRegistries.ENTITY_TYPES.value=new EntityType<>(); level.tick=6;
  check(fire(new AiNoseGun(),lease,level,8,near,Vec3.ZERO)<0,"lease cannot fire for another ship");
  ServerLevel other=new ServerLevel(); DsLearnPilot.open(other);
  check(fire(new AiNoseGun(),lease,other,7,near,Vec3.ZERO)<0,"lease cannot fire in another world");
  DsLearnPilot.retire(lease,6);
  check(fire(new AiNoseGun(),lease,level,7,near,Vec3.ZERO)<0,"real launcher rejects revoked lease");
  level.tick=7; DsLearnLease next=DsLearnPilot.attach(level,7,7);
  check(fire(new AiNoseGun(),next,level,7,near,Vec3.ZERO)==2,"replacement owner fires next tick");
  DsLearnPilot.close(level); level.tick=8;
  check(fire(new AiNoseGun(),next,level,7,near,Vec3.ZERO)<0,"world unload stops real launcher");
  DsLearnPilot.open(level);
  check(fire(new AiNoseGun(),next,level,7,near,Vec3.ZERO)<0,"reopening does not authorize stale launcher");
  check(AiNoseGun.firingAim(Vec3.ZERO,new Vec3(350,0,0),Vec3.ZERO).length()/AiNoseGun.MUZZLE_MPS>1,
    "firing solution preserves out-of-range flight time");
  DsLearnPilot.closeAll();
  System.out.println("PASS "+n+" production learning weapon");
 }
}
'''


def main():
    with tempfile.TemporaryDirectory(prefix='ds-weapon-') as directory:
        work = Path(directory)
        files = []
        for name, content in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding='utf-8')
            files.append(path)
        harness = work / 'WeaponHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        files.extend([harness, SRC / 'ai/AiNoseGun.java'])
        files.extend(sorted((SRC / 'deadlystrike/learn').glob('*.java')))
        subprocess.run([str(JAVA / 'javac.exe'), '-encoding', 'UTF-8', '-d', str(work), *map(str, files)], check=True)
        subprocess.run([str(JAVA / 'java.exe'), '-cp', str(work), 'WeaponHarness'], check=True)


if __name__ == '__main__':
    main()
