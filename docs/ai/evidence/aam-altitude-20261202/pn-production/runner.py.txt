"""Offline AAM envelope sensitivity probe; not Minecraft/VS or seeker/EW validation.
Compiles actual profiles, flight kernel, PN, interception and recovery formulas.
The lifecycle/observation adapter is intentionally explicit in manifest.json.
"""
import argparse, ast, hashlib, importlib.util, json, os, re, shutil, subprocess, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"

def method(source, signature):
    start = source.index(signature)
    brace = source.index("{", start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--quick", action="store_true")
    ap.add_argument("--target-accel", type=float, default=0.0, help="diagnostic horizontal 90-degree break acceleration in m/s^2 at <=4 s closing time")
    ap.add_argument("--law", choices=["PROPORTIONAL","APN","PURSUIT"], default="PROPORTIONAL")
    ap.add_argument("--guidance", choices=["production","every-tick"], default="production")
    ap.add_argument("--air-retention", type=float, default=0.99)
    ap.add_argument("--max-range", type=int, default=24000)
    ap.add_argument("--range-step", type=int, default=0)
    args = ap.parse_args()
    if not (0.9 <= args.air_retention <= 1.0) or not (1000 <= args.max_range <= 100000) or args.range_step < 0 or not (0 <= args.target_accel <= 200):
        ap.error("invalid retention or grid bounds")
    args.out.mkdir(parents=True, exist_ok=True)
    spec = importlib.util.spec_from_file_location("fleet_probe_support", ROOT/"tools/ai/test_fleet_flight.py")
    support = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(support)
    names = list(dict.fromkeys(support.names + [
        "MissileFlightProfiles.java", "combat/CombatRangeConfig.java",
        "combat/MunitionFlightBudget.java", "guidance/aam/AamKind.java",
        "flight/MissileFlightScale.java", "guidance/AgmFamily.java", "guidance/MissileSeekerRuntime.java", "guidance/SeekerPhase.java", "GuidanceMode.java"]))
    stubs = dict(support.STUBS)
    limiter=(SRC/"guidance/SeekerGLimit.java").read_text(encoding="utf8")
    ai_const=re.search(r"public static final double AI_G_MUL\\s*=\\s*[^;]+;",limiter)
    stubs["com/yourname/radaraddon/guidance/SeekerGLimit.java"]="package com.yourname.radaraddon.guidance; import net.minecraft.world.phys.Vec3; public final class SeekerGLimit {"+re.search(r"public static final double AI_G_MUL\s*=\s*[^;]+;",limiter).group()+method(limiter,"public static ProportionalNavCmd clamp(")+"}"
    stubs["net/minecraft/nbt/CompoundTag.java"] = """
package net.minecraft.nbt;
public class CompoundTag {
 private final java.util.Map<String,Object> data=new java.util.HashMap<>();
 public boolean contains(String k){return data.containsKey(k);}
 public void remove(String k){data.remove(k);}
 public String getString(String k){return (String)data.getOrDefault(k,"");}
 public boolean getBoolean(String k){return (Boolean)data.getOrDefault(k,false);}
 public double getDouble(String k){return ((Number)data.getOrDefault(k,0.0)).doubleValue();}
 public int getInt(String k){return ((Number)data.getOrDefault(k,0)).intValue();}
 public void putString(String k,String v){data.put(k,v);}
 public void putBoolean(String k,boolean v){data.put(k,v);}
 public void putDouble(String k,double v){data.put(k,v);}
 public void putInt(String k,int v){data.put(k,v);}
 public short getShort(String k){return ((Number)data.getOrDefault(k,0)).shortValue();}
 public void putShort(String k,short v){data.put(k,v);}
}"""
    stubs["net/minecraft/world/entity/Entity.java"] = """
package net.minecraft.world.entity;
import net.minecraft.world.phys.Vec3;
public class Entity {
 public int tickCount;
 public Vec3 p=Vec3.ZERO,v=Vec3.ZERO;
 private final net.minecraft.nbt.CompoundTag n=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return n;}
 public double getX(){return p.x;} public double getY(){return p.y;} public double getZ(){return p.z;}
 public Vec3 position(){return p;} public Vec3 getDeltaMovement(){return v;}
}"""
    mgs=(SRC/"MissileGuidanceSystem.java").read_text(encoding="utf8")
    lead=re.search(r"private static final double LEAD_MAX_SECONDS\s*=\s*[^;]+;",mgs).group()
    intercept="package com.yourname.radaraddon.flight; import net.minecraft.world.phys.Vec3; public class InterceptProbe {"+lead+method(mgs,"public static Vec3 computeInterceptPoint(")+"}"
    burnout=(SRC/"munition/MissileBurnout.java").read_text(encoding="utf8")
    constants=[]
    for key in ["NBT_CAP","NBT_COAST_Y","NBT_COAST","AGILITY_DECAY_TICKS","FALL_G","WATER_TURN"]:
        constants.append(re.search(r"(?:public )?static final (?:double|String|int) "+key+r"\s*=\s*[^;]+;",burnout).group())
    coast="""package com.yourname.radaraddon.flight;
import net.minecraft.world.entity.Entity; import net.minecraft.nbt.CompoundTag;
public class BurnoutProbe {
 static void tick(Entity e){} static boolean drowned(Entity e){return false;}
 static boolean submerged(Entity e){return false;} static boolean inWetAscent(Entity e){return false;}
 static boolean applies(Entity e){return true;}
 static boolean engineOn(Entity e){return e.getPersistentData().getBoolean("powered");}
 static int coastTicks(Entity e){return e.getPersistentData().getInt(NBT_COAST);}
 static double worldY(Entity e){return e.getY();}
 static double coastDrag(Entity e){return FlightKernelWork.effectiveDrag(e.getY(),e.getPersistentData().getDouble("coastDrag"));}
 """+"\n".join(constants)+method(burnout,"public static double coastSpeedCap(")+method(burnout,"public static double turnScale(")+"}"
    dependencies={n:hashlib.sha256((SRC/n).read_bytes()).hexdigest() for n in names}
    for n in ["MissileGuidanceSystem.java","munition/MissileBurnout.java","flight/FlightPublisher.java","fleet/FleetRadarGuidance.java","guidance/SeekerGLimit.java"]:
        dependencies[n]=hashlib.sha256((SRC/n).read_bytes()).hexdigest()
    with tempfile.TemporaryDirectory(prefix="aam-altitude-") as folder:
        tmp=Path(folder)
        files=[SRC/n for n in names]
        for name,source in stubs.items():
            f=tmp/name; f.parent.mkdir(parents=True,exist_ok=True); f.write_text(source,encoding="utf8"); files.append(f)
        for name,source in [("InterceptProbe.java",intercept),("BurnoutProbe.java",coast)]:
            f=tmp/name; f.write_text(source,encoding="utf8"); files.append(f)
        harness=ROOT/"tools/ai/aam_altitude/AltitudeEnvelopeProbe.java"
        files.append(harness)
        javac=shutil.which("javac"); java=shutil.which("java")
        if not javac or not java: raise RuntimeError("JDK17+ required")
        subprocess.run([javac,"-encoding","UTF-8","-d",str(tmp),*map(str,files)],check=True)
        with (args.out/"cases.csv").open("w",encoding="utf8",newline="") as output:
            subprocess.run([java,"-Xmx768m",f"-Dprobe.law={args.law}",f"-Dprobe.targetAccel={args.target_accel}",f"-Dprobe.guidance={args.guidance}",f"-Dprobe.airRetention={args.air_retention}",f"-Dprobe.maxRange={args.max_range}",f"-Dprobe.rangeStep={args.range_step}","-cp",str(tmp),"com.yourname.radaraddon.flight.AltitudeEnvelopeProbe", "quick" if args.quick else "full"],stdout=output,check=True)
    manifest={
      "type":"offline production-kernel sensitivity probe; NOT live-game effective range or hit probability",
      "git_head":subprocess.check_output(["git","rev-parse","HEAD"],cwd=ROOT,text=True).strip(),
      "sources":dependencies,"harness_sha256":hashlib.sha256(harness.read_bytes()).hexdigest(),
      "runner_sha256":hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
      "assumptions":["20 TPS; clear air; target perfectly observed every tick; no terrain/VS/chunk/network/seeker/EW",
        f"target break acceleration={args.target_accel} m/s^2; horizontal 90-degree break initiated at closing-time <=4 s, diagnostic scenario not measured aircraft capability",
        "horizontal launch at carrier speed + 1.17 blocks/tick; powered flight starts immediately; carrier speed stack retained",
        "production profiles and WORLD_DEFAULT speed/acceleration; actual save not read",
        f"generic FAR uses production {args.law}+interception hint+SeekerGLimit.clamp; named rounds use FleetAimCommand+interception",
        f"one entity air-drag application ({args.air_retention}) per tick; values other than .99 are diagnostic only; external gravity 0.05 blocks/tick squared when coasting",
        "one burnout drag application per coast tick; exact extracted production coast-cap and turnScale functions",
        f"3 m swept relative-motion geometric contact, not warhead damage or probability; guidance={args.guidance}",
        "production schedule calls MissileSeekerRuntime; named rounds retain command on skipped updates, generic FAR holds velocity",
        "range cap checked with production MunitionFlightBudget; uncapped mode is diagnostic only, 120-second bounded horizon",
        "no initial loft or optimized trajectory; no acquisition delays; range/energy extrema require live-route cross-check"],
      "mode":"quick" if args.quick else "full", "guidance_schedule":args.guidance, "guidance_law":args.law, "target_break_acceleration_mps2":args.target_accel, "air_retention":args.air_retention,
      "grid_max_horizontal_m":args.max_range,"range_step_override_m":args.range_step,
      "sensitivity_only": args.air_retention != 0.99}
    (args.out/"manifest.json").write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+"\n",encoding="utf8")
    import csv
    rows=list(csv.DictReader((args.out/"cases.csv").open(encoding="utf8")))
    groups={}
    for r in rows:
        key=tuple(r[k] for k in ["weapon","height_m","target_height_m","carrier_mps","target_mps","aspect","cap_mode"])
        g=groups.setdefault(key,{"count":0,"contacts":0,"max_contact_horizontal_m":None,"failures":{},"contact_horizontal_samples_m":[],"max_tested_horizontal_m":0})
        g["count"]+=1
        g["max_tested_horizontal_m"]=max(g["max_tested_horizontal_m"],float(r["initial_horizontal_m"]))
        if r["result"]=="CONTACT":
            g["contacts"]+=1
            d=float(r["initial_horizontal_m"])
            g["contact_horizontal_samples_m"].append(d)
            if g["max_contact_horizontal_m"] is None or d>g["max_contact_horizontal_m"]:
                g["max_contact_horizontal_m"]=d
                g["at_max"]={k:float(r[k]) for k in ["time_s","speed_mps","available_accel_mps2","miss_m"]}
        else:g["failures"][r["result"]]=g["failures"].get(r["result"],0)+1
    for g in groups.values():
        g["upper_grid_still_contacts"] = g["max_contact_horizontal_m"] == g["max_tested_horizontal_m"]
    summary=[dict(zip(["weapon","height_m","target_height_m","carrier_mps","target_mps","aspect","cap_mode"],k),**v) for k,v in groups.items()]
    (args.out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2)+"\n",encoding="utf8")
    import gzip
    raw=(args.out/"cases.csv").read_bytes()
    (args.out/"cases.csv.gz").write_bytes(gzip.compress(raw,mtime=0))
    (args.out/"runner.py.txt").write_bytes(Path(__file__).read_bytes())
    (args.out/"harness.java.txt").write_bytes(harness.read_bytes())
    print(json.dumps({"cases":len(rows),"groups":len(groups),"contacts":sum(r["result"]=="CONTACT" for r in rows),"output":str(args.out)},ensure_ascii=False))
if __name__=="__main__":main()
