"""Compile both unmodified sampler classes (except for the baseline class name)
against the same deterministic Minecraft API fixtures and exercise their normal entry points."""
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent
TEST = ROOT / "fixture"
PACKAGE = "com.yourname.radaraddon.client.worldmap"
CANDIDATE = ROOT / "candidate/src/main/java" / PACKAGE.replace(".", "/") / "WorldMapSampler.java"
BASE = ROOT / "base" / "WorldMapSampler.java"

def source(package, name, body):
    target = TEST.joinpath(*package.split("."), name + ".java")
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("package " + package + ";\n" + body.strip() + "\n")

def stub(namespace, name, body):
    source("net.minecraft." + namespace, name, body)

stub("core", "BlockPos", """
public class BlockPos {
    public int x,y,z;
    public static class MutableBlockPos extends BlockPos {
        public MutableBlockPos set(int x,int y,int z){this.x=x;this.y=y;this.z=z;return this;}
        public MutableBlockPos setY(int y){this.y=y;return this;}
    }
}""")
stub("core", "Holder", "public record Holder<T>(T value) {}")
stub("tags", "FluidTags", "public class FluidTags { public static final int WATER=1; }")
stub("util", "Mth", """public class Mth {
    public static float clamp(float n,float a,float b){return Math.max(a,Math.min(n,b));}
    public static int clamp(int n,int a,int b){return Math.max(a,Math.min(n,b));}
}""")
stub("world.level.biome", "Biome", "public record Biome(int getWaterColor) {}")
stub("world.level.levelgen", "Heightmap", "public class Heightmap {public enum Types {MOTION_BLOCKING, WORLD_SURFACE}}")
stub("world.level.material", "FluidState", """public record FluidState(int type){
    public static boolean tagEmptyAsWater;
    public boolean isEmpty(){return type==0;}
    public boolean is(int tag){return type==tag || (tagEmptyAsWater && type==0 && tag==1);}
}""")
stub("world.level.block.state", "BlockState", """
import net.minecraft.world.level.material.FluidState;
public record BlockState(int kind,int color) {
    private static final FluidState WATER=new FluidState(1),EMPTY=new FluidState(0),LAVA=new FluidState(2);
    public FluidState getFluidState(){return kind==1?WATER:kind==4?LAVA:EMPTY;}
    public boolean isAir(){return kind==0;}
}""")
stub("world.level", "Level", """
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
public class Level {
    public int min,seed,colorCalls; public long colorTrace;
    public int getMinBuildHeight(){return min;}
    public Holder<Biome> getBiome(BlockPos pos){return new Holder<>(new Biome((pos.x*173+pos.z*2671+seed*1039)&0xffffff));}
}""")
stub("world.level.chunk","LevelChunkSection","""
import java.util.function.Predicate;
import net.minecraft.world.level.block.state.BlockState;
public record LevelChunkSection(LevelChunk chunk, int baseY) {
    public boolean maybeHas(Predicate<BlockState> test){
        chunk.paletteChecks++;
        if(chunk.alwaysMaybe)return true;
        // Conservative palette includes every state in the section and may contain stale floor entries.
        if(chunk.extraSolid && test.test(new BlockState(2,0)))return true;
        for(int y=baseY;y<baseY+16;y++)
            if(test.test(chunk.stateAt(0,y,0))||test.test(chunk.stateAt(1,y,0)))return true;
        return false;
    }
}""")
stub("world.level.chunk", "LevelChunk", """
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
public class LevelChunk {
    public static class Pos {public int x=-15,z=17; public int getMinBlockX(){return x*16;} public int getMinBlockZ(){return z*16;}}
    private static final BlockState AIR=new BlockState(0,0),WATER=new BlockState(1,0);
    private static final BlockState SKIP=new BlockState(3,0),LAVA=new BlockState(4,0xb51e02);
    public boolean extraSolid,alwaysMaybe;
    public int paletteChecks;
    public int reads,surface=63,floor=12,cap,state,mixAir,clampHeight,floorColor;
    private final Pos pos=new Pos();
    public Pos getPos(){return pos;}
    public int getHeight(Heightmap.Types type,int x,int z){
        return type==Heightmap.Types.MOTION_BLOCKING && clampHeight!=0?-1000:surface+cap;
    }
    public int getSectionsCount(){return 48;}
    public int getSectionIndex(int y){return Math.floorDiv(y,16)+16;}
    public LevelChunkSection getSection(int index){return new LevelChunkSection(this,(index-16)*16);}
    public BlockState getBlockState(BlockPos p){reads++;return stateAt(p.x,p.y,p.z);}
    public BlockState stateAt(int x,int y,int z){
        int dy=surface-y;
        if(dy<0)return SKIP;
        if(dy==0&&state==1)return new BlockState(2,floorColor);
        if(dy==0&&state==2)return LAVA;
        if(dy>=floor)return new BlockState(2,floorColor);
        return dy>0&&mixAir!=0&&Math.floorMod(x+z+dy,mixAir)==0?AIR:WATER;
    }
}""")
source(PACKAGE,"WorldMapAppearance","""
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
final class WorldMapAppearance {
    static boolean skippable(BlockState b){return b.isAir()||b.kind()==3;}
    static int color(Level l,BlockPos p,BlockState b,boolean biome){
        l.colorCalls++;
        l.colorTrace=31*l.colorTrace+java.util.Objects.hash(p.x,p.y,p.z,b.kind(),b.color());return b.color();
    }
}""")
source(PACKAGE,"WorldMapTile","""class WorldMapTile {
    final int[] argb=new int[65536],height=new int[65536];
    int rx,rz,lastIndex,count,filled=-1;
    void setPixel(int x,int z,int color,int y){lastIndex=z*256+x;argb[lastIndex]=color;height[lastIndex]=y;count++;}
    void setArgb(int i,int color){argb[i]=color;}
    void markChunkFilled(int x,int z){filled=z*16+x;}
}""")
source(PACKAGE,"WorldMapEngine","""class WorldMapEngine {
    static final WorldMapEngine INSTANCE=new WorldMapEngine();WorldMapTile peekResident(int l,int x,int z){return null;}
}""")
pkgpath=TEST.joinpath(*PACKAGE.split("."))
shutil.copy(ROOT/"base/WorldMapCoords.java",pkgpath/"WorldMapCoords.java")
(pkgpath/"BaselineSampler.java").write_text(BASE.read_text().replace("WorldMapSampler","BaselineSampler"))
shutil.copy(CANDIDATE,pkgpath/"WorldMapSampler.java")
shutil.copy(ROOT/"WaterCheck.java",pkgpath/"WaterCheck.java")
classes = ROOT / "classes"
classes.mkdir(exist_ok=True)
subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-source","17","-target","17","-Xlint:-options","-d",str(classes),*map(str,TEST.rglob("*.java"))],check=True)
subprocess.run(["java","-cp",str(classes),PACKAGE+".WaterCheck"],check=True)
