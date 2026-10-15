"""Run production EO value types, smoke integration and terrain palette decoding with MC boundary doubles."""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
PKG = ROOT / 'src/main/java/com/yourname/radaraddon/eo'


def jdk_tools():
    javac = os.environ.get('RADAR_JAVAC') or shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java = str(Path(javac).with_name('java.exe' if str(javac).lower().endswith('.exe') else 'java'))
    return javac, java

def environment_stubs():
    return {
        'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public record Vec3(double x0,double y0,double z0) {
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public double x(){return x0;} public double y(){return y0;} public double z(){return z0;}
 public Vec3 add(Vec3 b){return new Vec3(x0+b.x0,y0+b.y0,z0+b.z0);}
 public Vec3 subtract(Vec3 b){return new Vec3(x0-b.x0,y0-b.y0,z0-b.z0);}
 public Vec3 scale(double k){return new Vec3(x0*k,y0*k,z0*k);}
 public double dot(Vec3 b){return x0*b.x0+y0*b.y0+z0*b.z0;}
 public double lengthSqr(){return dot(this);} public double length(){return Math.sqrt(lengthSqr());}
 public double distanceTo(Vec3 b){return subtract(b).length();}
 public Vec3 lerp(Vec3 b,double t){return add(b.subtract(this).scale(t));}
}'''.replace('public record Vec3(double x0,double y0,double z0) {',
'''public final class Vec3 {
 public final double x,y,z; private final double x0,y0,z0;
 public Vec3(double x,double y,double z){this.x=this.x0=x;this.y=this.y0=y;this.z=this.z0=z;}
 @Override public boolean equals(Object o){return o instanceof Vec3 p&&x==p.x&&y==p.y&&z==p.z;}
'''),
        'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public record ResourceLocation(String value){public ResourceLocation{if(value==null||!value.contains(":"))throw new IllegalArgumentException();}
 public String toString(){return value;}public static ResourceLocation tryParse(String s){try{return new ResourceLocation(s);}catch(IllegalArgumentException e){return null;}}}''',
        'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.*; public class CompoundTag {
 private final Map<String,Object> map=new HashMap<>();
 public void putInt(String k,int v){map.put(k,v);}public int getInt(String k){return ((Number)map.getOrDefault(k,0)).intValue();}
 public void putLong(String k,long v){map.put(k,v);}public long getLong(String k){return ((Number)map.getOrDefault(k,0)).longValue();}
 public void putDouble(String k,double v){map.put(k,v);}public double getDouble(String k){return ((Number)map.getOrDefault(k,0)).doubleValue();}
 public void putString(String k,String v){map.put(k,v);}public String getString(String k){return (String)map.getOrDefault(k,"");}
 public void putUUID(String k,UUID v){map.put(k,v);}public UUID getUUID(String k){return (UUID)map.get(k);}
 public boolean hasUUID(String k){return map.get(k) instanceof UUID;}public boolean contains(String k){return map.containsKey(k);}
 public boolean contains(String k,int type){return map.containsKey(k);}public void put(String k,Object v){map.put(k,v);}
 public ListTag getList(String k,int type){return (ListTag)map.getOrDefault(k,new ListTag());}
 public CompoundTag getCompound(String k){return (CompoundTag)map.getOrDefault(k,new CompoundTag());}
 public long[] getLongArray(String k){return (long[])map.getOrDefault(k,new long[0]);}
}''',
        'net/minecraft/nbt/ListTag.java': '''package net.minecraft.nbt; public class ListTag extends java.util.ArrayList<CompoundTag>{public CompoundTag getCompound(int i){return get(i);}}''',
        'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;public class NbtUtils{public static net.minecraft.world.level.block.state.BlockState readBlockState(Object lookup,CompoundTag tag){return new net.minecraft.world.level.block.state.BlockState(tag.getString("Name").equals("test:one")?1:0);}}''',
        'net/minecraft/core/registries/BuiltInRegistries.java': '''package net.minecraft.core.registries;public class BuiltInRegistries{public static final BuiltInRegistries BLOCK=new BuiltInRegistries(); public Object asLookup(){return this;}public boolean containsKey(net.minecraft.resources.ResourceLocation r){return r.toString().equals("test:one")||r.toString().equals("minecraft:air");}}''',
        'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;public class Blocks{public static final Blocks AIR=new Blocks();public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(0);}}''',
        'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public record BlockPos(int x,int y,int z){public int getX(){return x;} public int getY(){return y;}public int getZ(){return z;}}''',
        'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state; public record BlockState(int id){}''',
        'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public record AABB(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
 public AABB inflate(double n){return new AABB(minX-n,minY-n,minZ-n,maxX+n,maxY+n,maxZ+n);}}''',
        'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity; import java.util.UUID;
public class Entity {private final UUID id=UUID.randomUUID();public UUID getUUID(){return id;}public boolean isAlive(){return true;}public boolean isPickable(){return true;}}''',
        'com/yourname/radaraddon/entity/PeriscopeCameraEntity.java': '''package com.yourname.radaraddon.entity; public class PeriscopeCameraEntity extends net.minecraft.world.entity.Entity {}''',
        'com/yourname/radaraddon/BreadMissileVsSafety.java': '''package com.yourname.radaraddon;public final class BreadMissileVsSafety{public static boolean isVsCollider(net.minecraft.world.entity.Entity e){return false;}}''',
        'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import java.util.*;import java.util.function.Predicate;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.AABB;
