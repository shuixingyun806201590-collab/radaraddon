"""Compare production world-map sampling with a pre-104 commit (default 1c8889a4d).

Run with Python and JDK 17 from a checkout containing the baseline Git objects.
The first probe counts calls on a tinted surface and exercises live camo changes.
The second compares 180,000 mixed columns with the existing R8 water fixtures.
"""
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
MAP = "com.yourname.radaraddon.client.worldmap"
SRC = ROOT / "src/main/java" / MAP.replace(".", "/")

# White sprite. The tint provider varies by state, position and call-time environment.
STUBS = {
    "core.BlockPos": """public class BlockPos {
        public static final BlockPos ZERO=new BlockPos(0,0,0);
        public int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
        public int getX(){return x;} public int getZ(){return z;}
        public BlockPos immutable(){return new BlockPos(x,y,z);}
        public static class MutableBlockPos extends BlockPos {
            public MutableBlockPos(){super(0,0,0);}
            public MutableBlockPos set(int x,int y,int z){this.x=x;this.y=y;this.z=z;return this;}
            public MutableBlockPos setY(int y){this.y=y;return this;}
        }
    }""",
    "core.Holder": "public record Holder<T>(T value) {}",
    "core.Direction": "public enum Direction {UP}",
    "tags.BlockTags": "public class BlockTags {public static final int LEAVES=1;}",
    "tags.FluidTags": "public class FluidTags {public static final int WATER=1;}",
    "resources.ResourceLocation": "public record ResourceLocation(String getPath) {}",
    "core.registries.BuiltInRegistries": """public class BuiltInRegistries {
        public static final BuiltInRegistries BLOCK=new BuiltInRegistries();
        public net.minecraft.resources.ResourceLocation getKey(Object block){return new net.minecraft.resources.ResourceLocation("grass");}
    }""",
    "util.Mth": """public class Mth {
        public static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));}
        public static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}
    }""",
    "util.RandomSource": "public record RandomSource(long seed){public static RandomSource create(long seed){return new RandomSource(seed);}}",
    "world.level.BlockAndTintGetter": "public interface BlockAndTintGetter {}",
    "world.level.EmptyBlockGetter": "public enum EmptyBlockGetter {INSTANCE}",
    "world.level.levelgen.Heightmap": "public class Heightmap {public enum Types {MOTION_BLOCKING,WORLD_SURFACE}}",
    "world.level.biome.Biome": """public class Biome {
        public int getWaterColor(){return 0;} public int getFoliageColor(){return 0;} public int getGrassColor(int x,int z){return 0;}
    }""",
    "world.level.material.MapColor": "public enum MapColor {NONE,GRASS,PLANT;public int col;}",
    "world.level.block.GrassBlock": "public class GrassBlock {}",
    "world.level.block.state.BlockState": """public record BlockState(boolean hasBlockEntity,int tint) {
        public boolean isAir(){return false;} public Object getBlock(){return this;}
        public BlockState getFluidState(){return this;} public boolean isEmpty(){return true;} public boolean is(int tag){return false;}
        public net.minecraft.world.level.material.MapColor getMapColor(Object level,Object pos){throw new AssertionError();}
    }""",
    "world.level.block.entity.BlockEntity": """public class BlockEntity {
        public BlockState material; public BlockState getMaterial(){return material;}
    }""",
    "world.level.Level": """public class Level implements BlockAndTintGetter {
        public final LevelChunk chunk=new LevelChunk(); public int checks,gets; public boolean loaded=true;
        public int getMinBuildHeight(){return -64;}
        public boolean hasChunkAt(BlockPos p){checks++;return loaded;}
        public Object getChunk(BlockPos p){gets++;return chunk;}
        public net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> getBiome(BlockPos p){throw new AssertionError();}
    }""",
    "world.level.chunk.LevelChunk": """public class LevelChunk {
        public int x,z,reads,queries;
        public BlockState state=new BlockState(false,0x123400);
        public net.minecraft.world.level.block.entity.BlockEntity entity;
        public LevelChunk getPos(){return this;} public int getMinBlockX(){return 0;} public int getMinBlockZ(){return 0;}
        public int getHeight(Object type,int x,int z){return 71;} public int getSectionsCount(){return 24;}
        public int getSectionIndex(int y){throw new AssertionError();} public LevelChunk getSection(int i){throw new AssertionError();}
        public boolean maybeHas(java.util.function.Predicate<BlockState> p){throw new AssertionError();}
        public BlockState getBlockState(BlockPos p){reads++;return state;}
        public LevelChunk getBlockEntities(){return this;}
        public net.minecraft.world.level.block.entity.BlockEntity get(BlockPos p){queries++;return entity;}
    }""",
    "client.Minecraft": """public class Minecraft {
        public static final Minecraft INSTANCE=new Minecraft(); public static Minecraft getInstance(){return INSTANCE;}
        public static int tints,models,offset;
        public Minecraft getBlockRenderer(){return this;} public Minecraft getBlockColors(){return this;}
        public net.minecraft.client.resources.model.BakedModel getBlockModel(BlockState st){
            models++;return new net.minecraft.client.resources.model.BakedModel();
        }
        public int getColor(BlockState st,Object level,BlockPos p,int index){
            tints++;return st.tint()+p.x+16*p.z+offset;
        }
    }""",
    "client.resources.model.BakedModel": """import net.minecraft.client.renderer.block.model.BakedQuad;
    public class BakedModel {public java.util.List<BakedQuad> getQuads(Object st,Object dir,Object r){return java.util.List.of(new BakedQuad());}}""",
    "client.renderer.block.model.BakedQuad": """import net.minecraft.client.renderer.texture.TextureAtlasSprite;
    public class BakedQuad {
        public TextureAtlasSprite getSprite(){return new TextureAtlasSprite();}
        public boolean isTinted(){return true;} public int getTintIndex(){return 0;}
    }""",
    "client.renderer.texture.TextureAtlasSprite": """public class TextureAtlasSprite {
        public TextureAtlasSprite contents(){return this;} public int width(){return 1;} public int height(){return 1;}
        public int getPixelRGBA(int a,int b,int c){return 0xffffffff;}
    }""",
}

