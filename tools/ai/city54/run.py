"""Run in an empty scratch directory, with the local Mojang-mapped 1.20.1 test runtime."""
import os, subprocess, sys, tempfile, zipfile
from pathlib import Path

here = Path(__file__).resolve().parent
root = here.parents[2]
src = root/'src/main/java'
main = src/'com/yourname/radaraddon/campaign'
runtime = Path(sys.argv[1]).resolve()
out = Path(sys.argv[2]).resolve()
out.mkdir(exist_ok=True, parents=True)
out = Path(tempfile.mkdtemp(prefix="check-",dir=out))
# The local ART mapping cache retains obsolete signed entries for the obfuscated names.
# Package the remapped test classes and data in scratch; never modify the runtime cache.
testjar = out/'test-mapped.jar'
with zipfile.ZipFile(runtime/'mapped.jar') as mapped, zipfile.ZipFile(testjar,'w') as dest:
    for entry in mapped.namelist():
        if not entry.startswith('META-INF/') or entry.startswith('META-INF/services/'):
            dest.writestr(entry,mapped.read(entry))
cp = os.pathsep.join(str(x) for x in (out,root/'src/main/resources',testjar,runtime/'libs/*'))
s = (main/'CampaignCityWork.java').read_text(encoding='utf8')
extract = s[s.index('    static final class Index {'):s.index('    void unpack(CityPlan p)')]
index = out/'CityIndex.java'
index.write_text("""package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
class CityIndex {
""" + extract + "}\n", encoding='utf8')
v = (main/'CampaignVillages.java').read_text(encoding='utf8')
village = out/'CampaignVillages.java'
village.write_text("""package com.yourname.radaraddon.campaign;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
class CampaignVillages {
    static final int BLOCKS_PER_TICK=64;
    static boolean owns(ServerLevel l,BlockPos p){return CampaignVillageData.get(l).owned.contains(p.asLong());}
    static boolean forbidden(ServerLevel l,CampaignSavedData d,int x,int z){return false;}
""" + v[v.index('    static void compact('):v.index('    private static void plan(')]
    + v[v.index('    static void place('):v.index('    static BlockPos world(')]
    + v[v.index('    static LevelChunk chunk('):v.index('    static boolean forbidden(')]
    + v[v.index('    static boolean naturalGround('):],encoding='utf8')
# Use the actual adaptive placement entry point, with only the world budget supplied by the fixture.
resume = (main/'VillageContinuation.java').read_text(encoding='utf8')
placement = out/'VillageContinuation.java'
placement.write_text("""package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;
class VillageContinuation {
    static long writes,batches;
    static CampaignVillageSite waiting;
    static void release(){ waiting=null; }
""" + resume[resume.index('    private static final int MULTIPLIER'):resume.index('    private static boolean near(')]
    + resume[resume.index('    static void place('):resume.index('    static String status(')] + "}\n",encoding='utf8')
subprocess.run(['javac','-J-XX:ActiveProcessorCount=2','-J-Xmx300m','-proc:none','-encoding','UTF-8','-d',out,'-cp',cp,
                '-sourcepath',src,here/'CityServerBench.java',index,village,placement,here/'RoadsideTest.java',main/'RoadsideSurvey.java',main/'RoadsideSettlements.java'],check=True,cwd=out)
for r in sys.argv[3:]:
    subprocess.run(['java','-XX:ActiveProcessorCount=5','-Xmx1300m' if r=='0' else '-Xmx8500m','-cp',cp,
                    'com.yourname.radaraddon.campaign.CityServerBench',r],check=True,cwd=out)
