"""PL-008 D3a regression (TK-007 section 9): SearchRadarBlockEntity -> RadarSetState extraction.

Compiles the real RadarSetState / RadarSetAntennaCmd / RadarSetEmit / ScanDataPacket / SensorFieldWire / sensor
package against recording MC stand-ins and compares the output with tools/ai/golden/radar_set_state.json:
  legacy NBT keys/types/values/order, legacy load semantics, new RadarSet keys round trip, power state machine,
  TWS half angle default, antenna command order, ScanDataPacket write sequence (new path == old emitScan path).
The golden's legacy key sequence is cross-checked against the baseline SearchRadarBlockEntity.saveAdditional
(git show <baseline>) when that commit is reachable.

Run:  python tools/ai/test_radar_set_state.py [--root <repo>] [--mutate M1..M7|all] [--record] [--diff]
On code before D3a it fails (RadarSetState / RadarSetEmit do not exist).
"""
import argparse
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
HARNESS = HERE / "radar_set" / "RadarSetStateCheck.java"
GOLDEN = HERE / "golden" / "radar_set_state.json"
BASELINE = "8ff6eba5"
PKG = "com/yourname/radaraddon"
REAL = [
    "radar/RadarSetState.java", "radar/RadarSetAntennaCmd.java", "radar/RadarSetEmit.java",
    "network/ScanDataPacket.java", "network/SensorFieldWire.java", "network/SensorFieldParsed.java",
    "RadarBand.java", "vs2/ShipScanResult.java", "combat/CombatRangeConfig.java", "seal/SealLoad.java",
]
# name: (file, old, new, section that must fail)
MUTATIONS = {
    "M1": ("radar/RadarSetState.java",
           'tag.putInt("warm_up_ticks", warmUpTicks);\n        tag.putBoolean("cooling_down", coolingDown);',
           'tag.putBoolean("cooling_down", coolingDown);\n        tag.putInt("warm_up_ticks", warmUpTicks);',
           "legacy_save"),
    "M2": ("radar/RadarSetEmit.java", "s.warmUpTicks, s.coolingDown, s.coolDownTicks",
           "s.coolDownTicks, s.coolingDown, s.warmUpTicks", "packet"),
    "M3": ("radar/RadarSetAntennaCmd.java", "if (owner) {", "if (false) {", "antenna"),
    "M4": ("radar/RadarSetState.java", "DEFAULT_SECTOR_HALF = 75.0f", "DEFAULT_SECTOR_HALF = 70.0f", "sector"),
    "M5": ("radar/RadarSetState.java", '        antennaExclusive = tag.getBoolean("ant_excl");',
           '        if (tag.contains("ant_excl")) antennaExclusive = tag.getBoolean("ant_excl");', "legacy_load"),
    "M6": ("radar/RadarSetState.java", "        if (wasOn) {", "        if (true) {", "power"),
    "M7": ("radar/RadarSetState.java", 'throw new IllegalArgumentException("No enum constant RadarMode." + mode);',
           "return false;", "legacy_load"),
}

