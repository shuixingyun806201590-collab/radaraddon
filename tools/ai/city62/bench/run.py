"""Resume an isolated city with the reference and current write loops. Requires the city54 mapped runtime."""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / "src/main/java"
MAIN = SRC / "com/yourname/radaraddon/campaign"
BASE = "9346068c7c6b214128ac2cdcf60c40bebeead36a"
PKG = "com.yourname.radaraddon.campaign"


def read(name, old=False):
    path = MAIN / (name + ".java")
    if not old:
        return path.read_text(encoding="utf-8")
    return subprocess.check_output(["git", "show", f"{BASE}:{path.relative_to(ROOT).as_posix()}"], cwd=ROOT).decode("utf-8")


def between(text, start, end):
    begin = text.index(start)
    return text[begin:text.index(end, begin)]


def generate(out):
    def write(name, text):
        (out / (name + ".java")).write_text(text, encoding="utf-8")

    journal = read("CampaignRoadJournal")
    write("CampaignRoadJournal", ("package " + PKG + ";\nimport net.minecraft.core.BlockPos;\n"
          "import net.minecraft.world.level.block.Block;\nimport net.minecraft.world.level.block.state.BlockState;\n"
          "import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;\n"
          + between(journal, "final class CampaignRoadJournal", "private long[] staleKeys")
          + between(journal, "void keep(BlockPos", "/** Sorted snapshot") + "}\n"))
    write("CampaignNatural", read("CampaignNatural").replace("net.minecraftforge.common.Tags.Blocks.STONE", "BlockTags.BASE_STONE_OVERWORLD"))
    names = ["CampaignCityWork", "CampaignRoadGround", "CampaignCityFelling", "CampaignCityFellLevel", "CampaignCityFellWorld",
             "CampaignCityPonds", "MainlandBudget", "CityDispatch", "CampaignConstruction"]
    for tag in ["Old", "New"]:
        for name in names:
            s = read(name, tag == "Old")
            if name == "CampaignConstruction":
                # Keep the real admission and time checks. The elapsed, mean and previous tick signals
                # are supplied; this is an unfinished mainland city with no travel pressure or focus.
                begin = between(s, "static boolean beginCities(", "static boolean cityAdmitted(")
                begin = (begin.replace("level.getServer().getAverageTickTime()", "mean")
                         .replace("level.getServer().getTickCount()", "turn")
                         .replace("FlightWorkPressure.active()", "false")
                         .replace("FlightWorkPressure.level()", "0")
                         .replace("com.yourname.radaraddon.world.FlightFramePressure.recent(now)", "0")
                         .replace("enabled(level)", "true").replace("hasFocus(level)", "false"))
                args = "null,true,true" if "boolean unfinished" in begin else "null,true"
                s = f"""package {PKG};
import net.minecraft.server.level.ServerLevel;
class CampaignConstruction {{
    static boolean cityBlocked;
    static long cityDeadline,previousTick,spentNs;
    static int turn;
    static double mean;
    static long elapsed(long now) {{ return spentNs; }}
    static boolean cityWork(ServerLevel level) {{ return moreCityWork(); }}
    static boolean spareConstruction(ServerLevel level) {{
        return previousTick<38_000_000L && spentNs<28_000_000L && MainlandBudget.spare(mean,false,false);
    }}
    {begin}
    static int start(int tick, int ms, long spent, long previous) {{
        turn=tick; mean=ms; spentNs=spent; previousTick=previous;
        boolean fast=beginCities({args});
        return cityDeadline==0 ? 0 : MainlandBudget.blocks(128,fast);
    }}
}}
"""
            if name == "CampaignCityWork":
                # Train curve bindings are outside write(). Use vanilla palette supplied by the bench.
                s = s[:s.index("    boolean attach(")] + s[s.index("    final Map<Long, CampaignCityFelling>"):]
            if name == "CampaignRoadGround":
                s = s.replace("import com.yourname.radaraddon.vs2.VS2ReflectionHelper;", "")
            s = s.replace("com.yourname.radaraddon.vs2.VS2ReflectionHelper", "VS2ReflectionHelper")
            if name == "CampaignCityPonds":
                # Keep both versions' actual per-chunk dry survey and water plant checks.
                # The level is flat, all heights dry. Refuse wet input rather than faking a successful fill.
                dry = between(s, "static boolean dry(", "private boolean postponed(") if "static boolean dry(" in s else ""
                dry_test = between(s, "if (list.length > 64", "CampaignCityPondLevel world =").replace(
                    "dependencies.release();", "") if dry else ""
                s = f"""package {PKG};
import java.util.*;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
final class CampaignCityPonds {{
    final Set<Long> ready = new HashSet<>(), unsafe = new HashSet<>();
    void releaseDependencies() {{}}
    CampaignCityPondStep resumePending(ServerLevel l, CampaignRoadJournal j, RoadGroundProbe g, CampaignCityWork w, int budget) {{
        throw new AssertionError("unexpected pond");
    }}
    CampaignCityPondStep beforeChunk(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground,
            CampaignCityWork work, long chunk, int budget, IntFunction<BlockState> stateOf) {{
        if (ready.contains(chunk)) return new CampaignCityPondStep(true,0);
        CityPlan plan=work.plan;
        int[] list=work.byChunk.get(chunk);
        CityHeights heights=work.heights;
        {dry_test}
        {between(s,'Set<Long> landscapeColumns','int configuredBudget')}
        if (!columns.isEmpty()) throw new AssertionError("wet fixture");
        ready.add(chunk);
        return new CampaignCityPondStep(true,0);
    }}
    {dry}
    {between(s,'private static boolean scenery(', '/** OP command:')}
}}
"""
            for n in names:
                s = s.replace(n, tag+n)
            write(tag+name, s)
    # Verify the two bytecode variants compile against the exact same installed Minecraft classes.
    return sorted(out.glob("*.java"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mapped", type=Path, help="unsigned 1.20.1 test-mapped.jar from city54")
    parser.add_argument("libs", type=Path)
    parser.add_argument("scratch", type=Path)
    parser.add_argument("--radius", type=int, default=120)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--signal33", action="store_true", help="simulated 33 ms recovery on a solid subgrade")
    parser.add_argument("--paced", action="store_true", help="paced 50 ms loop for the two tickChildren loads")
    args = parser.parse_args()
    args.scratch.mkdir(parents=True, exist_ok=True)
    out = Path(tempfile.mkdtemp(prefix="half-", dir=args.scratch.resolve()))
    print("bench at", out, flush=True)
    files = generate(out)
    cp = os.pathsep.join(map(str,[out, ROOT/"src/main/resources", args.mapped.resolve(), args.libs.resolve()/"*"]))
    subprocess.run(["javac","-J-Xmx350m","-J-XX:ActiveProcessorCount=2","-proc:none","-encoding","UTF-8",
                    "--release","17","-cp",cp,"-d",out,"-sourcepath",SRC,*files,
                    HERE/"ResumeBench.java"], check=True, cwd=out)
    if not args.compile_only:
        subprocess.run(["java","-XX:ActiveProcessorCount=2","-Xmx1750m","-cp",cp,
                        PKG+".ResumeBench",str(args.radius),str(args.paced),str(args.signal33)],check=True,cwd=out)


if __name__ == "__main__":
    main()