CHECK = """
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
class WorldMapEngine {
    static final WorldMapEngine INSTANCE=new WorldMapEngine();
    WorldMapTile peekResident(int a,int x,int z){return null;}
}
class WorldMapTile {
    int rx,rz; int[] argb=new int[65536],height=new int[65536];
    void setPixel(int x,int z,int color,int y){argb[z*256+x]=color;height[z*256+x]=y;}
    void setArgb(int i,int color){argb[i]=color;}
    void markChunkFilled(int x,int z){}
}
class MapCheck {
    public static void main(String[] args) {
        boolean baseline=args.length>0;
        int checks=baseline?65:0;
        var level=new Level();var c=level.chunk;var tile=new WorldMapTile();
        int end=WorldMapSampler.sampleRange(level,c,tile,0,64,Long.MAX_VALUE);
        System.out.printf("%s 64 ordinary columns: blockReads=%d hasChunk=%d getChunk=%d BE=%d model=%d tint=%d%n",
            baseline?"baseline":"candidate",c.reads,level.checks,level.gets,c.queries,Minecraft.models,Minecraft.tints);
        assert end==64 && c.reads==(baseline ? 128 : 64);
        assert level.checks==(baseline ? 64 : 0) && level.gets==level.checks && c.queries==level.checks;
        assert Minecraft.models==1 && Minecraft.tints==64;
        for(int i=0;i<64;i++){
            int pixel=(i>>4)*256+(i&15);
            assert tile.argb[pixel]==0xff123400+i && tile.height[pixel]==71;
        }
        Minecraft.offset=7;
        WorldMapSampler.sampleRange(level,c,tile,0,1,Long.MAX_VALUE);
        assert tile.argb[0]==0xff123407 && Minecraft.tints==65 && Minecraft.models==1;
        c.state=new BlockState(true,0x123400);
        c.entity=new BlockEntity(); c.entity.material=new BlockState(false,0x659900);
        WorldMapSampler.sampleRange(level,c,tile,0,1,Long.MAX_VALUE);
        assert tile.argb[0]==0xff659907 && c.queries==checks+1;
        c.entity.material=new BlockState(false,0x777700);
        WorldMapSampler.sampleRange(level,c,tile,0,1,Long.MAX_VALUE);
        assert tile.argb[0]==0xff777707 && c.queries==checks+2;
        c.entity=null;
        WorldMapSampler.sampleRange(level,c,tile,0,1,Long.MAX_VALUE);
        assert tile.argb[0]==0xff123407 && c.queries==checks+3;
        level.loaded=false;
        WorldMapSampler.sampleRange(level,c,tile,0,1,Long.MAX_VALUE);
        assert tile.argb[0]==0xff123407 && level.checks==checks+4 && level.gets==checks+3 && c.queries==checks+3;
        System.out.println("live tint, changed copycat material, absent BE and unloaded chunk OK");
    }
}
"""


