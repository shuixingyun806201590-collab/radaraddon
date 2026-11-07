"""Exercise the production airframe graph + the server's feed sampler with loaded-VS boundary doubles."""
from pathlib import Path
import subprocess
import tempfile

from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
STUBS = {
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level;public class Level{}",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources;public class ResourceKey<T>{}",
    "net/minecraft/core/BlockPos.java": "package net.minecraft.core;public record BlockPos(long owner){}",
    "net/minecraft/util/Mth.java": "package net.minecraft.util;public class Mth{public static int floor(double n){return (int)Math.floor(n);}}",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;public class Vec3{
     public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
     public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}public Vec3 subtract(Vec3 o){return add(-o.x,-o.y,-o.z);} }""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys;public class AABB{
     public double minX,minY,minZ,maxX=16,maxY=3,maxZ=16;public Vec3 getCenter(){return new Vec3(8,1.5,8);} }""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": """package net.minecraft.world.level.block.entity;
     import net.minecraft.core.BlockPos;public record BlockEntity(BlockPos getBlockPos,long child){}""",
    "net/minecraft/world/level/chunk/LevelChunk.java": """package net.minecraft.world.level.chunk;
     public class LevelChunk {public final java.util.Map<Integer,net.minecraft.world.level.block.entity.BlockEntity> blocks=new java.util.HashMap<>();
     public java.util.Map<Integer,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return blocks;} }""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;import net.minecraft.world.level.Level;
     import net.minecraft.resources.ResourceKey;import net.minecraft.world.level.chunk.LevelChunk;public class ServerLevel extends Level {
      public boolean live=true;public final ResourceKey<Level> dim=new ResourceKey<>();public ResourceKey<Level> dimension(){return dim;}
      public long getGameTime(){return 1;}public final Source chunks=new Source();public Source getChunkSource(){return chunks;}
      public static class Source{public final LevelChunk chunk=new LevelChunk();public LevelChunk getChunkNow(int x,int z){return x==0&&z==0?chunk:null;}} }""",
    "com/yourname/radaraddon/blueprint/BlueprintControlCraft.java": """package com.yourname.radaraddon.blueprint;
     import net.minecraft.world.level.block.entity.BlockEntity;public class BlueprintControlCraft{public static boolean looksLikeShipConnector(BlockEntity b){return true;}
      public static long readCompanionShipId(BlockEntity b){return b.child();}public static boolean looksLikeShiptraptionController(BlockEntity b){return false;}
      public static long readConnectedShipId(BlockEntity b){return -1;} }""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.AABB;
     public class VS2ReflectionHelper{public static boolean isVS2Present(){return true;}
     public static java.util.List<Long> getAllShips(ServerLevel l){return java.util.List.of(3L,7L,11L,29L);}
     public static long getShipId(Object s){return (long)s;}public static AABB getShipyardAABB(Object s){return new AABB();}
     public static ServerLevel resolveShipyardLevel(Object s,ServerLevel l){return l;} }""",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.*;
     public class VsPhysics{public static boolean isLiveLevel(ServerLevel s){return s!=null&&s.live;}
     public static long shipId(Object s){return s==null?0:(long)s;}public static Object shipAt(ServerLevel s,BlockPos p){return p.owner();}
     public static AABB localBounds(Object s){return new AABB();}public static Vec3 pointToWorld(Object s,Vec3 v,boolean r){return v;} }""",
}


def main():
    javac, java = java_tools()
    text = (ROOT / "observer/ObserverFeedServer.java").read_text(encoding="utf8")
    start = text.index("    public static ObserverFeedShip ship(")
    end = text.index("    static List<ObserverFeedShot>", start)
    prefix = """package com.yourname.radaraddon.observer;import net.minecraft.server.level.ServerLevel;
     import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
     import com.yourname.radaraddon.vs2.VsPhysics;public class AirframeProbe {
      static void check(boolean x,String message){if(!x)throw new AssertionError(message);}"""
    harness = """
    public static void main(String[] args){
     var level=new ServerLevel();
     // All ships share the chunk in the fixture, including a genuinely separate opponent.
     level.chunks.chunk.blocks.put(0,new BlockEntity(new BlockPos(11),3));
     level.chunks.chunk.blocks.put(1,new BlockEntity(new BlockPos(3),7));
     for(long id:new long[]{3,7,11})check(ship(level,id).airframeId()==11,"trusted parent remains representative despite older attachments "+id);
     check(ship(level,29L).airframeId()==29,"nearby separate opponent must stay independent");
     level.live=false;check(ship(level,3L)==null,"fake worlds cannot sample");
     System.out.println("PASS 5 actual server airframe/feed grouping checks; Minecraft/VS boundary doubles");
    }}"""
    with tempfile.TemporaryDirectory(prefix="replay-airframe-") as tmp:
        work=Path(tmp)
        sources=[]
        for name,source in STUBS.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding="utf8");sources.append(p)
        probe=work/"AirframeProbe.java";probe.write_text(prefix+text[start:end]+harness,encoding="utf8")
        classes=work/"classes";classes.mkdir()
        sources += [probe,ROOT/"radar/OwnAirframe.java",ROOT/"sensor/AirframeGraph.java",
                    ROOT/"observer/ObserverFeedShip.java",ROOT/"observer/ObserverTarget.java"]
        subprocess.run([javac,"-encoding","UTF-8","-d",classes,*sources],check=True)
        subprocess.run([java,"-cp",classes,"com.yourname.radaraddon.observer.AirframeProbe"],check=True)


if __name__ == "__main__":
    main()
