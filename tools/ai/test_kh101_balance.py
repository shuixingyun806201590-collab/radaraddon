"""Run the production destruction job against identical Minecraft wall and ship fixtures."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
from test_weapon_destruction import ROOT, STUBS, tool

PACKAGE = "com.yourname.radaraddon.destruction"
HARNESS = """package com.yourname.radaraddon.destruction;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity;

public class Kh101BalanceCheck {
    static int run(float power, boolean ship) {
        ServerLevel level = new ServerLevel();
        Vec3 impact = new Vec3(-.25,.5,.5);
        Vec3 normal = new Vec3(1,0,0);
        var request = new DestructionRequest(new UUID(9,1),new UUID(5,5),null,17,impact,normal,
                WarheadDestructionProfile.he(power),normal);
        var job = new DestructionJob(request,0);
        Vec3 origin = ship ? new Vec3(1000.5,60.5,999.75) : impact;
        var frame = ship ? new DestructionDomain(7,"test:world",origin,
                new Vec3(0,0,1),new Vec3(0,1,0),new Vec3(-1,0,0),
                new AABB(985,45,990,1016,76,1016)) : DestructionDomain.terrain(level,impact);
        job.domains.add(frame);
        job.armAbsolute(DestructionMath.absoluteRadius(power));
        var world = new WeaponDestructionService();
        world.world = new HashMap<>();
        for (int x=0;x<4;x++) for (int y=-9;y<=9;y++) for (int z=-9;z<=9;z++) {
            BlockPos p = ship ? new BlockPos(1000-z,60+y,1000+x) : new BlockPos(x,y,z);
            world.world.put(p.asLong(),new double[]{6,40,0,0});
        }
        for (int i=0;!job.step(world,level);i++)
            if(i>3000000) throw new AssertionError("job stalled");
        if (world.absolute.isEmpty() || world.absolute.stream().anyMatch(k->k.shipId()!=(ship?7:0)))
            throw new AssertionError("incorrect block domain");
        return world.absolute.size();
    }
    public static void main(String[] args) {
        for (boolean ship : new boolean[]{false,true}) {
            int ordinary = run(20,ship), kh = run(Kh101CruisemissileEntity.HE_POWER,ship);
            if (kh<=ordinary) throw new AssertionError("expected stronger KH-101");
            System.out.println((ship?"rotated ship":"wall")+" absolute-zone blocks: "+ordinary+" -> "+kh);
        }
    }
}
"""


def main():
    classes = ROOT/"build/classes/java/main"
    assert (classes/"com/yourname/radaraddon/bread/entity/Kh101CruisemissileEntity.class").is_file(), "run compileJava first"
    assets = ROOT/"src/main/resources/assets/radaraddon"
    states = json.loads((assets/"blockstates/cruisemissilerack.json").read_text())["variants"]
    for facing in ["north","east","south","west"]:
        for value, block in [("false","cruisemissilerack"),("true","kh101_rack")]:
            assert states[f"facing={facing},kh101={value}"]["model"]=="radaraddon:block/"+block
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        for name, source in STUBS.items():
            p = root/name
            p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text(source,encoding="utf8")
        (root/"Kh101BalanceCheck.java").write_text(HARNESS,encoding="utf8")
        pkg = Path(*PACKAGE.split("."))
        for name in ("DamageCellRef DestructionCell DestructionDomain DestructionMath DestructionRayHit "
                     "DestructionRequest DestructionSchedule DestructionTrace WarheadDestructionProfile DestructionJob "
                     "DestructionCellIndex ImpactGeometry BackfaceMath BackfaceFxPayload ImpactFace ImpactSnapshot "
                     "ImpactSnapshotStore ImpactIncident RuntimeImpactFreeze").split():
            source = ROOT/"src/main/java"/pkg/(name+".java")
            (root/pkg/source.name).write_bytes(source.read_bytes())
        out = root/"out"
        paths = [str(p) for p in root.rglob("*.java")]
        subprocess.run([tool("javac"),"-encoding","UTF-8","-cp",str(classes),"-d",str(out),*paths],check=True)
        subprocess.run([tool("java"),"-Xmx512m","-cp",str(out)+os.pathsep+str(classes),PACKAGE+".Kh101BalanceCheck"],check=True)


if __name__=="__main__":
    main()