STUBS = {
"net/minecraft/nbt/CompoundTag.java": r'''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
  private final LinkedHashMap<String,Object[]> m = new LinkedHashMap<>();
  private void p(String k, String t, Object v){ m.put(k, new Object[]{t, v}); }
  private Object g(String k, String t){ Object[] e = m.get(k); return e != null && e[0].equals(t) ? e[1] : null; }
  public void putInt(String k,int v){p(k,"int",v);}  public int getInt(String k){Object v=g(k,"int");return v==null?0:(Integer)v;}
  public void putLong(String k,long v){p(k,"long",v);}  public long getLong(String k){Object v=g(k,"long");return v==null?0L:(Long)v;}
  public void putFloat(String k,float v){p(k,"float",v);}  public float getFloat(String k){Object v=g(k,"float");return v==null?0f:(Float)v;}
  public void putBoolean(String k,boolean v){p(k,"byte",(byte)(v?1:0));}  public boolean getBoolean(String k){Object v=g(k,"byte");return v!=null&&(Byte)v!=0;}
  public void putString(String k,String v){if(v==null)throw new NullPointerException("Null string not allowed");p(k,"string",v);}
  public String getString(String k){Object v=g(k,"string");return v==null?"":(String)v;}
  public void put(String k,CompoundTag v){p(k,"compound",v);}  public CompoundTag getCompound(String k){Object v=g(k,"compound");return v==null?new CompoundTag():(CompoundTag)v;}
  public boolean contains(String k){return m.containsKey(k);}
  public String dump(){StringBuilder b=new StringBuilder("[");boolean f=true;
    for(Map.Entry<String,Object[]> e:m.entrySet()){if(!f)b.append(',');f=false;Object v=e.getValue()[1];
      String vs=v instanceof CompoundTag c?c.dump():v instanceof String s?"\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"":v instanceof Float x?"\""+x+"\"":String.valueOf(v);
      b.append("[\"").append(e.getKey()).append("\",\"").append(e.getValue()[0]).append("\",").append(vs).append(']');}
    return b.append(']').toString();}
}''',
"net/minecraft/core/BlockPos.java": r'''package net.minecraft.core;
public class BlockPos { private final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
  public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;} public BlockPos immutable(){return this;}
  public String toString(){return x+","+y+","+z;} }''',
"net/minecraft/world/phys/Vec3.java": r'''package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
  public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
  public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
  public double lengthSqr(){return x*x+y*y+z*z;}
  public double distanceTo(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return Math.sqrt(a*a+b*b+c*c);} }''',
"net/minecraft/network/FriendlyByteBuf.java": r'''package net.minecraft.network;
import java.util.*; import net.minecraft.core.BlockPos;
public class FriendlyByteBuf {
  private final List<Object[]> w; private int i;
  public FriendlyByteBuf(){w=new ArrayList<>();} public FriendlyByteBuf(FriendlyByteBuf src){w=new ArrayList<>(src.w);}
  private void a(String t,Object v){w.add(new Object[]{t,v});} private Object r(String t){Object[] e=w.get(i++);if(!e[0].equals(t))throw new IllegalStateException("read "+t+" got "+e[0]+" at "+(i-1));return e[1];}
  public void writeBlockPos(BlockPos p){a("pos",p.toString());} public BlockPos readBlockPos(){String[] s=((String)r("pos")).split(",");return new BlockPos(Integer.parseInt(s[0]),Integer.parseInt(s[1]),Integer.parseInt(s[2]));}
  public void writeDouble(double v){a("d",v);} public double readDouble(){return (Double)r("d");}
  public void writeFloat(float v){a("f",v);} public float readFloat(){return (Float)r("f");}
  public void writeInt(int v){a("i",v);} public int readInt(){return (Integer)r("i");}
  public void writeLong(long v){a("l",v);} public long readLong(){return (Long)r("l");}
  public void writeBoolean(boolean v){a("z",v);} public boolean readBoolean(){return (Boolean)r("z");}
  public void writeUtf(String v){a("s",v);} public String readUtf(){return (String)r("s");}
  public void writeVarInt(int v){a("v",v);} public int readVarInt(){return (Integer)r("v");}
  public void writeByte(int v){a("b",v & 0xFF);} public byte readByte(){return (byte)(int)(Integer)r("b");} public short readUnsignedByte(){return (short)(int)(Integer)r("b");}
  public String dump(){StringBuilder b=new StringBuilder("[");for(int k=0;k<w.size();k++){if(k>0)b.append(',');Object v=w.get(k)[1];
    b.append("\"").append(w.get(k)[0]).append(':').append(String.valueOf(v).replace("\\","\\\\").replace("\"","\\\"")).append("\"");}return b.append(']').toString();}
}''',
"net/minecraft/world/entity/Entity.java": "package net.minecraft.world.entity; public class Entity {}",
"com/yourname/radaraddon/guidance/aam/AamKind.java": r'''package com.yourname.radaraddon.guidance.aam;
public class AamKind { public static boolean isVlsSamName(String n){return false;} public static boolean isVlsClusterName(String n){return false;} }''',
"com/yourname/radaraddon/debug/TickOccupancyProbe.java": r'''package com.yourname.radaraddon.debug;
public class TickOccupancyProbe { public static void noteSensor(long ns, int q, String state){} }''',
"net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
"net/minecraft/server/level/ServerLevel.java": "package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {}",
"net/minecraft/server/level/ServerPlayer.java": "package net.minecraft.server.level; public class ServerPlayer {}",
"net/minecraftforge/network/NetworkEvent.java": r'''package net.minecraftforge.network;
public class NetworkEvent { public static class Context { public void enqueueWork(Runnable r){r.run();} public void setPacketHandled(boolean v){} } }''',
"org/jetbrains/annotations/Nullable.java": "package org.jetbrains.annotations; public @interface Nullable {}",
"com/yourname/radaraddon/network/RadarAddonNetwork.java": r'''package com.yourname.radaraddon.network;
public class RadarAddonNetwork { public static <T> void sendToNearbyPlayers(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p, T pkt){}
  public static <T> void sendToClient(net.minecraft.server.level.ServerPlayer p, T pkt){} }''',
"com/yourname/radaraddon/network/SafeClientDispatch.java": r'''package com.yourname.radaraddon.network;
public class SafeClientDispatch { public static void run(String m, Class<?> t, Object a){} }''',
# Only the nested enum is needed by ScanDataPacket; constants copied from production (SCAN, TWS).
"com/yourname/radaraddon/block/entity/SearchRadarBlockEntity.java": r'''package com.yourname.radaraddon.block.entity;
public class SearchRadarBlockEntity { public enum RadarMode { SCAN, TWS } }''',
}


