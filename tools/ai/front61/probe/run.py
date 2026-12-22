"""Run from the source checkout with JDK 17 and the mapped vanilla test jars."""
import argparse
import os
from pathlib import Path
import subprocess

here = Path(__file__).resolve().parent
root = here.parents[3]
campaign = root / "src/main/java/com/yourname/radaraddon/campaign"
args = argparse.ArgumentParser(description=__doc__)
args.add_argument("--output", type=Path, default=Path("D:/CodexBuilds/haihou-front61/D/probe"))
args.add_argument("--jar", type=Path, default=Path("D:/CodexBuilds/city54/server/check-gnlg2d91/test-mapped.jar"))
args.add_argument("--libs", type=Path, default=Path("D:/CodexBuilds/town-mc-1201/libs"))
args.add_argument("--main", type=Path, default=root / "build/classes/java/main")
options = args.parse_args()
out = options.output.resolve()
classes = out / "classes"
classes.mkdir(exist_ok=True, parents=True)
cp = os.pathsep.join(str(p.resolve()) for p in (classes, options.main, options.jar, options.libs / "*"))
# Exercise the real terrain/replaceability helpers without loading the rest of the
# village generator (Forge, VS and the live server's other campaign services).
source = (campaign / "CampaignVillages.java").read_text(encoding="utf-8")
fragment = out / "CampaignVillages.java"
fragment.write_text("""package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
final class CampaignVillages {
    static boolean owns(ServerLevel l,BlockPos p){return CampaignVillageData.get(l).owned.contains(p.asLong());}
""" + source[source.index("    static LevelChunk chunk("):], encoding="utf-8")
sources = [campaign / (name + ".java") for name in
           ("CampaignVillageWrite", "FrontSite", "FrontSites", "FrontStrip", "FrontParty", "FrontEscort", "FrontTankPad", "FrontJournal", "FrontSurvey", "TrenchField", "TrenchLog")]
leases = out / "AmmoChunkLeases.java"
leases.write_text("""package com.yourname.radaraddon.munition.terrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import java.util.UUID;
public final class AmmoChunkLeases {
    public static final int OWNER_TTL=40;
    public static void release(ServerLevel l, UUID id) {}
    public static boolean request(ServerLevel l, UUID id, ChunkPos p, LeasePurpose purpose, int radius){return true;}
}
""", encoding="utf-8")
sources.extend([leases, campaign / "soldier/FrontMarch.java", campaign / "soldier/SoldierPathBudget.java", here / "FrontMarchCheck.java"])
sources.extend(sorted((campaign / "front").glob("*.java")))
sources.extend([fragment, here / "FrontPlatoon.java", here / "FrontProbe.java", here / "FrontPassages.java", here / "FakePlayer.java"])
subprocess.run(["javac", "-J-Xmx224m", "-J-XX:ActiveProcessorCount=1", "-J-Duser.language=en",
                "--release", "17", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", classes,
                *sources], cwd=out, check=True)
subprocess.run(["java", "-Xmx390m", "-XX:ActiveProcessorCount=1", "-Dfile.encoding=UTF-8", "-ea",
                "-cp", cp, "com.yourname.radaraddon.campaign.FrontProbe"], cwd=out, check=True)
