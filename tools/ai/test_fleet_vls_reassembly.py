"""VLS collision after a ship is stored and deployed again (user 10-21: "垂发单元在重新加载以后（例如入库）碰撞箱会消失").

Fault: VS assembly / yard deploy moves blocks one by one with moving=false; the launcher root's onRemove ran
FleetStructure.clear, which removed every collision cell not yet moved, so the rebuilt ship had the model and only
the root cell's collision. Saves already broken kept structured=true, so nothing refilled them.
Source contracts (no game here). Run: python tools/ai/test_fleet_vls_reassembly.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
F = ROOT / "src/main/java/com/yourname/radaraddon/fleet"
ST = (F / "FleetStructure.java").read_text(encoding="utf-8")
BL = (F / "FleetLauncherBlock.java").read_text(encoding="utf-8")
BE = (F / "FleetLauncherBlockEntity.java").read_text(encoding="utf-8")
PART = (F / "FleetPartBlock.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


clear = ST.split("public static void clear(Level level,BlockPos root,BlockState old){")[1].split("\n }\n")[0]
check("removeBlock" not in clear and "level.scheduleTick(p,FleetRegistry.PART.get(),1)" in clear,
      "root removal only schedules the cells' own check (no removal mid-assembly)")
tick = PART.split("public void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){")[1].split("\n }\n")[0]
check("if(!(l.getBlockState(part.root()).getBlock() instanceof FleetLauncherBlock))l.removeBlock(p,false);" in tick,
      "a cell whose root is really gone still goes, one tick later")
check("FleetStructure.clear(l,p,s)" in BL, "the root still triggers it on a real break")
chk = ST.split("public static void check(Level level,BlockPos root,BlockState state){")[1].split("\n }\n")[0]
check("if(be.repairOnCheck){be.repairOnCheck=false;if(missing(level,root,state)&&fill(level,root,state,null))return;}" in chk,
      "load-time check refills lost cells (old saves)")
check(chk.index("repairOnCheck") < chk.index("level.destroyBlock(root,true)"), "before the break-one-break-all rule")
check("repairOnCheck=true;level.scheduleTick(worldPosition" in BE and "public boolean repairOnCheck;" in BE
      and "repairOnCheck" not in BE.split("protected void saveAdditional")[1].split("\n")[0], "set on load, never saved")
check("if((!be.structured||FleetStructure.missing(l,p,s))&&!FleetStructure.fill(l,p,s,player)){" in BL, "right-click also repairs")
miss = ST.split("public static boolean missing(Level level,BlockPos root,BlockState state){")[1].split("\n }\n")[0]
check("level.hasChunkAt(p)&&!owns(level,p,root)" in miss, "missing = loaded and not this root's (never loads chunks)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} fleet_vls_reassembly {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