def compile_and_run(src_root, mutate):
    work = Path(tempfile.mkdtemp(prefix="radar-set-"))
    try:
        srcs = []
        main = Path(src_root) / "src/main/java" / PKG
        for rel in REAL:
            p = main / rel
            if not p.is_file():
                print("FAIL missing production source", rel)
                return None
            dst = work / "src" / PKG / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(p, dst)
            srcs.append(dst)
        for p in sorted((main / "sensor").glob("*.java")):
            dst = work / "src" / PKG / "sensor" / p.name
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(p, dst)
            srcs.append(dst)
        for rel, body in STUBS.items():
            dst = work / "src" / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_text(body, encoding="utf-8")
            srcs.append(dst)
        if mutate:
            rel, old, new, _ = MUTATIONS[mutate]
            p = work / "src" / PKG / rel
            text = p.read_text(encoding="utf-8")
            if text.count(old) != 1:
                print("FAIL mutation did not apply", mutate, text.count(old))
                return None
            p.write_text(text.replace(old, new), encoding="utf-8")
        srcs.append(HARNESS)
        out = work / "classes"
        r = subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-nowarn", "-d", str(out)]
                           + [str(s) for s in srcs], capture_output=True, text=True)
        if r.returncode != 0:
            print("FAIL compile")
            print("\n".join(r.stderr.splitlines()[:20]))
            return None
        r = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.radar.RadarSetStateCheck"],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print("FAIL run")
            print(r.stderr[-2000:])
            return None
        return json.loads(r.stdout)
    finally:
        shutil.rmtree(work, ignore_errors=True)