def previous(file, baseline):
    path = file.relative_to(ROOT).as_posix()
    return subprocess.check_output(["git", "show", f"{baseline}:{path}"], cwd=ROOT)


def check_appearance(baseline=None):
    with tempfile.TemporaryDirectory() as temp:
        files = []
        stubs = {"net.minecraft." + k: v for k, v in STUBS.items()}
        stubs["org.jetbrains.annotations.Nullable"] = "public @interface Nullable {}"
        stubs[MAP + ".MapCheck"] = CHECK
        for name, body in stubs.items():
            pkg, _, cls = name.rpartition(".")
            file = Path(temp) / (cls + ".java")
            file.write_text(f"package {pkg};\nimport net.minecraft.core.BlockPos;\n"
                            "import net.minecraft.world.level.chunk.LevelChunk;\n"
                            "import net.minecraft.world.level.block.state.BlockState;\n" + body, encoding="utf-8")
            files.append(file)
        for name in ("Appearance", "Sampler", "Coords"):
            file = SRC / f"WorldMap{name}.java"
            if baseline:
                body = previous(file, baseline)
                file = Path(temp) / file.name
                file.write_bytes(body)
            files.append(file)
        subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "--release", "17", "-d", temp, *files], check=True)
        subprocess.run(["java", "-Xmx128m", "-ea", "-cp", temp, MAP + ".MapCheck", *([baseline] if baseline else [])], check=True)


def check_columns(baseline):
    fixtures = ROOT / "docs/ai/evidence/farmesh-terrain-worldmap-r8-20261205/tests"
    with tempfile.TemporaryDirectory() as temp:
        temp = Path(temp)
        base = temp / "base"
        candidate = temp / "candidate" / SRC.relative_to(ROOT)
        base.mkdir()
        candidate.mkdir(parents=True)
        for name in ("WorldMapCoords.java", "WorldMapSampler.java"):
            (base / name).write_bytes(previous(SRC / name, baseline))
        shutil.copy(SRC / "WorldMapSampler.java", candidate)
        shutil.copy(fixtures / "verify.py", temp)

        # Unlike the pre-R8 sampler, both revisions already scan water palettes.
        # Count the candidate's probes independently and keep all pixel/trace checks.
        probe = (fixtures / "WaterCheck.java").read_text(encoding="utf-8")
        for old, new in (
            ("chunk.reads!=320 || oldBatchReads!=1664", "chunk.reads!=256 || oldBatchReads!=320"),
            ("int oldBatchReads=chunk.reads;", "int oldBatchReads=chunk.reads; chunk.paletteChecks=0;"),
            ("long editsTrace=level.colorTrace;", "long editsTrace=level.colorTrace; chunk.paletteChecks=0;"),
        ):
            if probe.count(old) != 1:
                raise RuntimeError(f"Unexpected R8 fixture at {old!r}")
            probe = probe.replace(old, new)
        (temp / "WaterCheck.java").write_text(probe, encoding="utf-8")
        env = dict(os.environ, PYTHONUTF8="1")
        env["JAVA_TOOL_OPTIONS"] = env.get("JAVA_TOOL_OPTIONS", "") + " -Dfile.encoding=UTF-8 -Xmx128m"
        subprocess.run([sys.executable, "verify.py"], cwd=temp, env=env, check=True)


if __name__ == "__main__":
    revision = sys.argv[1] if len(sys.argv) > 1 else "1c8889a4d"
    print(f"worldmap baseline={revision} candidate=working tree", flush=True)
    check_appearance(revision)
    check_appearance()
    check_columns(revision)
