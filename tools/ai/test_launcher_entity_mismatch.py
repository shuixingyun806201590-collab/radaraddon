"""Player crash 10-25 18:48 (KH38 fired from the EO pod, then the server died every tick):

    ClassCastException: MissilerackBlock cannot be cast to FleetLauncherBlock
      at FleetLauncherBlockEntity.kind <- MunitionLoad.samAt <- denyReason <- LaserTargetingPodBlockEntity.eoFireReady

A fleet launcher's NBT was carried onto a bread rack on a contraption; BlockEntity.loadStatic takes the type from the NBT id, so the
rack got a FleetLauncherBlockEntity and the pod's per-tick rack check cast it.

1. Runs the real ContraptionBlockEntitySwap (fit / sync) against small stubs: a launcher NBT under a rack block builds the rack's own
   entity (ForgeData kept), a matching NBT is kept, a block without an entity drops it. With --old it runs the pre-fix file from git
   and shows the bad entity being built.
2. Source contracts: samAt / kind / advance / reconcile / the renderer refuse a launcher entity left under another block; the
   contraption rack paths fit the NBT before setBlock; blockEntityAt rebuilds a mismatched entity.
Run: python tools/ai/test_launcher_entity_mismatch.py [--old]
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


STUBS = {
    "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core; public final class BlockPos { final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public boolean equals(Object o){return o instanceof BlockPos b&&b.x==x&&b.y==y&&b.z==z;} public int hashCode(){return (x*31+y)*31+z;} }""",
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt; import java.util.*;
public class CompoundTag { final Map<String,Object> m=new HashMap<>();
 public CompoundTag copy(){CompoundTag c=new CompoundTag();m.forEach((k,v)->c.m.put(k,v instanceof CompoundTag t?t.copy():v));return c;}
 public boolean contains(String k){return m.containsKey(k);} public CompoundTag getCompound(String k){return m.get(k) instanceof CompoundTag t?t:new CompoundTag();}
 public void put(String k,CompoundTag v){m.put(k,v);} public void putString(String k,String v){m.put(k,v);} public String getString(String k){return m.get(k) instanceof String s?s:"";} }""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level; public class Level { public boolean client; public boolean isClientSide(){return client;} }""",
    "net/minecraft/world/level/block/Block.java": """package net.minecraft.world.level.block; public class Block { public final String name; public Block(String n){name=n;} }""",
    "net/minecraft/world/level/block/EntityBlock.java": """package net.minecraft.world.level.block; import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity; import net.minecraft.world.level.block.state.BlockState;
public interface EntityBlock { BlockEntity newBlockEntity(BlockPos p,BlockState s); }""",
    "net/minecraft/world/level/block/state/BlockState.java": """package net.minecraft.world.level.block.state; import net.minecraft.world.level.block.Block;
public final class BlockState { final Block b; public BlockState(Block b){this.b=b;} public Block getBlock(){return b;} }""",
    "net/minecraft/world/level/block/entity/BlockEntityType.java": """package net.minecraft.world.level.block.entity; import java.util.*; import net.minecraft.world.level.block.Block; import net.minecraft.world.level.block.state.BlockState;
public final class BlockEntityType { public static final Map<String,BlockEntityType> REG=new HashMap<>(); public final String id; final Set<Block> valid;
 public BlockEntityType(String id,Block... v){this.id=id;valid=new HashSet<>(Arrays.asList(v));REG.put(id,this);}
 public boolean isValid(BlockState s){return valid.contains(s.getBlock());} }""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": """package net.minecraft.world.level.block.entity; import net.minecraft.core.BlockPos; import net.minecraft.nbt.CompoundTag; import net.minecraft.world.level.Level; import net.minecraft.world.level.block.state.BlockState;
public class BlockEntity { final BlockEntityType type; BlockState state; public CompoundTag forge=new CompoundTag(); public Level level;
 public BlockEntity(BlockEntityType t,BlockPos p,BlockState s){type=t;state=s;}
 public BlockEntityType getType(){return type;} public BlockState getBlockState(){return state;} public void setBlockState(BlockState s){state=s;} public void setLevel(Level l){level=l;}
 public CompoundTag saveWithFullMetadata(){CompoundTag t=new CompoundTag();t.putString("id",type.id);if(forge.contains("k"))t.put("ForgeData",forge.copy());return t;}
 /** vanilla: the type comes from the NBT id, whatever the block is */
 public static BlockEntity loadStatic(BlockPos p,BlockState s,CompoundTag t){BlockEntityType ty=BlockEntityType.REG.get(t.getString("id"));if(ty==null)return null;BlockEntity be=new BlockEntity(ty,p,s);if(t.contains("ForgeData"))be.forge=t.getCompound("ForgeData").copy();return be;} }""",
    "com/simibubi/create/content/contraptions/Contraption.java": """package com.simibubi.create.content.contraptions; import java.util.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity;
public class Contraption { public Map<BlockPos,BlockEntity> presentBlockEntities=new HashMap<>(); public List<BlockEntity> specialRenderedBlockEntities=new ArrayList<>(), maybeInstancedBlockEntities=new ArrayList<>(); }""",
    "com/yourname/radaraddon/contraption/SwapProbe.java": """package com.yourname.radaraddon.contraption;