def baseline_save_keys():
    """(key, type) sequence of the pre-D3a saveAdditional; None when the baseline commit is not reachable."""
    r = subprocess.run(["git", "-C", str(ROOT), "show",
                        BASELINE + ":src/main/java/" + PKG + "/block/entity/SearchRadarBlockEntity.java"],
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        return None
    body = r.stdout[r.stdout.index("protected void saveAdditional("):]
    body = body[:body.index("public void load(")]
    kinds = {"putInt": "int", "putBoolean": "byte", "putString": "string", "putFloat": "float"}
    return [[k, kinds[m]] for m, k in re.findall(r'tag\.(put\w+)\("([a-z_]+)"', body)]


def check(got, golden):
    fails = []
    for sec in golden:
        if sec.startswith("_"):
            continue
        if got.get(sec) != golden[sec]:
            fails.append(sec)
    # structural facts that must hold whatever the golden says
    for row in got.get("packet", []):
        if not row["same_as_old"]:
            fails.append("packet.same_as_old[%d]" % row["case"])
        if not row["decode_reencode_equal"]:
            fails.append("packet.decode[%d]" % row["case"])
    ll = got.get("legacy_load", {})
    if ll.get("roundtrip_equal") is not True or ll.get("legacy_has_RadarSet") is not False:
        fails.append("legacy_load.roundtrip")
    nk = got.get("new_keys", {})
    if nk.get("roundtrip_equal") is not True or nk.get("no_key_untouched") is not True:
        fails.append("new_keys.roundtrip")
    return sorted(set(fails))


def diff(a, b, path=""):
    if type(a) != type(b) or not isinstance(a, (dict, list)):
        if a != b:
            print("  %s: %s -> %s" % (path, json.dumps(a, ensure_ascii=False)[:160], json.dumps(b, ensure_ascii=False)[:160]))
        return
    if isinstance(a, dict):
        for k in sorted(set(a) | set(b)):
            diff(a.get(k), b.get(k), path + "." + k)
    else:
        for i in range(max(len(a), len(b))):
            diff(a[i] if i < len(a) else None, b[i] if i < len(b) else None, "%s[%d]" % (path, i))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=str(ROOT), help="repo root whose src/ is compiled (default: this checkout)")
    ap.add_argument("--mutate", help="M1..M7 or all")
    ap.add_argument("--record", action="store_true", help="write the golden (refuses if it exists)")
    ap.add_argument("--diff", action="store_true")
    a = ap.parse_args()

    if a.mutate:
        names = sorted(MUTATIONS) if a.mutate == "all" else [a.mutate]
        golden = json.loads(GOLDEN.read_text(encoding="utf-8"))
        bad = 0
        for n in names:
            got = compile_and_run(a.root, n)
            target = MUTATIONS[n][3]
            fails = ["compile/run"] if got is None else check(got, golden)
            hit = any(f == target or f.startswith(target + ".") for f in fails) or got is None
            print("%s %s -> fails %s (target %s)" % ("KILLED" if hit else "SURVIVED", n, fails, target))
            bad += 0 if hit else 1
        print(("PASS" if bad == 0 else "FAIL") + " mutations %d/%d killed" % (len(names) - bad, len(names)))
        return 1 if bad else 0

    got = compile_and_run(a.root, None)
    if got is None:
        print("FAIL radar_set_state (production classes missing or broken)")
        return 1
    if a.record:
        if GOLDEN.exists():
            print("FAIL golden exists; edit only with card approval")
            return 1
        got["_meta"] = {"card": "PL-008 D3a", "baseline": BASELINE}
        GOLDEN.write_text(json.dumps(got, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print("recorded", GOLDEN)
        return 0
    if not GOLDEN.exists():
        print("FAIL golden missing")
        return 1
    golden = json.loads(GOLDEN.read_text(encoding="utf-8"))
    if a.diff:
        diff(golden, got)
    fails = check(got, golden)
    base = baseline_save_keys()
    if base is None:
        print("note: baseline %s not reachable; legacy key order checked against golden only" % BASELINE)
    else:
        mine = [[k, t] for k, t, _v in golden["legacy_save"]["bound"]]
        if mine != base:
            fails.append("golden.legacy_save!=baseline saveAdditional")
    n = sum(len(v) if isinstance(v, (list, dict)) else 1 for k, v in got.items() if not k.startswith("_"))
    if fails:
        print("FAIL radar_set_state:", ", ".join(fails))
        return 1
    print("PASS radar_set_state %d sections, %d items%s" % (len([k for k in got if not k.startswith('_')]), n,
          "" if base is None else ", legacy keys == baseline %s saveAdditional (%d keys)" % (BASELINE, len(base))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
