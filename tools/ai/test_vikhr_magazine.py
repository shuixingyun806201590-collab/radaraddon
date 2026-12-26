"""Native fixed/mounted APU-6 regression. --baseline 01f5e629b should fail on shot one."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
import test_crew_fleet_launch as fx

P = fx.P
PROBE = """package com.yourname.radaraddon.fleet;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
public class MagazineProbe {
 static final BlockPos P=BlockPos.ZERO;
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void run(FleetLauncherKind k,boolean mounted){
  var l=new ServerLevel();var be=new FleetLauncherBlockEntity(l,k);
  var ace=mounted?new AbstractContraptionEntity(l):null;
  l.shown=be.state=new BlockState(k.cells);
  LaserPodRackScan.CACHE.clear();
  boolean apu=k==FleetLauncherKind.VIKHR_APU6;
  for(int n=k.cells;n>0;n--){
   String shot=k+" "+(mounted?"mounted":"fixed")+" shot "+(k.cells-n+1);
   if(apu)check(LaserPodRackScan.count(k,l.shown)==n,"pre-shot scan");
   int mask=be.mask,selected=be.selected;
   l.admit=false;l.tick+=55;
   check(!be.request(ace,P,P)&&!be.busy()&&l.attempts==2*(k.cells-n)+1,shot+" failed spawn");
   check(be.selected==selected&&be.mask==mask&&be.ammo()==n&&l.shown.ammo()==n,shot+" lost ammo on failure");
   l.admit=true;l.tick+=55;
   check(be.request(ace,P,P)&&l.spawned==k.cells-n+1,shot+" spawn");
   check(be.mask==(mask&~(1<<selected))&&be.ammo()==n-1&&be.state.ammo()==n-1,shot+" mask/AMMO");
   if(k==FleetLauncherKind.HARPOON_RACK){check(l.shown.ammo()==-1,shot+" expected empty rack");return;}
   check(l.shown.ammo()==n-1,shot+" expected "+(n-1)+" rounds, got "+l.shown.ammo()+" (-1 = replaced rack)");
   if(apu)check(LaserPodRackScan.count(k,l.shown)==n-1,shot+" stale scan");
  }
  l.tick+=55;
  check(!be.request(ace,P,P)&&l.attempts==2*k.cells,"empty rack fired");
  for(int n=1;n<=k.cells;n++){
   if(mounted)be.insert(ace,P);else check(be.reload(),"reload refused "+n);
   check(be.ammo()==n&&l.shown.ammo()==n&&(!mounted||be.spent==n),"reload "+n);
   if(apu)check(LaserPodRackScan.count(k,l.shown)==n,"stale reload scan "+n);
  }
  if(mounted)be.insert(ace,P);else check(!be.reload(),"overfill");
  check(be.ammo()==k.cells&&(!mounted||be.spent==k.cells),"consumed extra ammo");
 }
 public static void main(String[] args){
  com.yourname.radaraddon.crew.CrewGun.held=false;
  for(boolean mounted:new boolean[]{false,true}){
   run(FleetLauncherKind.VIKHR_APU6,mounted);
   run(FleetLauncherKind.HARPOON_RACK,mounted);run(FleetLauncherKind.O25,mounted);
  }
  System.out.println("PASS fixed + mounted 6..0, spawn rejection, AMMO/scan, reload, Harpoon/O25");
 }
}"""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--baseline")
    ref = parser.parse_args().baseline

    def read(name):
        path = fx.SRC / (name + ".java")
        if ref:
            spec = f"{ref}:{path.relative_to(fx.ROOT).as_posix()}"
            return subprocess.check_output(["git", "show", spec], cwd=fx.ROOT, encoding="utf-8")
        return path.read_text(encoding="utf-8")

    files = fx.S.copy()
    for name in ("fleet/FleetMagazine", "fleet/FleetLauncherKind", "fleet/FleetRound", "fleet/FleetRackKinds",
                 "fleet/FleetLaunchTicket", "fleet/S25OPhysics", "MissileFlightProfile", "flight/FlightAeroCoeff"):
        files[P + name + ".java"] = read(name)
    # Reuse just the boundary fixtures and entity fields. Exercise production request through setCount/changed.
    fx.source = read("fleet/FleetLauncherBlockEntity")
    be = fx.native.split("public void setBlockState(")[0] + """
    BlockState state;
    void setBlockState(BlockState s){state=s;} BlockState getBlockState(){return state;}
    FleetLauncherKind kind(){return kind;} CompoundTag getPersistentData(){return data;}
    void setChanged(){} CompoundTag saveWithFullMetadata(){return new CompoundTag();}
    boolean ejectCap(int cell,Object a,Object b,Object c){return true;}
    Vec3 worldPoint(Vec3 v,Object a,Object p){return v;}
    """
    for sig in ("boolean busy(", "boolean launchReady(", "int ammo(", "void reconcile(", "void resetLoadedCell(",
                "boolean reload(", "boolean request(", "boolean requestNative(", "void advance(", "void finishCrew(",
                "void cancel(", "void setCount(", "void changed("):
        be += fx.method(sig) + "\n"
    # Enter interactMounted with a matching ammunition stack and a survival player.
    be += """
    int spent; boolean instabuild=false;
    FleetLauncherBlockEntity getAbilities(){return this;} void shrink(int n){spent+=n;}
    void insert(AbstractContraptionEntity ace,BlockPos local){var player=this;var stack=this;
    """ + fx.method("if(!busy()&&ammo()<kind().cells)") + "}"
    files[P+"fleet/FleetLauncherBlockEntity.java"] = be + "}"
    files[P+"fleet/MagazineProbe.java"] = PROBE
    files[P+"fleet/FleetLauncherBlock.java"] = """package com.yourname.radaraddon.fleet;
        public class FleetLauncherBlock {static final Object FACING=new Object(); public static final int AMMO=1;}"""
    files["net/minecraft/world/level/block/state/BlockState.java"] = """package net.minecraft.world.level.block.state;
        public record BlockState(int ammo){public BlockState(){this(-1);}
        public int getValue(int key){return ammo;} public BlockState setValue(int key,int count){return new BlockState(count);}
        public net.minecraft.core.Direction getValue(Object key){return net.minecraft.core.Direction.NORTH;}}"""
    level = "net/minecraft/world/level/Level.java"
    files[level] = files[level].replace("return true;", "shown=s;return true;")[:-1] + """
        public boolean isClientSide; public net.minecraft.world.level.block.state.BlockState shown;
        public void sendBlockUpdated(Object...args){} }"""
    ace = "com/simibubi/create/content/contraptions/AbstractContraptionEntity.java"
    files[ace] = files[ace].replace("Object info){}", """Object info){level.shown=
        ((net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo)info).state();}""")
    # Prime one cached row, then read it again without TTL expiry. Use the actual invalidator and fleet count.
    fx.source = read("LaserPodRackScan")
    start = fx.source.index("int count =", fx.source.index("instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f)"))
    count = fx.source[start:fx.source.index(";", start) + 1].replace("f.kind", "kind")
    files[P+"LaserPodRackScan.java"] = """package com.yourname.radaraddon;
        import net.minecraft.core.BlockPos;
        public class LaserPodRackScan {
        public static final java.util.Map<Integer,Integer> CACHE=new java.util.HashMap<>();
        public static int count(com.yourname.radaraddon.fleet.FleetLauncherKind kind,
            net.minecraft.world.level.block.state.BlockState state){
            return CACHE.computeIfAbsent(0,key->{""" + count + "return count;});}\n" + fx.method(
        "public static void invalidateCacheNear(") + "}"
    with tempfile.TemporaryDirectory(prefix="vikhr-magazine-") as tmp:
        for name, text in files.items():
            path = Path(tmp) / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", ".", *files], cwd=tmp, check=True)
        return subprocess.run(["java", "-cp", ".", "com.yourname.radaraddon.fleet.MagazineProbe"], cwd=tmp).returncode


if __name__ == "__main__":
    sys.exit(main())
