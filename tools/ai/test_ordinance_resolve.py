"""Real OrdinanceAssembly against NBT doubles. Quota is present and must stay unread."""
import subprocess
import tempfile
from pathlib import Path
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
STUBS = {
    "net/minecraft/nbt/CompoundTag.java": r'''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
 private final Map<String,Object> values=new HashMap<>();
 public void putInt(String k,int v){values.put(k,v);} public void putDouble(String k,double v){values.put(k,v);}
 public void putFloat(String k,float v){values.put(k,v);} public void put(String k,CompoundTag v){values.put(k,v);}
 public void putByteArray(String k,byte[] v){values.put(k,v.clone());}
 public int getInt(String k){return values.get(k) instanceof Number n?n.intValue():0;}
 public double getDouble(String k){return values.get(k) instanceof Number n?n.doubleValue():0;}
 public byte[] getByteArray(String k){return values.get(k) instanceof byte[] b?b.clone():new byte[0];}
 public boolean contains(String k){return values.containsKey(k);}
 public CompoundTag getCompound(String k){return values.get(k) instanceof CompoundTag c?c:new CompoundTag();}
}''',
    "com/yourname/radaraddon/ordnance/OrdinanceKind.java": r'''package com.yourname.radaraddon.ordnance;
public enum OrdinanceKind { MOTOR,CHARGE,CORE,NOSE,NOSE_AP,NOSE_GAS,NOSE_NUKE,NOSE_CLUSTER,NOSE_NAPALM,GUIDE_SARH,GUIDE_ARH,GUIDE_LASER,ECM,FILLER }
''',
    "com/yourname/radaraddon/ordnance/OrdinanceBuild.java": r'''package com.yourname.radaraddon.ordnance;
public final class OrdinanceBuild { public static final float DEFAULT_ACCEL=1.0F; private OrdinanceBuild(){} }
''',
    "com/yourname/radaraddon/ordnance/OrdinanceBallisticFlight.java": r'''package com.yourname.radaraddon.ordnance;
public final class OrdinanceBallisticFlight {
 public static final String NBT_FUEL="ord_fuel", NBT_FUEL_LEFT="ord_fuel_l", NBT_FUEL_Q="ord_fuel_q", NBT_MID="ord_mid", NBT_TERM="ord_term";
 public static int airborneSafeTicks(net.minecraft.world.entity.Entity e){return 0;}
 private OrdinanceBallisticFlight(){}
}''',
    "net/minecraft/world/entity/Entity.java": r'''package net.minecraft.world.entity;
public class Entity {
 public int tickCount;
 public Entity(net.minecraft.world.level.Level level){}
 public net.minecraft.nbt.CompoundTag saveWithoutId(net.minecraft.nbt.CompoundTag tag){return tag;}
}
''',
    "com/yourname/radaraddon/ordnance/OrdinanceMissileEntity.java": r'''package com.yourname.radaraddon.ordnance;
public class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity {
 public OrdinanceMissileEntity(net.minecraft.world.level.Level level){super(level);}
}
''',
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
}
HARNESS = r'''
import com.yourname.radaraddon.ordnance.*;
import com.yourname.radaraddon.flight.MunitionProfile;
import net.minecraft.nbt.CompoundTag;
public class ResolveHarness {
 static int checks;
 static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); checks++; }
 static boolean bad(Runnable task) { try { task.run(); return false; } catch (IllegalArgumentException ex) { return true; } }
 static CompoundTag body(byte... codes) { CompoundTag tag=new CompoundTag(); tag.putByteArray("ord_layout", codes); return tag; }
 public static void main(String[] args) {
  CompoundTag he=body((byte)0,(byte)1,(byte)3); he.putInt("ord_fuel_l",1000); he.putFloat("ord_mid",2f); he.putFloat("ord_term",1f);
  MunitionProfile built=OrdinanceAssembly.resolve(he);
  check(Math.abs(built.initialFuelMassKg-1)<1e-9, "left fuel is the load");
  check(Math.abs(built.stageThrustNewtons(0)-(86*80))<1e-6, "float mid accel is read as a number");
  CompoundTag nested=body((byte)0,(byte)1,(byte)4); CompoundTag data=new CompoundTag(); data.putInt("ord_fuel",2500); nested.put("ForgeData", data);
  check(Math.abs(OrdinanceAssembly.resolve(nested).initialFuelMassKg-2.5)<1e-9, "ForgeData fuel is actual fuel");
  check(Math.abs(OrdinanceAssembly.resolve(nested).dryMassKg-100)<1e-9, "AP dry mass motor+tank+nose");
  CompoundTag quota=body((byte)0,(byte)1,(byte)3); quota.putInt("ord_fuel_q",10000);
  check(bad(() -> OrdinanceAssembly.resolve(quota)), "tank quota is not fuel and does not unlock a motor");
  CompoundTag empty=body((byte)0,(byte)1,(byte)3); empty.putInt("ord_fuel_l",0);
  check(OrdinanceAssembly.resolve(empty).stageCount()==0, "explicit zero fuel is unpowered takeover");
  check(bad(() -> OrdinanceAssembly.resolve(body((byte)0,(byte)2,(byte)3))), "core stays on the old path");
  check(bad(() -> OrdinanceAssembly.resolve(body((byte)0,(byte)1,(byte)6))), "nuke nose stays on the old path");
  check(bad(() -> OrdinanceAssembly.resolve(body((byte)0,(byte)1,(byte)99))), "unknown code is rejected");
  check(bad(() -> OrdinanceAssembly.resolve(body((byte)3,(byte)4))), "two noses rejected");
  check(bad(() -> OrdinanceAssembly.resolve(new CompoundTag())), "missing layout rejected");
  check(!OrdinanceAssembly.armorPiercing(new byte[]{0,1,3}) && OrdinanceAssembly.armorPiercing(new byte[]{0,1,4}), "only the AP nose selects penetration");
  System.out.println("PASS "+checks+" ordinance resolve assertions");
 }
}
'''

def main():
    names = ["ordnance/OrdinanceAssembly.java", "ordnance/OrdinanceModuleMap.java", "seal/SealLoad.java"]
    for name in ("FlightSample", "FlightWrite", "FlightKernelWork", "FlightKernel", "FlightSeal",
                 "MunitionProfile", "MunitionState", "FlightCommand", "FlightGuidance",
                 "ControlSurfaceProfile", "FlightMassCenters", "FlightAssemblyInput",
                 "FlightAssemblyModule", "FlightAssemblyEngine", "EnvironmentSnapshot",
                 "FlightStepResult", "FlightScratch"):
        names.append(f"flight/{name}.java")
    names += [str(p.relative_to(ROOT)).replace("\\", "/") for p in (ROOT / "flight/prediction").glob("*.java")]
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="ordinance-resolve-") as folder:
        work = Path(folder)
        for name, body in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
        (work / "ResolveHarness.java").write_text(HARNESS, encoding="utf-8")
        sources = [str(ROOT / name) for name in names] + [str(p) for p in work.rglob("*.java")]
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out")] + sources, check=True)
        subprocess.run([java, "-cp", str(work / "out"), "ResolveHarness"], check=True)

if __name__ == "__main__":
    main()