public class ServerLevel {public long tick;public int calls;public double maxExtent;public Entity entity=new Entity();
 public long getGameTime(){return tick;}public List<Entity> getEntities(Entity source,AABB box,Predicate<Entity> filter){
 calls++;maxExtent=Math.max(maxExtent,Math.max(box.maxX()-box.minX(),Math.max(box.maxY()-box.minY(),box.maxZ()-box.minZ())));return List.of(entity);}}''',
        'com/yourname/radaraddon/eo/EnvironmentProbe.java': '''package com.yourname.radaraddon.eo;
import java.util.*; import net.minecraft.world.phys.Vec3; import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.state.BlockState;
public final class EnvironmentProbe {
 static int tests; static void ok(boolean value,String label){tests++;if(!value)throw new AssertionError(label);}
 static void near(double a,double b,String label){ok(Math.abs(a-b)<1e-9,label);}
 public static void main(String[]args){
  Vec3 a=new Vec3(-20,0,0),b=new Vec3(20,0,0);UUID id=new UUID(1,2);
  OpticalSmokeVolume v=new OpticalSmokeVolume(id,Vec3.ZERO,8,0,320,false);
  ok(!v.active(-1),"not born");ok(v.active(0),"birth");ok(v.active(319),"last tick");ok(!v.active(320),"expires exactly");
  near(v.opticalDepth(a,b,OpticalChannel.TV,100),16*.45,"path integral");
  near(v.opticalDepth(b,a,OpticalChannel.TV,100),16*.45,"reverse path");
  near(v.opticalDepth(new Vec3(-20,9,0),new Vec3(20,9,0),OpticalChannel.TV,100),0,"outside sphere");
  near(v.opticalDepth(Vec3.ZERO,b,OpticalChannel.TV,100),8*.45,"start inside");
  near(v.opticalDepth(a,b,OpticalChannel.TV,320),0,"expired no blocking");
  ok(v.opticalDepth(a,b,OpticalChannel.TV,10)<v.opticalDepth(a,b,OpticalChannel.TV,100),"grows");
  ok(v.opticalDepth(a,b,OpticalChannel.TV,300)<v.opticalDepth(a,b,OpticalChannel.TV,100),"fades");
  ok(v.opticalDepth(a,b,OpticalChannel.THERMAL,100)<v.opticalDepth(a,b,OpticalChannel.TV,100),"thermal smoke advantage");
  ok(v.opticalDepth(a,b,OpticalChannel.LASER,100)>v.opticalDepth(a,b,OpticalChannel.TV,100),"laser smoke loss");
  OpticalSmokeField field=new OpticalSmokeField(); field.put(v);
  near(field.transmission(a,b,OpticalChannel.TV,100),Math.exp(-7.2),"spatial query integral");
  field.put(v);ok(field.size()==1,"refresh no duplicates");
  field.put(new OpticalSmokeVolume(id,new Vec3(300,0,0),8,0,320,false));
  near(field.transmission(a,b,OpticalChannel.TV,100),1,"moving cloud removes old cells");
  field.put(new OpticalSmokeVolume(new UUID(3,4),new Vec3(64,0,64),8,0,320,false));
  ok(field.transmission(new Vec3(40,0,64),new Vec3(90,0,64),OpticalChannel.TV,100)<.01,"cell boundary ray");
  field.expire(320);ok(field.size()==0,"lifecycle cleanup");
  near(field.transmission(a,b,OpticalChannel.TV,320),1,"expired cells clear");
  OpticalSmokeField other=new OpticalSmokeField();field.put(v);ok(other.size()==0,"dimension isolation");
  double day=OpticalEnvironment.quality(OpticalChannel.TV,1000,1,0,0,0,1);
  double night=OpticalEnvironment.quality(OpticalChannel.TV,1000,.1,0,0,0,1);
  ok(day>night,"night degrades visible");
  near(OpticalEnvironment.quality(OpticalChannel.THERMAL,1000,1,0,0,0,1),OpticalEnvironment.quality(OpticalChannel.THERMAL,1000,.1,0,0,0,1),"thermal night invariance");
  ok(day>OpticalEnvironment.quality(OpticalChannel.TV,1000,1,1,1,0,1),"rain degrades range");
  ok(day>OpticalEnvironment.quality(OpticalChannel.TV,5000,1,0,0,0,1),"distance attenuation");
  near(OpticalEnvironment.quality(OpticalChannel.TV,1000,1,0,0,0,0),0,"opaque smoke");
  near(OpticalEnvironment.quality(OpticalChannel.TV,Double.NaN,1,0,0,0,1),0,"invalid distance");
  near(OpticalEnvironment.daylight(13000),OpticalEnvironment.daylight(37000),"day wrap");
  OpticalSensorSpec wide=new OpticalSensorSpec(60,720,2), narrow=new OpticalSensorSpec(5,720,2);
  ok(wide.targetQuality(.2,5000)<wide.targetQuality(2,5000),"small target resolution");
  ok(wide.targetQuality(.2,5000)<narrow.targetQuality(.2,5000),"optical zoom resolution");
  ok(new OpticalSensorSpec(60,1080,2).targetQuality(.2,5000)>wide.targetQuality(.2,5000),"hardware resolution");
  near(wide.targetQuality(Double.NaN,10),0,"nonfinite target size");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.SHIP,OpticalVisibility.UNKNOWN,true,true,0)==OpticalVisibility.UNKNOWN,"missing terrain never clear");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.ENTITY,OpticalVisibility.BLOCKED,false,true,0)==OpticalVisibility.BLOCKED,"blocked ray stays blocked");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.SHIP,OpticalVisibility.CLEAR,true,true,20)==OpticalVisibility.BLOCKED,"own ship hidden face blocked");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.ENTITY,OpticalVisibility.CLEAR,true,false,20)==OpticalVisibility.BLOCKED,"entity behind foreground blocked");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.ENTITY,OpticalVisibility.CLEAR,true,true,20)==OpticalVisibility.CLEAR,"same entity measured surface");
  ok(OpticalVisibilityRules.observed(OpticalTargetKind.WORLD_POINT,OpticalVisibility.CLEAR,true,true,.000004)==OpticalVisibility.CLEAR,"surface anchor epsilon");
  ok(OpticalVisibilityRules.surface(12,12,true,OpticalVisibility.CLEAR)==OpticalVisibility.BLOCKED,"own hull masks optics");
  ok(OpticalVisibilityRules.surface(13,12,true,OpticalVisibility.CLEAR)==OpticalVisibility.CLEAR,"other ship is measurable");
  ok(OpticalVisibilityRules.surface(0,0,true,OpticalVisibility.CLEAR)==OpticalVisibility.CLEAR,"world surface not own hull");
  ok(OpticalVisibilityRules.surface(12,12,false,OpticalVisibility.CLEAR)==OpticalVisibility.CLEAR,"empty own AABB is not geometry");
  ok(OpticalVisibilityRules.surface(12,12,true,OpticalVisibility.UNKNOWN)==OpticalVisibility.UNKNOWN,"missing own geometry never air");
  var level=new net.minecraft.server.level.ServerLevel();
  Vec3 corridor=new Vec3(4999,300,400);
  var candidates=OpticalEntityCandidates.along(level,Vec3.ZERO,corridor);int initial=level.calls;
  ok(candidates.size()==1,"candidate UUID dedup across cells");ok(initial<100,"5km bounded cell traversal");
  ok(level.maxExtent<65,"no 5km entity query box");
  for(int i=0;i<200;i++)OpticalEntityCandidates.along(level,Vec3.ZERO,corridor);
  ok(level.calls==initial,"200 shared corridor queries reused");
  ok(OpticalEntityCandidates.queries(level)==initial,"diagnostic counts world queries");
  level.tick++;OpticalEntityCandidates.along(level,Vec3.ZERO,corridor);ok(level.calls==initial*2,"next tick refresh");
  var otherLevel=new net.minecraft.server.level.ServerLevel();OpticalEntityCandidates.along(otherLevel,Vec3.ZERO,corridor);
  ok(otherLevel.calls==initial,"candidate dimension isolation");
  OpticalEntityCandidates.clear(level);OpticalEntityCandidates.along(level,Vec3.ZERO,corridor);ok(level.calls==initial*3,"unload candidate cache invalidation");
  ResourceLocation dim=new ResourceLocation("minecraft:overworld");
  for(OpticalTargetRef ref:List.of(OpticalTargetRef.world(dim,b),OpticalTargetRef.ship(dim,5,b),OpticalTargetRef.entity(dim,id,b),OpticalTargetRef.munition(dim,id,b))){
    ok(ref.equals(OpticalTargetRef.load(ref.save())),"identity roundtrip "+ref.kind());
  }
  var tag=OpticalTargetRef.world(dim,b).save();tag.putInt("version",99);ok(OpticalTargetRef.load(tag)==null,"future version denied");
  tag=OpticalTargetRef.world(dim,b).save();tag.putDouble("x",Double.NaN);ok(OpticalTargetRef.load(tag)==null,"nonfinite state denied");
  var ref=OpticalTargetRef.world(dim,b);
  for(OpticalVisibility status:List.of(OpticalVisibility.BLOCKED,OpticalVisibility.UNKNOWN)){
    var observation=new OpticalObservation(ref,b,b,5,OpticalChannel.TV,1,new OpticalVisibilityResult(status,a,0,"blocked"));
    ok(observation.position()==null,"hidden position removed");ok(observation.velocity().equals(Vec3.ZERO),"hidden velocity removed");near(observation.quality(),0,"hidden quality removed");
  }
  var measured=new OpticalObservation(ref,b,a,10,OpticalChannel.TV,.8,new OpticalVisibilityResult(OpticalVisibility.CLEAR,b,1,"clear"));
  ok(measured.position().equals(b),"measurement retained");near(measured.quality(),.8,"measured quality retained");
  BlockState[] palette={new BlockState(0),new BlockState(1)};long[] packed=new long[256];
  for(int i=0;i<4096;i++) packed[i/16]|=((long)(i%2))<<((i%16)*4);
  OpticalSectionData section=new OpticalSectionData(palette,packed);
  for(int y=-16;y<16;y++)for(int x=-16;x<16;x++)for(int z=-16;z<16;z++)
   ok(section.get(new BlockPos(x,y,z)).id()==(x&1),"saved palette coordinates");
  boolean bad=false;try{new OpticalSectionData(palette,new long[1]);}catch(IllegalArgumentException e){bad=true;}ok(bad,"truncated disk data unknown");
  BlockState[] widePalette=new BlockState[17];for(int i=0;i<17;i++)widePalette[i]=new BlockState(i);
  long[] fiveBit=new long[(4096+11)/12];for(int i=0;i<4096;i++)fiveBit[i/12]|=((long)(i%17))<<((i%12)*5);
  OpticalSectionData wideSection=new OpticalSectionData(widePalette,fiveBit);
  for(int i=0;i<4096;i++)ok(wideSection.get(new BlockPos(i&15,(i>>8)&15,(i>>4)&15)).id()==i%17,"non-straddling 5-bit palette");
  var chunkTag=new net.minecraft.nbt.CompoundTag();chunkTag.putString("Status","minecraft:full");
  bad=false;try{new OpticalChunkData(chunkTag,0);}catch(IllegalArgumentException e){bad=true;}ok(bad,"missing sections not air");
  var sections=new net.minecraft.nbt.ListTag();chunkTag.put("sections",sections);
  ok(new OpticalChunkData(chunkTag,0).get(new BlockPos(0,0,0)).id()==0,"explicit empty saved chunk");
  chunkTag.putString("Status","minecraft:noise");bad=false;try{new OpticalChunkData(chunkTag,0);}catch(IllegalArgumentException e){bad=true;}ok(bad,"unfinished terrain unknown");
  chunkTag.putString("Status","minecraft:full");var sectionTag=new net.minecraft.nbt.CompoundTag();sectionTag.putInt("Y",-1);
  var states=new net.minecraft.nbt.CompoundTag();sectionTag.put("block_states",states);sections.add(sectionTag);
  bad=false;try{new OpticalChunkData(chunkTag,0);}catch(IllegalArgumentException e){bad=true;}ok(bad,"missing block palette unknown");
  var entries=new net.minecraft.nbt.ListTag();var entry=new net.minecraft.nbt.CompoundTag();entry.putString("Name","test:one");entries.add(entry);states.put("palette",entries);
  ok(new OpticalChunkData(chunkTag,0).get(new BlockPos(-1,-1,-1)).id()==1,"saved negative Y section");
  entry.putString("Name","missing:block");bad=false;try{new OpticalChunkData(chunkTag,0);}catch(IllegalArgumentException e){bad=true;}ok(bad,"unknown mod block not air");
  System.out.println("EO environment assertions: "+tests+" passed");
 }
}'''
    }
def main():
    javac, runner = jdk_tools()
    stubs = environment_stubs()
    names = ['OpticalChannel','OpticalVisibility','OpticalTargetKind','OpticalTargetRef','OpticalVisibilityResult',
             'OpticalObservation','OpticalEnvironment','OpticalSmokeVolume','OpticalSmokeField','OpticalSectionData','OpticalSensorSpec','OpticalVisibilityRules',
             'OpticalEntityCell','OpticalEntityCandidates','OpticalChunkData']
    with tempfile.TemporaryDirectory(prefix='radar-eo-env-') as temp:
        work = Path(temp)
        for name, source in stubs.items():
            path = work / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(source, encoding='utf-8')
        files = [str(PKG / (n+'.java')) for n in names] + [str(p) for p in work.rglob('*.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([runner,'-cp',str(work/'out'),'com.yourname.radaraddon.eo.EnvironmentProbe'],check=True)

if __name__ == '__main__': main()
