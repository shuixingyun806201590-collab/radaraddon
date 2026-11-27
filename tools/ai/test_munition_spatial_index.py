"""Check the actual ActiveMissileIndex against brute-force queries using minimal Minecraft boundary stubs.

Run: python tools/ai/test_munition_spatial_index.py [--jdk <JDK directory>]
Temporary-only Java compilation; verifies indexing/identity behavior, not real VS/world integration.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


STUBS = {
    "com/yourname/radaraddon/campaign/CampaignCombat.java": """package com.yourname.radaraddon.campaign;
        public class CampaignCombat {public static net.minecraft.world.entity.Entity resolve(
            net.minecraft.server.level.ServerLevel level, java.util.UUID id){return null;}}""",
    "net/minecraft/resources/ResourceLocation.java": r'''package net.minecraft.resources;
public final class ResourceLocation {private final String v;public ResourceLocation(String v){this.v=v;}public String toString(){return v;} }''',
    "net/minecraft/resources/ResourceKey.java": r'''package net.minecraft.resources;
public final class ResourceKey<T> {private final String id;public ResourceKey(String id){this.id=id;}public ResourceLocation location(){return new ResourceLocation(id);}public boolean equals(Object o){return o instanceof ResourceKey<?> k&&id.equals(k.id);}public int hashCode(){return id.hashCode();} }''',
    "com/yourname/radaraddon/guidance/aam/AamSalvoCoordinator.java": r'''package com.yourname.radaraddon.guidance.aam;
public final class AamSalvoCoordinator {public static void onMissileDone(java.util.UUID id){}public static void clearDimension(String prefix){}}''',
    "net/minecraft/world/level/Level.java": r'''package net.minecraft.world.level;public class Level {}''',
    "net/minecraft/world/phys/Vec3.java": r'''package net.minecraft.world.phys;
public final class Vec3 {
 public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;}public double distanceToSqr(Vec3 v){double a=x-v.x,b=y-v.y,c=z-v.z;return a*a+b*b+c*c;}
 public boolean equals(Object o){return o instanceof Vec3 v&&Double.compare(x,v.x)==0&&Double.compare(y,v.y)==0&&Double.compare(z,v.z)==0;}
 public int hashCode(){return java.util.Objects.hash(x,y,z);}
}''',
    "net/minecraft/world/entity/Entity.java": r'''package net.minecraft.world.entity;
import net.minecraft.world.phys.Vec3;
public class Entity {public Vec3 pos;public boolean alive=true,removed;public Entity(Vec3 p){pos=p;}public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}public Vec3 position(){return pos;} }''',
    "net/minecraft/server/level/ServerLevel.java": r'''package net.minecraft.server.level;
import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.Level;import net.minecraft.resources.ResourceKey;
public class ServerLevel extends Level {
 private final ResourceKey<Level> dimension;public long gameTime;public final Map<UUID,Entity> entities=new HashMap<>();
 public ServerLevel(String key){dimension=new ResourceKey<>(key);}public ResourceKey<Level> dimension(){return dimension;}
 public long getGameTime(){return gameTime;}public Entity getEntity(UUID id){return entities.get(id);}
}''',
    "com/yourname/radaraddon/flight/MunitionKinematics.java": r'''package com.yourname.radaraddon.flight;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class MunitionKinematics {public static Vec3 worldPos(Entity e){return e.position();} }''',
    "com/yourname/radaraddon/munition/runtime/MunitionRuntime.java": r'''package com.yourname.radaraddon.munition.runtime;
import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;
public class MunitionRuntime {
 public static final Map<ServerLevel,MunitionRuntime> WORLDS=new IdentityHashMap<>();public final Map<UUID,Entity> logical=new HashMap<>();
 public static MunitionRuntime find(ServerLevel level){return WORLDS.get(level);}public Entity resolve(UUID id){return logical.get(id);}
}''',
}


SOURCE = r'''package com.yourname.radaraddon;
import java.util.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
public final class SpatialIndexChecks {
 static int checks;
 static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
 static UUID id(int i){return new UUID(93271,i);}
 static Set<UUID> ids(List<ActiveMissileSnap> values){Set<UUID> result=new HashSet<>();for(var s:values)require(result.add(s.id()),"no duplicate UUID in query");return result;}
 static void query(ServerLevel level,Map<UUID,Vec3> truth,Vec3 center,double radius,String label){
  Set<UUID> expected=new HashSet<>();if(radius>=0&&Double.isFinite(radius)&&Double.isFinite(center.lengthSqr()))
   truth.forEach((id,p)->{if(p.distanceToSqr(center)<=radius*radius)expected.add(id);});
  require(ids(ActiveMissileIndex.query(level,center,radius)).equals(expected),"brute-force query "+label);
  require(ActiveMissileIndex.anyWithin(level,center,radius)==!expected.isEmpty(),"anyWithin "+label);
 }
 static void randomizedQueries(){
  ServerLevel level=new ServerLevel("test:random");Map<UUID,Vec3> truth=new LinkedHashMap<>();Random rng=new Random(71394);
  for(int i=0;i<1000;i++){
   Vec3 p=i<500?new Vec3(rng.nextDouble()*20000-10000,rng.nextDouble()*1500-500,rng.nextDouble()*20000-10000)
                    :new Vec3(-128+rng.nextGaussian()*25,128+rng.nextGaussian()*12,256+rng.nextGaussian()*25);
   truth.put(id(i),p);ActiveMissileIndex.put(level,id(i),p);
  }
  double[] radii={0,.01,30,127.999,128,300,1000,100000,Double.MAX_VALUE};
  List<Vec3> points=new ArrayList<>(truth.values());
  for(int q=0;q<500;q++){
   Vec3 center=q%3==0?points.get(rng.nextInt(points.size())):
      q%3==1?new Vec3(-128+rng.nextGaussian()*35,128,256+rng.nextGaussian()*35):new Vec3(rng.nextDouble()*20000-10000,0,rng.nextDouble()*20000-10000);
   query(level,truth,center,radii[q%radii.length],"random/cluster "+q);
  }
  // Moving the same identity across grid boundaries must remove its former cell membership.
  level.gameTime=10;
  for(int i=0;i<500;i++){
   Vec3 old=truth.get(id(i));Vec3 moved=new Vec3(old.x+4096,old.y-256,old.z-8192);
   ActiveMissileIndex.put(level,id(i),moved);truth.put(id(i),moved);
   query(level,truth,old,0,"old cell "+i);query(level,truth,moved,0,"new cell "+i);
  }
  for(int i=0;i<200;i++){ActiveMissileIndex.remove(level,id(i));truth.remove(id(i));}
  query(level,truth,new Vec3(0,0,0),100000,"after removals");
  level.gameTime=15;ActiveMissileIndex.cleanup(level,5);truth.keySet().removeIf(k->k.getLeastSignificantBits()>=500);
  query(level,truth,new Vec3(0,0,0),100000,"age equal retained/older removed");
  require(ActiveMissileIndex.all(level).size()==300,"cleanup population");
  level.gameTime=16;ActiveMissileIndex.cleanup(level,5);require(ActiveMissileIndex.all(level).isEmpty(),"strict older cleanup");
  ActiveMissileIndex.clearDimension(level.dimension());
 }
 static void boundariesAndDimensions(){
  ServerLevel a=new ServerLevel("test:boundary-a"),b=new ServerLevel("test:boundary-b");
  Map<UUID,Vec3> truth=new LinkedHashMap<>();
  double[] values={-256,-128.0000001,-128,-127.9999999,-.0000001,0,127.9999999,128,128.0000001,30000000};
  for(int i=0;i<values.length;i++){Vec3 p=new Vec3(values[i],values[values.length-i-1],values[i]);truth.put(id(i),p);ActiveMissileIndex.put(a,id(i),p);}
  for(Vec3 p:truth.values()){query(a,truth,p,0,"exact grid position");query(a,truth,p,128,"cross grid boundary");}
  query(a,truth,new Vec3(-128,0,128),-1,"negative radius");query(a,truth,new Vec3(0,0,0),Double.NaN,"NaN radius");
  query(a,truth,new Vec3(Double.NaN,0,0),1,"NaN center");
  ActiveMissileIndex.put(a,id(99),new Vec3(Double.POSITIVE_INFINITY,0,0));require(ActiveMissileIndex.all(a).size()==values.length,"nonfinite insert ignored");
  Vec3 other=new Vec3(999,999,999);ActiveMissileIndex.put(b,id(0),other);
  require(ids(ActiveMissileIndex.query(b,other,0)).equals(Set.of(id(0))),"same UUID in distinct dimension");
  require(ActiveMissileIndex.query(a,other,0).isEmpty(),"query never crosses dimension");
  ActiveMissileIndex.clearDimension(a.dimension());require(ActiveMissileIndex.all(a).isEmpty()&&ActiveMissileIndex.all(b).size()==1,"dimension clear isolated");
  ActiveMissileIndex.clearDimension(b.dimension());
 }
 static void virtualRefresh(){
  ServerLevel level=new ServerLevel("test:refresh");MunitionRuntime runtime=new MunitionRuntime();MunitionRuntime.WORLDS.put(level,runtime);
  Entity proxy=new Entity(new Vec3(-257,64,512)),physical=new Entity(new Vec3(1000,20,1000));
  runtime.logical.put(id(1),proxy);level.entities.put(id(1),physical);
  ActiveMissileIndex.put(level,id(1),new Vec3(1,1,1));ActiveMissileIndex.put(level,id(2),new Vec3(2,2,2));
  level.entities.put(id(3),new Entity(new Vec3(3,3,3)));ActiveMissileIndex.put(level,id(3),new Vec3(0,0,0));
  level.gameTime=8;ActiveMissileIndex.refresh(level);
  require(ActiveMissileIndex.resolve(level,id(1))==proxy,"virtual logical identity takes precedence over world entity");
  require(ActiveMissileIndex.query(level,proxy.pos,0).size()==1,"virtual proxy refreshed into its spatial cell");
  require(ActiveMissileIndex.query(level,new Vec3(1,1,1),0).isEmpty(),"refresh unindexes old cell");
  require(ActiveMissileIndex.all(level).size()==2,"missing identities removed; real entity fallback retained");
  require(ActiveMissileIndex.resolve(level,id(3))==level.entities.get(id(3)),"physical fallback resolve");
  require(ActiveMissileIndex.query(level,proxy.pos,0).get(0).tick()==8,"refresh timestamp");
  proxy.removed=true;level.entities.get(id(3)).alive=false;ActiveMissileIndex.refresh(level);
  require(ActiveMissileIndex.all(level).isEmpty(),"removed proxy and dead entity removed");
  ActiveMissileIndex.clearDimension(level.dimension());MunitionRuntime.WORLDS.clear();
 }
 public static void main(String[] args){randomizedQueries();boundariesAndDimensions();virtualRefresh();System.out.println("PASS: "+checks+" spatial-index checks; 1000 positions / 500 random queries plus lifecycle/boundary cases.");}
}'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", help="JDK 17+ directory")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    source = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    files = [source / (n + ".java") for n in
             ("ActiveMissileIndex", "ActiveMissileCell", "ActiveMissileDimension", "ActiveMissileSnap")]
    with tempfile.TemporaryDirectory(prefix="radar-munition-spatial-") as folder:
        generated = []
        for name, body in STUBS.items():
            path = Path(folder) / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
            generated.append(path)
        harness = Path(folder) / "SpatialIndexChecks.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder,
                        *map(str, files), *map(str, generated), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.SpatialIndexChecks"], check=True)


if __name__ == "__main__":
    main()