import net.minecraft.core.BlockPos; import net.minecraft.nbt.CompoundTag; import net.minecraft.world.level.Level; import net.minecraft.world.level.block.*; import net.minecraft.world.level.block.entity.*; import net.minecraft.world.level.block.state.BlockState;
import com.simibubi.create.content.contraptions.Contraption;
public class SwapProbe {
 static final class EB extends Block implements EntityBlock { final String t; EB(String n,String t){super(n);this.t=t;} public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new BlockEntity(BlockEntityType.REG.get(t),p,s);} }
 public static void main(String[] a){
  EB launcher=new EB("kh38mt_rack","fleet_launcher"), rack=new EB("laser_guided_missile_rack","missilerack"), empty=new EB("rack","rack");
  Block plain=new Block("air");
  new BlockEntityType("fleet_launcher",launcher); new BlockEntityType("missilerack",rack); new BlockEntityType("rack",empty);
  BlockPos p=new BlockPos(1,2,3); Level l=new Level(); Contraption c=new Contraption();
  BlockEntity fleet=new BlockEntity(BlockEntityType.REG.get("fleet_launcher"),p,new BlockState(launcher)); CompoundTag fd=new CompoundTag(); fd.putString("k","NavalLoader"); fleet.forge=fd;
  CompoundTag fleetNbt=fleet.saveWithFullMetadata();
  // the crash path: a laser missile loaded into the rack whose structure info still carried the launcher's NBT
  c.presentBlockEntities.put(p,new BlockEntity(BlockEntityType.REG.get("rack"),p,new BlockState(empty)));
  BlockState missile=new BlockState(rack);
  ContraptionBlockEntitySwap.sync(c,l,p,missile,fleetNbt);
  BlockEntity got=c.presentBlockEntities.get(p);
  System.out.println("TYPE "+(got==null?"none":got.getType().id)+" VALID "+(got!=null&&got.getType().isValid(missile))+" FORGE "+(got==null?"":got.forge.getString("k")));
 } }""",
}


def run(swap_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in STUBS.items():
            f = t / "src" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        f = t / "src/com/yourname/radaraddon/contraption/ContraptionBlockEntitySwap.java"
        f.write_text(swap_src, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out")] + [str(x) for x in (t / "src").rglob("*.java")], capture_output=True, text=True)
        if r.returncode:
            return "COMPILE " + r.stderr[-800:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.contraption.SwapProbe"], capture_output=True, text=True)
        return (r.stdout + r.stderr).strip()


swap = SRC / "contraption/ContraptionBlockEntitySwap.java"
if "--old" in sys.argv:
    old = subprocess.run(["git", "show", "a8cf7bd6:src/main/java/com/yourname/radaraddon/contraption/ContraptionBlockEntitySwap.java"], cwd=ROOT, capture_output=True, text=True).stdout
    out = run(old)
    print("old code:", out)
    check(out is not None and "TYPE missilerack VALID true" in out, "old code: a laser missile loaded over launcher NBT gets the rack's own entity")
else:
    out = run(swap.read_text(encoding="utf-8"))
    print("probe:", out)
    if out is not None:
        check("TYPE missilerack VALID true FORGE NavalLoader" in out, "launcher NBT under a laser rack builds the rack's entity (ForgeData kept), not a launcher entity")

    s = swap.read_text(encoding="utf-8")
    check("public static CompoundTag fit(" in s and "probe.getType().isValid(state)" in s, "fit() keeps only NBT that loads as a valid entity for the block")
    be = (SRC / "fleet/FleetLauncherBlockEntity.java").read_text(encoding="utf-8")
    check("public boolean intact(){return getBlockState().getBlock() instanceof FleetLauncherBlock;}" in be, "intact(): the block is really a launcher")
    check("((FleetLauncherBlock)getBlockState().getBlock()).kind" not in be and "return lastKind;" in be, "kind() never casts (last launcher kind for a stray entity)")
    check("||!intact()||!busy()" in be and "private void reconcile(){\n  if(!intact())return;" in be, "advance / reconcile do nothing on a stray entity")
    ml = (SRC / "munition/MunitionLoad.java").read_text(encoding="utf-8")
    check("sam.intact()&&sam.kind().sam()" in ml, "samAt (the crash frame) skips a stray launcher entity")
    rend = (SRC / "fleet/client/FleetLauncherRenderer.java").read_text(encoding="utf-8")
    check("if(!be.intact())return;" in rend, "renderer skips a stray launcher entity")
    cra = (SRC / "bread/cannon/ContraptionRackAccess.java").read_text(encoding="utf-8")
    check("!be.getType().isValid(hit.info().state()) && !level.isClientSide" in cra, "blockEntityAt rebuilds a mismatched contraption entity (heals saves already hit)")
    check(cra.count("ContraptionBlockEntitySwap.fit(") >= 3, "rack load / fire / heal fit the NBT before setBlock")

print(("PASS" if FAIL == 0 else "FAIL") + f" launcher_entity_mismatch {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
