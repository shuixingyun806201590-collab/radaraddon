"""FarMesh V2 repeatable CPU and actual VBO comparison against the pre-V9 renderer.

Run after compileJava with a javac argument file containing the project's runtime
classpath (same two lines used for the other standalone terrain probes):
    python tools/ai/farmesh_v2_check.py build/height-seams/cp

V8 classes are compiled in a separate namespace. Both makers see the same live
1.20.1 generator and V9 guide, including its terrain changes. Alternate order on
every pass to avoid attributing JIT warmup to one side. This measures worker CPU
per tile and the actual draw/transfer streams, not in-game frame times.
"""
from pathlib import Path
import argparse
import os
import subprocess

ROOT = Path(__file__).resolve().parents[2]
BASE = "ac11e1976b859415ed56f60f4cba5ff3ca780949"
OUT = ROOT / "build/farmesh-v2-check"
SRC = "src/main/java/com/yourname/radaraddon/dhground/"
CLASSES = ("DhGroundMaker", "DhGroundContinent", "DhGroundColours", "DhGroundFineSurface",
           "DhGroundMeshMath", "DhGroundSplit", "DhGroundMeshBuild", "DhGroundMeshScratch", "DhGroundWater",
           "DhGroundMeshSplit", "DhGroundMeshTemplates")


def baseline(path):
    return subprocess.check_output(["git", "show", BASE + ":" + path], cwd=ROOT).decode("utf-8")


def write(name, text):
    path = OUT / (name + ".java")
    path.write_text(text, encoding="utf-8")
    return str(path)


def probes():
    for name in CLASSES:
        folder = "client/" if name.startswith("DhGroundMesh") and name != "DhGroundMeshMath" else ""
        src = baseline(SRC + folder + name + ".java")
        for cls in CLASSES:
            src = src.replace(cls, cls + "V8")
        yield write(name + "V8", src)

    src = baseline("tools/ai/terr2/ContinentBench.java").split("static void out(")[0]
    yield write("ContinentBench", src + "}\n")
    src = baseline("tools/ai/continent_farmesh_review/FarMeshMakerReview.java")
    src = src.split("    /** Deliberately non-vanilla")[0].replace("FarMeshMakerReview", "FarCost")
    factory = src[src.index("    private static DhGroundMaker maker("):src.index("    private static Registry<Biome> biomes")]
    src += factory.replace("DhGroundMaker", "DhGroundMakerV8").replace(" maker(", " oldMaker(")
    yield write("FarCost", src + MEASURE)
    yield write("FarVertex", VERTICES)


VERTICES = """
package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;
import com.mojang.blaze3d.vertex.*;

public class FarVertex {
    private static final BufferBuilder BUFFER = new BufferBuilder(65536);
    public static void add(DhGroundTile tile, boolean old, long[] sums) {
        BUFFER.begin(VertexFormat.Mode.TRIANGLES, DhGroundMeshShader.FORMAT);
        if (old) DhGroundMeshBuildV8.tile(BUFFER,tile,0,0,0,false,true,k->true,null,0);
        else DhGroundMeshBuild.tile(BUFFER,tile,0,0,0,false,true,k->true,null,0);
        var baked = BUFFER.end();
        try {
            var packed = old ? null : DhGroundIndexed.pack(baked.vertexBuffer());
            int count = baked.drawState().vertexCount();
            sums[1] += packed == null ? count : packed.vertices();
            sums[2] += packed == null ? baked.vertexBuffer().remaining() : packed.bytes();
            sums[3] += count/3;
        } finally { baked.release(); }
    }
}
"""


MEASURE = """
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        long seed = 1382549L;
        double[] xs = {-9000,9000,9000,-9000}, zs = {-9000,-9000,9000,9000};
        var table = ZoneDistanceTable.build(xs,zs,(x,z)->Math.max(Math.abs(x),Math.abs(z))-9000);
        ZoneTerrain.set(table);
        var guide = ContinentGuideBuilder.buildAll(seed,xs,zs,(x,z)->72);
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner,seed);
        TerrainWorldSnapshot.publish(owner,seed,table,guide,xs,zs,0xA17E0001L);
        var snapshot = TerrainWorldSnapshot.capture(owner,seed);
        ContinentTerrain.set(guide);
        var gen = ContinentBench.gen(seed,true);
        Registry<Biome> registry = biomes();
        var current = maker(gen,registry,snapshot,DhGroundMaker.HEIGHTS_FINAL);
        var previous = oldMaker(gen,registry,snapshot,DhGroundMaker.HEIGHTS_FINAL);
        require(guide.v9(), "expected V9 guide");
        var clock = java.lang.management.ManagementFactory.getThreadMXBean();
        require(clock.isCurrentThreadCpuTimeSupported(), "CPU clock unavailable");
        if (!clock.isThreadCpuTimeEnabled()) clock.setThreadCpuTimeEnabled(true);
        long[][] sums = new long[2][4];
        for (int round=-4; round<12; round++) {
            for (int p=0; p<2; p++) {
                boolean old = ((round+p)&1)==0;
                long[] total = sums[old ? 0 : 1];
                var batch = new DhGroundTile[24];
                var coords = new Random(seed+round);
                long start = clock.getCurrentThreadCpuTime();
                for (int k=0; k<batch.length; k++) {
                    int tier = k%4;
                    int x = (coords.nextInt(20000)-10000)>>(6+tier);
                    int z = (coords.nextInt(20000)-10000)>>(6+tier);
                    batch[k] = old ? previous.make(tier,x,z,true) : current.make(tier,x,z,true);
                }
                long cpu = clock.getCurrentThreadCpuTime()-start;
                if (round<0) continue;
                total[0] += cpu;
                for (var tile:batch)
                    com.yourname.radaraddon.dhground.client.FarVertex.add(tile,old,total);
            }
        }
        System.err.println("V8/V9 x 288 tiles, [cpu ns, VBO vertices, upload bytes, triangles]");
        for (long[] row:sums) System.err.println(Arrays.toString(row));
        require(sums[0][0]>0 && sums[1][0]>0, "No CPU samples");
        require(sums[1][0]<=sums[0][0]*1.08, "CPU > +8%");
        require(sums[1][1]<=sums[0][1], "vertex budget");
        require(sums[1][2]<=sums[0][2], "upload budget");
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classpath", type=Path)
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    cp = args.classpath.read_text(encoding="utf-8-sig").splitlines()
    classes = OUT / "classes"
    classes.mkdir(exist_ok=True)
    cp[1] = str(classes.relative_to(ROOT)) + os.pathsep + cp[1]
    classpath = OUT / "classpath"
    classpath.write_text("\n".join(cp) + "\n", encoding="utf-8")
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "@" + str(classpath),
                    "-d", str(classes), *probes()], cwd=ROOT, check=True)
    subprocess.run(["java", "-XX:ActiveProcessorCount=3", "-Xmx1500m",
                    "@" + str(classpath), "FarCost"], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
