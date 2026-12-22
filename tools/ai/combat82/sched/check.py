"""Offline production schedule and section walk. Mock only level/chunk storage in a temporary tree."""
from pathlib import Path
import tempfile
import subprocess

here = Path(__file__).resolve().parent
mod = here.parents[3] / "src/main/java/com/yourname/radaraddon"
sources = [mod / path for path in ("ai/AirScanPeriod.java", "server/vsr/ShipRetryQueue.java",
                                   "vsr/ShipRenderHealPlan.java", "campaign/CampaignHullVolume.java")]
sources.extend(here.glob("*.java"))
fixtures = {
    "ServerLevel": """package net.minecraft.server.level;
import net.minecraft.world.level.chunk.LevelChunk;
public class ServerLevel {
    public int reads;
    public boolean missing;
    public int getMinSection(){return -4;}
    public int getMaxSection(){return 20;}
    public int getSectionIndexFromSectionY(int y){return y+4;}
    public ServerLevel getChunkSource(){return this;}
    public LevelChunk getChunkNow(int x,int z){reads++;return missing?null:new LevelChunk(x,z);}
    public static int value(int x,int y,int z){
        if(y < -64 || y >= 320 || (y>=160 && y<192) || ((y>>4)&3)==1)return 0;
        return Math.floorMod(x*71 + z*101 + y*79,173) < 2 ? 1 + (x&1) : 0;
    }
}""",
    "LevelChunk": """package net.minecraft.world.level.chunk;
public record LevelChunk(int x,int z) {
    public LevelChunkSection getSection(int i){return new LevelChunkSection(x,i-4,z);}
}""",
    "LevelChunkSection": """package net.minecraft.world.level.chunk;
import net.minecraft.server.level.ServerLevel;
public record LevelChunkSection(int x,int y,int z) {
    public boolean hasOnlyAir(){return y==10 || y==11 || (y&3)==1;}
    public State getBlockState(int i,int j,int k){
        if(((i|j|k)&~15)!=0)throw new AssertionError("local");
        return new State(ServerLevel.value(16*x+i,16*y+j,16*z+k));
    }
    public record State(int value){
        public boolean isAir(){return value==0;}
        public State getFluidState(){return this;}
        public boolean isEmpty(){return value!=2;}
    }
}"""
}
with tempfile.TemporaryDirectory() as work:
    for name, body in fixtures.items():
        f = Path(work) / (name + ".java")
        f.write_text(body,encoding="utf8")
        sources.append(f)
    subprocess.run(["javac","-proc:none","--release","17","-encoding","UTF-8","-d", work,*sources], check=True)
    for test in ("server.vsr.ScheduleCheck","campaign.HullVolumeCheck"):
        subprocess.run(["java","-Xmx128m","-cp",work,"com.yourname.radaraddon."+test], check=True)
