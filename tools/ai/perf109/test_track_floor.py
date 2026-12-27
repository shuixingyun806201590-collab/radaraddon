"""Client broken-belt probe, using the existing PERF-4 loaded-chunk fixture."""
from pathlib import Path
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import test_perf4_sync_chunk_loads as fixture

def run():
    src = fixture.variant(fixture.source)
    level = "net/minecraft/world/level/Level.java"
    src[level] = src[level].replace("public boolean isClientSide;", """
        public boolean isClientSide;
        public long tick;
        public long getGameTime(){return tick;}
        public int reads;
    """)
    chunk = "net/minecraft/world/level/chunk/LevelChunk.java"
    src[chunk] = src[chunk].replace("return w.raw(p);", "w.reads++; return w.raw(p);")
    folder = "com/yourname/radaraddon/vehicle/wheel/"
    src[folder + "TrackFloorCache.java"] = fixture.source("vehicle/wheel/TrackFloorCache.java")
    src[folder + "FloorChecks.java"] = """
package com.yourname.radaraddon.vehicle.wheel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
public class FloorChecks {
    static void check(boolean b) { if (!b) throw new AssertionError(); }

    public static void main(String[] args) {
        var level = new ServerLevel().full(-1, 0);
        level.isClientSide = true;
        BlockPos p = new BlockPos(-1, 2, 0);
        level.set(p, Blocks.STONE.defaultBlockState());
        var probe = new TrackFloorCache();
        var pose = new double[9];
        probe.begin(level,pose,false);
        for (int i=0; i<5000; i++) check(probe.top(-.1,.2,4,0)==3);
        check(level.nowCalls==1 && level.reads==3);
        check(Double.isNaN(probe.top(-.1,.2,4,3)));
        check(Double.isNaN(probe.top(-.1,.2,1,0)));
        check(Double.isNaN(probe.top(-.1,1.2,4,0)));
        check(probe.top(-.1,.2,4,0)==3);
        probe.close();
        level.set(p,Blocks.AIR.defaultBlockState());
        level.tick=1;
        probe.begin(level,pose,false);
        check(probe.top(-.1,.2,4,0)==3 && level.nowCalls==2);
        probe.close();
        level.tick=4;
        probe.begin(level,pose,false);
        check(Double.isNaN(probe.top(-.1,.2,4,0)));
        probe.close();
        level.set(p,Blocks.STONE.defaultBlockState());
        level.tick=5;
        pose[0]=.5;
        probe.begin(level,pose,true);
        check(probe.top(-.1,.2,4,0)==3);
        probe.close();
        level.loading(-1,0);
        probe.begin(level,pose,true);
        check(Double.isNaN(probe.top(-.1,.2,4,0)) && level.loads==0);
        probe.close();
        var other=new ServerLevel().full(-1,0);
        other.tick=5;
        probe.begin(other,pose,false);
        check(Double.isNaN(probe.top(-.1,.2,4,0)) && other.loads==0);
        probe.close();
        System.out.println("Floor cache PASS: 5000 repeated probes => one chunk lookup, three blocks; interval, motion, TTL, unload, dimension");
    }
}
"""
    with tempfile.TemporaryDirectory() as tmp:
        for rel, content in src.items():
            f = Path(tmp)/rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(content, encoding="utf8")
        subprocess.run(["javac","-proc:none","-encoding","UTF-8","--release","17",*src], cwd=tmp, check=True)
        subprocess.run(["java","-cp",".","com.yourname.radaraddon.vehicle.wheel.FloorChecks"], cwd=tmp, check=True)

if __name__ == "__main__":
    run()
