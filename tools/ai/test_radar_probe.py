#!/usr/bin/env python3
"""PR-1 Radar Probe: offline checks (no Forge here; the mod itself is built with reobfJar on the Windows box).

  J  the probe's real Json builder (javac) writes valid JSON for awkward strings / NaN / nested raw values.
  S  probe_summary.py on a synthetic probe file: verdict counts, cancelled starts by listener, silent ends, HP unchanged.
  C  source contracts: records only (no setCanceled / no setAmount / no setImpactResult anywhere), server-only mods.toml,
     no import of radaraddon / VS / TAOV classes (reflection only), file IO only on the writer thread.
  H  HF-1 hotfix (1.1.0): real ProbeHotfix (javac, stubbed Forge/VS/Early Warning): a world point named by a
     world-box fallback ship is kept; a real shipyard point / no ship / no box / switch off -> original method (null);
     mixin contracts (string target, remap=false, require=0, required=false, manifest MixinConfigs, no hard refs).
"""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
P = ROOT / "tools/probe/radarprobe"
SRC = P / "src/main/java/com/radarprobe"
sys.path.insert(0, str(ROOT / "tools/ai"))
import probe_summary  # noqa: E402

results = []


def check(ok, name):
    results.append((bool(ok), name))


def j_test():
    h = """public class JT { public static void main(String[] a) {
      System.out.println(com.radarprobe.Json.of("impact").s("type", "q\\"uo\\\\te\\n\\u0001").n("t", 5).d("nan", Double.NaN)
        .xyz("pos", 1.234, Double.POSITIVE_INFINITY, -3).bool("c", true).raw("ships", "[1,2]")
        .s("z", null).raw("nbt", "{" + com.radarprobe.Json.quote("k\\"") + ":" + com.radarprobe.Json.quote("v") + "}"));
    }}"""
    with tempfile.TemporaryDirectory() as td:
        (Path(td) / "JT.java").write_text(h, encoding="utf-8")
        r = subprocess.run(["javac", "-d", td, str(SRC / "Json.java"), str(Path(td) / "JT.java")], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "J compiles: " + r.stderr[-300:])
            return
        out = subprocess.run(["java", "-cp", td, "JT"], capture_output=True, text=True).stdout.strip()
    try:
        o = json.loads(out)
        check(o["type"] == 'q"uo\\te\n\x01' and o["nan"] is None and o["pos"][1] is None and o["ships"] == [1, 2]
              and o["z"] is None and o["nbt"] == {'k"': "v"}, "J escapes, NaN -> null, raw values")
    except ValueError as e:
        check(False, f"J valid JSON: {e}: {out}")


def s_test():
    ev = [
        {"ev": "session", "earlyWarning": "0.1.5.4", "vs": "yes", "taov": "yes", "cbc": "yes", "config": "x"},
        {"ev": "explosion_start", "exploder": "radaraddon:r37m", "cancelled": True, "cancelledBy": "a_listener"},
        {"ev": "explosion_start", "exploder": "radaraddon:r37m", "cancelled": False, "cancelledBy": "none"},
        {"ev": "impact", "type": "radaraddon:agm", "hit": "block", "cancelled": True, "cancelledBy": "a_listener"},
        {"ev": "end", "type": "radaraddon:r37m", "verdict": "START_CANCELLED", "id": 1},
        {"ev": "end", "type": "radaraddon:r37m", "verdict": "BURST", "id": 2},
        {"ev": "end", "type": "radaraddon:agm", "verdict": "SILENT_END", "id": 3, "nbt": {"launch_ship": "7"}},
        {"ev": "taov_hp", "ship": 9, "before": 0.8, "after": 0.8, "taovAi": 1},
        {"ev": "taov_hp", "ship": 10, "before": 0.8, "after": 0.7, "taovAi": 1},
        {"ev": "log", "msg": "[terminal] declined reason=own_ship_blast:launch_voxel_2m_60t source=x"},
        {"ev": "mark", "text": "开火", "pos": [1, 2, 3]},
    ]
    with tempfile.TemporaryDirectory() as td:
        f = Path(td) / "p.jsonl"
        f.write_text("\n".join(json.dumps(e, ensure_ascii=False) for e in ev) + "\nnot json\n", encoding="utf-8")
        s = probe_summary.summary(probe_summary.load(str(f)))
    check("radaraddon:r37m: START_CANCELLED=1, BURST=1" in s or "radaraddon:r37m: BURST=1, START_CANCELLED=1" in s, "S verdicts per type")
    check("cancelled radaraddon:r37m by=a_listener: 1" in s, "S cancelled explosion starts by listener")
    check("#3 radaraddon:agm SILENT_END" in s, "S silent end listed")
    check("unchanged after hit 1" in s and "ship 9 hp 0.8 -> 0.8" in s, "S TAOV HP unchanged listed")
    check("reason=own_ship_blast" in s and "mark: 开火" in s, "S diagnostic lines grouped, marks shown")


def c_test():
    srcs = {p.name: p.read_text(encoding="utf-8") for p in SRC.glob("*.java")}
    allsrc = "\n".join(srcs.values())
    check(not re.search(r"setCanceled|setAmount|setImpactResult|discard\(|setPos\(|setDeltaMovement", allsrc),
          "C records only: no cancel / damage / entity change")
    check(not re.search(r"import com\.yourname|import org\.valkyrienskies|import com\.verr1", allsrc), "C no hard import of radaraddon / VS / TAOV")
    io = [n for n, s in srcs.items() if re.search(r"Files\.(newBufferedWriter|write|newOutputStream)", s)]
    check(set(io) <= {"ProbeWriter.java", "ProbeConfig.java"}, f"C file writes only in the writer thread / config load ({io})")
    toml = (P / "src/main/resources/META-INF/mods.toml").read_text(encoding="utf-8")
    check('displayTest="IGNORE_SERVER_VERSION"' in toml and 'modId="radarprobe"' in toml, "C server-only mods.toml (clients may join without it)")
    check("receiveCanceled = true" in srcs["ProbeEvents.java"] and srcs["ProbeEvents.java"].count("EventPriority.HIGHEST") >= 3,
          "C impact / start / hurt heard before and after everyone")
    check('resolve("radar")' in srcs["RadarProbe.java"], "C output folder <server>/radar")
    build = (P / "build.gradle").read_text(encoding="utf-8")
    check("1.20.1-47.2.0" in build and "official', version: '1.20.1'" in build, "C same Forge / mappings as the main project")
    check("tools/probe" not in (ROOT / "settings.gradle").read_text(encoding="utf-8"), "C not part of the main jar build")


HF_STUBS = {
    "net/minecraft/world/phys/Vec3.java": "package net.minecraft.world.phys; public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys; public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ;
      public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
      public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);}
      public boolean contains(Vec3 p){return p.x>=minX&&p.x<maxX&&p.y>=minY&&p.y<maxY&&p.z>=minZ&&p.z<maxZ;} }""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core; public class BlockPos { public final int x,y,z; BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
      public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));} }""",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level { public boolean isClientSide(){return false;} }",
    "net/minecraftforge/fml/ModList.java": """package net.minecraftforge.fml; import java.util.Optional;
      public class ModList { public static ModList get(){return new ModList();}
        public Optional<ModContainer> getModContainerById(String id){return Optional.of(new ModContainer());} }""",
    "net/minecraftforge/fml/ModContainer.java": "package net.minecraftforge.fml; public class ModContainer { public Object getMod(){return this;} }",
    "com/radarprobe/RadarProbe.java": """package com.radarprobe; public final class RadarProbe { public static final L LOGGER = new L();
      public static final class L { public void warn(String f, Object... a){ System.err.println(f); } } }""",
    "com/radarprobe/ProbeWriter.java": """package com.radarprobe; public final class ProbeWriter { public static int lines; public static void emit(Json j){ lines++; } }""",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
      import net.minecraft.world.phys.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
      public final class VsPhysics { public static final Object SHIP = new Object(); public static boolean box = true;
        public static Object shipAt(Level l, BlockPos p){ boolean yard=Math.abs(p.x+23873530)<64&&Math.abs(p.z-12290100)<64;
          boolean worldBox=Math.abs(p.x+400)<80&&Math.abs(p.y-260)<80&&Math.abs(p.z-1500)<80; return yard||worldBox?SHIP:null; }
        public static AABB localBounds(Object s){ return box ? new AABB(-23873560,80,12290070,-23873500,120,12290130) : null; }
        public static long shipId(Object s){ return 1574; } }""",
}
HF_MAIN = """import com.radarprobe.*; import net.minecraft.world.phys.Vec3; import net.minecraft.world.level.Level;
public class HF { public static void main(String[] a){ Level l=new Level();
  Vec3 world=new Vec3(-358.9,287.98,1503.83), yard=new Vec3(-23873520,104,12290090), open=new Vec3(50,70,50);
  Vec3 r1=ProbeHotfix.blastPoint(l,world); Vec3 r2=ProbeHotfix.blastPoint(l,yard); Vec3 r3=ProbeHotfix.blastPoint(l,open);
  com.yourname.radaraddon.vs2.VsPhysics.box=false; Vec3 r4=ProbeHotfix.blastPoint(l,world); com.yourname.radaraddon.vs2.VsPhysics.box=true;
  ProbeHotfix.blastPointOn=false; Vec3 r5=ProbeHotfix.blastPoint(l,world);
  System.out.println((r1==world)+" "+(r2==null)+" "+(r3==null)+" "+(r4==null)+" "+(r5==null)+" "+ProbeWriter.lines); } }"""


def h_test():
    with tempfile.TemporaryDirectory() as td:
        t = Path(td)
        files = dict(HF_STUBS)
        files["com/radarprobe/ProbeHotfix.java"] = (SRC / "ProbeHotfix.java").read_text(encoding="utf-8")
        files["com/radarprobe/Json.java"] = (SRC / "Json.java").read_text(encoding="utf-8")
        files["HF.java"] = HF_MAIN
        for rel, text in files.items():
            f = t / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-d", str(t / "o")] + [str(t / k) for k in files], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "H compiles: " + r.stderr[-500:])
            return
        out = subprocess.run(["java", "-cp", str(t / "o"), "HF"], capture_output=True, text=True).stdout.split()
    check(out[0] == "true", "H world point named by a world-box ship is kept (was sent ~2.7e7 away)")
    check(out[1] == "true", "H a real shipyard point is left to Early Warning (converted as before)")
    check(out[2] == "true", "H no ship: original method")
    check(out[3] == "true", "H ship without a shipyard box: original method (no guess)")
    check(out[4] == "true", "H hotfixBlastPoint=false: never intervenes")
    check(out[5] == "1", "H one hotfix_blast_point line per catch")
    mx = (SRC / "mixin/MixinBlastWorldPointGuard.java").read_text(encoding="utf-8")
    cfg = json.loads((P / "src/main/resources/mixins.radarprobe.json").read_text(encoding="utf-8"))
    build = (P / "build.gradle").read_text(encoding="utf-8")
    check('targets = "com.yourname.radaraddon.destruction.BlastWorldPoint", remap = false' in mx
          and 'method = "worldOrNull", at = @At("HEAD"), cancellable = true, remap = false, require = 0' in mx,
          "H mixin: string target, HEAD of worldOrNull, remap=false, require=0")
    check("import com.yourname" not in mx and "import com.radarprobe." not in mx.replace("package com.radarprobe.mixin;", "")
          and 'Class.forName("com.radarprobe.ProbeHotfix", true, cl)' in mx, "H mixin reaches the probe by reflection only")
    check(cfg.get("required") is False and cfg["mixins"][0] == "MixinBlastWorldPointGuard" and cfg["injectors"]["defaultRequire"] == 0,
          "H mixin config optional (no Early Warning = nothing woven)")
    check("'MixinConfigs'          : 'mixins.radarprobe.json'" in build and "compileOnly 'org.spongepowered:mixin:0.8.5'" in build,
          "H manifest MixinConfigs, Mixin annotations compile-only")
    ev = (SRC / "ProbeEvents.java").read_text(encoding="utf-8")
    check('"DestructionExplosion".equals(ex.getClass().getSimpleName())' in ev and "BURST_EW_SERVICE" in (SRC / "ProbeTrack.java").read_text(encoding="utf-8"),
          "H Early Warning blasts get verdict BURST_EW_SERVICE (not 'no effect seen')")


def v_test():
    """1.1.1: TAOV modid taov_core; CIWS-shot rounds get CIWS_KILLED instead of SILENT_END."""
    srcs = {f.name: f.read_text(encoding="utf-8") for f in SRC.glob("*.java")}
    allsrc = "\n".join(srcs.values())
    check('isLoaded("taov_core")' in srcs["ProbeReflect.java"] and not __import__("re").search(r'isLoaded\("taov"\)\)? \?|!ModList\.get\(\)\.isLoaded\("taov"\)', allsrc)
          and "ProbeReflect.taovLoaded()" in srcs["RadarProbe.java"] and "if (!taovLoaded()) return;" in srcs["ProbeReflect.java"],
          "V TAOV found by its real modid taov_core (1.1.0 said taov=no, no taov_hp)")
    check('"taov_core"' in srcs["ProbeConfig.java"] and 's.add("taov_core")' in srcs["ProbeConfig.java"],
          "V taov_core namespace tracked, also for old probe.properties")
    tr = srcs["ProbeTrack.java"]
    check(0 < tr.find('return "CIWS_KILLED"') < tr.find('return "KILLED"') < tr.find('return "SILENT_END"')
          and tr.find('if (startsCancelled > 0)') < tr.find('return "CIWS_KILLED"'),
          "V CIWS_KILLED after burst / cancel checks, before KILLED / SILENT_END")
    ev = srcs["ProbeEvents.java"]
    check(ev.count('getInt("radar_ciws_hits")') == 2 and '.n("ciwsHits", t.ciwsHits)' in ev
          and ev.find('t.ciwsHits = Math.max(t.ciwsHits, e.getPersistentData()') < ev.find('.s("verdict", t.verdict(why))'),
          "V CIWS hit count read on tick and before the end verdict")
    build = (P / "build.gradle").read_text(encoding="utf-8")
    check("version = '1.1.7'" in build and '.s("probe", "1.1.7")' in srcs["RadarProbe.java"] and "radar-probe-1.1.7.jar" in (P / "README.md").read_text(encoding="utf-8"),
          "V version 1.1.7 everywhere")


IR_STUBS = {
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt; import java.util.*;
      public class CompoundTag { final Map<String,Object> m=new HashMap<>();
        public boolean contains(String k){return m.containsKey(k);} public void remove(String k){m.remove(k);}
        public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));} public void putBoolean(String k,boolean v){m.put(k,v);}
        public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;} public void putInt(String k,int v){m.put(k,v);}
        public long getLong(String k){Object o=m.get(k);return o instanceof Long l?l:0L;} public void putLong(String k,long v){m.put(k,v);}
        public String getString(String k){Object o=m.get(k);return o instanceof String s?s:"";} public void putString(String k,String v){m.put(k,v);}
        public double getDouble(String k){Object o=m.get(k);return o instanceof Double d?d:0.0;} public void putDouble(String k,double v){m.put(k,v);} }""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity; public class Entity { public final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
      public boolean alive=true; public int tickCount; public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}
      public boolean isAlive(){return alive;} public int getId(){return 7204;} }""",
    "net/minecraft/world/level/LevelAccessor.java": "package net.minecraft.world.level; public class LevelAccessor { public boolean isClientSide(){return false;} }",
    "net/minecraftforge/fml/ModList.java": HF_STUBS["net/minecraftforge/fml/ModList.java"],
    "net/minecraftforge/fml/ModContainer.java": HF_STUBS["net/minecraftforge/fml/ModContainer.java"],
    "com/radarprobe/RadarProbe.java": """package com.radarprobe; public final class RadarProbe { public static final L LOGGER = new L();
      public static final class L { public void warn(String f, Object... a){ System.err.println(f); } public void info(String f, Object... a){ System.err.println(f); } } }""",
    "com/radarprobe/ProbeWriter.java": HF_STUBS["com/radarprobe/ProbeWriter.java"],
    "com/yourname/radaraddon/AamDropSafe.java": """package com.yourname.radaraddon; import net.minecraft.world.entity.Entity;
      public final class AamDropSafe { public static boolean dud; public static boolean isDud(Entity e){return dud;} public static boolean inFreefall(Entity e){return false;} }""",
    "com/yourname/radaraddon/bread/procedures/PortableantiairmissileexplodeProcedure.java": """package com.yourname.radaraddon.bread.procedures;
      public class PortableantiairmissileexplodeProcedure { public static int n; public static void execute(net.minecraft.world.level.LevelAccessor w,double x,double y,double z,net.minecraft.world.entity.Entity e){n++;e.alive=false;} }""",
}
IR_MAIN = """import com.radarprobe.*; import net.minecraft.world.entity.Entity; import net.minecraft.world.level.LevelAccessor;
import com.yourname.radaraddon.bread.procedures.PortableantiairmissileexplodeProcedure;
public class HI {
  static int fly(int[] outcomes){ LevelAccessor w=new LevelAccessor(); Entity e=new Entity(); var t=e.getPersistentData();
    t.putBoolean("radaraddon_irs_owned",true); int tick=0;
    for(int o:outcomes){ tick++; e.tickCount=tick; if(tick>1){t.putLong("radaraddon_irs_at",tick);} t.putInt("radaraddon_irs_out",o);
      if(!e.isAlive())break; if(ProbeHotfixIr.blindHead(w,0,0,0,e))return tick; }
    return -1; }
  static int[] seq(int... runs){ java.util.List<Integer> l=new java.util.ArrayList<>(); for(int i=0;i<runs.length;i+=2)for(int k=0;k<runs[i+1];k++)l.add(runs[i]); return l.stream().mapToInt(x->x).toArray(); }
  public static void main(String[] a){
    int never=fly(seq(0,120));                 // never locked
    int lost=fly(seq(1,30,3,120));             // TRACK 30 ticks, then LOST
    int memory=fly(seq(1,10,2,60,1,50));       // MEMORY keeps it guided
    int tracked=fly(seq(1,200));
    var dual=new Entity(); dual.getPersistentData().putString("radaraddon_aam_kind","AA_IR_RADAR");
    LevelAccessor w=new LevelAccessor(); int dualHit=0; dual.getPersistentData().putBoolean("radaraddon_irs_owned",true); dual.getPersistentData().putLong("radaraddon_irs_at",1);
    for(int i=0;i<100;i++) if(ProbeHotfixIr.blindHead(w,0,0,0,dual)) dualHit++;
    com.yourname.radaraddon.AamDropSafe.dud=true; int dud=fly(seq(0,120)); com.yourname.radaraddon.AamDropSafe.dud=false;
    ProbeHotfixIr.on=false; int off=fly(seq(0,120)); ProbeHotfixIr.on=true;
    System.out.println(never+" "+lost+" "+memory+" "+tracked+" "+dualHit+" "+dud+" "+off+" "+PortableantiairmissileexplodeProcedure.n+" "+ProbeWriter.lines);
  } }"""
SL1_HAS = """package com.yourname.radaraddon.guidance.ir; public final class IrSeekerFlight { public static final String NBT_BLIND="x"; }"""
SL1_NOT = """package com.yourname.radaraddon.guidance.ir; public final class IrSeekerFlight { }"""


def ir_run(sl1):
    with tempfile.TemporaryDirectory() as td:
        t = Path(td)
        files = dict(IR_STUBS)
        files["com/yourname/radaraddon/guidance/ir/IrSeekerFlight.java"] = SL1_HAS if sl1 else SL1_NOT
        files["com/radarprobe/ProbeHotfixIr.java"] = (SRC / "ProbeHotfixIr.java").read_text(encoding="utf-8")
        files["com/radarprobe/Json.java"] = (SRC / "Json.java").read_text(encoding="utf-8")
        files["HI.java"] = IR_MAIN
        for rel, text in files.items():
            f = t / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-d", str(t / "o")] + [str(t / k) for k in files], capture_output=True, text=True)
        if r.returncode != 0:
            return None, r.stderr[-500:]
        return subprocess.run(["java", "-cp", str(t / "o"), "HI"], capture_output=True, text=True).stdout.split(), ""


def i_test():
    """1.1.2 HF-2: SL-1 hotfix (real ProbeHotfixIr, stubbed Forge / Early Warning)."""
    if not (SRC / "ProbeHotfixIr.java").exists():
        check(False, "I ProbeHotfixIr present"); return
    out, err = ir_run(False)
    if out is None:
        check(False, "I compiles: " + err); return
    never, lost, memory, tracked, dual, dud, off, n, lines = (int(x) for x in out)
    check(40 <= never <= 42, f"I never locked: self-destruct after 2 s of search (tick {never}; was: flew to 1500 blocks)")
    check(50 <= lost <= 52, f"I lock lost: self-destruct 1 s later (tick {lost})")
    check(memory == -1 and tracked == -1, "I TRACK / MEMORY never counted as blind")
    check(dual == 0 and dud == -1 and off == -1, "I dual-mode / dud / hotfixIrSamBlind=false: never intervenes")
    check(n == 2 and lines == 2, "I Early Warning's own explode procedure, one hotfix_ir_blind line per catch")
    out2, _ = ir_run(True)
    check(out2 is not None and out2[0] == "-1" and out2[7] == "0", "I off when the main jar already has SL-1 (no double rule)")
    mx = (SRC / "mixin/MixinIrSamBlindGuard.java").read_text(encoding="utf-8")
    cfg = json.loads((P / "src/main/resources/mixins.radarprobe.json").read_text(encoding="utf-8"))
    check('targets = "com.yourname.radaraddon.bread.procedures.AntiairmissiletrailProcedure", remap = false' in mx
          and 'method = "execute", at = @At("HEAD"), cancellable = true, remap = false, require = 0' in mx
          and "import com.yourname" not in mx and 'Class.forName("com.radarprobe.ProbeHotfixIr", true, cl)' in mx and "->" not in mx,
          "I mixin: string target, HEAD of execute, reflection only, no lambda")
    check(cfg["mixins"] == ["MixinBlastWorldPointGuard", "MixinIrSamBlindGuard"], "I mixin registered")
    check(not any("RequestSync" in f.read_text(encoding="utf-8") for f in SRC.rglob("*.java")), "I no radar-sync patch in the probe (user 11-03)")


FW_STUBS = {
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys; public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
      public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
      public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}
      public Vec3 lerp(Vec3 o,double t){return new Vec3(x+(o.x-x)*t,y+(o.y-y)*t,z+(o.z-z)*t);}
      public double distanceTo(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return Math.sqrt(a*a+b*b+c*c);} }""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys; public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ;
      public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
      public Vec3 getCenter(){return new Vec3((minX+maxX)/2,(minY+maxY)/2,(minZ+maxZ)/2);} }""",
    "net/minecraft/nbt/CompoundTag.java": IR_STUBS["net/minecraft/nbt/CompoundTag.java"],
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity; import net.minecraft.world.phys.Vec3;
      public class Entity { public enum RemovalReason { KILLED, DISCARDED, UNLOADED_TO_CHUNK, UNLOADED_WITH_PLAYER, CHANGED_DIMENSION }
        public final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag(); public int tickCount; public Vec3 pos=Vec3.ZERO;
        public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;} public java.util.UUID getUUID(){return new java.util.UUID(1,2);}
        public int getId(){return 42;} public Vec3 position(){return pos;} }""",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level { }",
    "net/minecraft/server/level/ServerLevel.java": "package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level { }",
    "net/minecraftforge/fml/ModList.java": HF_STUBS["net/minecraftforge/fml/ModList.java"],
    "net/minecraftforge/fml/ModContainer.java": HF_STUBS["net/minecraftforge/fml/ModContainer.java"],
    "com/radarprobe/RadarProbe.java": IR_STUBS["com/radarprobe/RadarProbe.java"],
    "com/radarprobe/ProbeWriter.java": """package com.radarprobe; public final class ProbeWriter { public static String last; public static int lines; public static void emit(Json j){ lines++; last=j.toString(); } }""",
    "com/radarprobe/ProbeEvents.java": "package com.radarprobe; public final class ProbeEvents { static long tick; }",
    "com/radarprobe/ProbeConfig.java": "package com.radarprobe; public final class ProbeConfig { public static boolean fuzeWatch=true; public static double fuzeWatchRadius=64; }",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.*;
      public final class VsPhysics { public static double cx; public static final Object SHIP=new Object();
        public static Object shipById(net.minecraft.world.level.Level l,long id){return id==1601?SHIP:null;}
        public static AABB worldBounds(Object s){return new AABB(cx-4,60,-2,cx+4,66,2);} }""",
    "com/yourname/radaraddon/vs2/ShipHullRange.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.*;
      public final class ShipHullRange { public static double toHull(net.minecraft.server.level.ServerLevel l,long id,Vec3 p,double reach){
        double dx=Math.max(Math.max(VsPhysics.cx-4-p.x,0),p.x-VsPhysics.cx-4), dy=Math.max(Math.max(60-p.y,0),p.y-66), dz=Math.max(Math.max(-2-p.z,0),p.z-2);
        double d=Math.sqrt(dx*dx+dy*dy+dz*dz); return d<=reach?d:Double.MAX_VALUE; } }""",
}
FW_MAIN = """package com.radarprobe; import net.minecraft.world.entity.Entity; import net.minecraft.world.phys.Vec3; import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.vs2.VsPhysics;
public class FW {
  // target box moves +x 5/tick; the round flies -x 14/tick on a line 3 blocks off the box side (z=5): passes between samples
  static String fly(int burstAfterMin, boolean burst){ ServerLevel l=new ServerLevel(); Entity e=new Entity(); e.tag.putLong("target_ship",1601);
    ProbeTrack t=new ProbeTrack(e,"radaraddon:test",0,false); VsPhysics.cx=0; double x=200; int minTick=-1;
    for(int i=1;i<=40;i++){ VsPhysics.cx+=5; x-=14; e.tickCount=i; e.pos=new Vec3(x+0.3,63,5); ProbeFuzeWatch.sample(l,t,e);
      if(minTick<0&&x<VsPhysics.cx)minTick=i;
      if(burst&&minTick>0&&i==minTick+burstAfterMin){ t.starts=1; ProbeFuzeWatch.burst(l,t,e.pos,i); break; } }
    ProbeFuzeWatch.report(t,e,"X"); return ProbeWriter.last; }
  static String far(){ ServerLevel l=new ServerLevel(); Entity e=new Entity(); e.tag.putLong("target_ship",1601); ProbeTrack t=new ProbeTrack(e,"a",0,false);
    VsPhysics.cx=0; for(int i=1;i<=10;i++){e.tickCount=i;e.pos=new Vec3(500,63,500);ProbeFuzeWatch.sample(l,t,e);} ProbeWriter.last=null; ProbeFuzeWatch.report(t,e,"X"); return String.valueOf(ProbeWriter.last); }
  // 11-03 #19482: 24.6 blocks at the last sample, burst on the box next tick (no sample in between)
  static String hitBetween(){ ServerLevel l=new ServerLevel(); Entity e=new Entity(); e.tag.putLong("target_ship",1601); ProbeTrack t=new ProbeTrack(e,"a",0,false);
    VsPhysics.cx=0; e.tickCount=28; e.pos=new Vec3(30,63,0); ProbeFuzeWatch.sample(l,t,e); t.starts=1; ProbeFuzeWatch.burst(l,t,new Vec3(4,63,0),29); e.tickCount=29;
    ProbeFuzeWatch.report(t,e,"X"); return ProbeWriter.last; }
  // 1.1.6: anti-ship round, target lost at tick 20 and target point reset to (6,-64,0); never comes close
  static String lost(){ ServerLevel l=new ServerLevel(); Entity e=new Entity(); var t=e.tag; t.putLong("target_ship",1601); t.putBoolean("radaraddon_guided",true);
    ProbeTrack tr=new ProbeTrack(e,"radaraddon:p800",0,false); VsPhysics.cx=0;
    for(int i=1;i<=60;i++){ e.tickCount=i; e.pos=new Vec3(3000-i*5,80,0);
      if(i==20){ t.remove("target_ship"); t.putDouble("target_x",6); t.putDouble("target_y",-64); t.putDouble("target_z",0); }
      ProbeFuzeWatch.sample(l,tr,e); }
    ProbeWriter.last=null; ProbeFuzeWatch.reportAim(tr,e,"X"); return ProbeWriter.last; }
  // 1.1.6: IR round, cue ship 1601 but the seeker key says ship:1601 then flare:9 near the pass
  static String ir(){ ServerLevel l=new ServerLevel(); Entity e=new Entity(); var t=e.tag; t.putLong("radaraddon_irs_cue_ship",1601);
    ProbeTrack tr=new ProbeTrack(e,"radaraddon:closemissile_1tanshe",0,false); VsPhysics.cx=0; double x=200;
    for(int i=1;i<=30;i++){ VsPhysics.cx+=5; x-=14; e.tickCount=i; e.pos=new Vec3(x+0.3,63,5);
      t.putString("radaraddon_irs_key", i<10?"ship:1601":"flare:9"); t.putInt("radaraddon_irs_out", 1); ProbeFuzeWatch.sample(l,tr,e); }
    ProbeFuzeWatch.report(tr,e,"X"); return ProbeWriter.last; }
  public static void main(String[] a){
    System.out.println(fly(0,false)); System.out.println(fly(2,true)); System.out.println(fly(0,true)); System.out.println(far()); System.out.println(hitBetween());
    System.out.println(lost()); System.out.println(ir()); } }"""


def f_test():
    """1.1.3 FW-1 fuze watch (real ProbeFuzeWatch + ProbeTrack + Json, stubbed Forge / Early Warning)."""
    if not (SRC / "ProbeFuzeWatch.java").exists():
        check(False, "F ProbeFuzeWatch present"); return
    with tempfile.TemporaryDirectory() as td:
        t = Path(td)
        files = dict(FW_STUBS)
        for n in ("ProbeFuzeWatch", "ProbeTrack", "Json"):
            files[f"com/radarprobe/{n}.java"] = (SRC / f"{n}.java").read_text(encoding="utf-8")
        files["com/radarprobe/FW.java"] = FW_MAIN
        for rel, text in files.items():
            f = t / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-d", str(t / "o")] + [str(t / k) for k in files], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "F compiles: " + r.stderr[-600:]); return
        out = subprocess.run(["java", "-cp", str(t / "o"), "com.radarprobe.FW"], capture_output=True, text=True).stdout.strip().split("\n")
    try:
        pas, late, close = (json.loads(x) for x in out[:3])
    except Exception as e:
        check(False, f"F valid fuze_watch JSON: {e}: {out}"); return
    check(pas["fuze"] == "PASS_NO_BURST" and pas["minBoxSwept"] <= 3.5, f"F pass between samples caught by the swept distance ({pas['minBoxSwept']}) -> PASS_NO_BURST")
    check(min(x[1] for x in pas["last"]) > pas["minBoxSwept"] + 2, "F per-tick samples alone would have missed the closest approach")
    check(late["fuze"] == "BURST_AFTER_PASS" and late["burstBox"] > late["minBoxSwept"] + 4, f"F burst 2 ticks after the pass -> BURST_AFTER_PASS (box {late['burstBox']})")
    check(close["fuze"] in ("BURST_CLOSE", "BURST_FAR") and close["burstAge"] >= 0 and "minHull" in close, "F burst at the pass is measured (box/hull at burst)")
    check(out[3] == "null", "F rounds that never come near their target write no line")
    hb = json.loads(out[4])
    check(hb["fuze"] == "BURST_CLOSE", f"F hit between two samples (last sample 26 off, burst on the box) is BURST_CLOSE, not BURST_FAR ({hb['fuze']})")
    lo = json.loads(out[5])
    check(lo["aim"] == "TARGET_POINT_RESET" and lo["pointResetAge"] == 20 and lo["lostAge"] == 20 and lo["resetPoint"] == [6, -64, 0]
          and lo["launchDist"] > 2900, f"F aim_watch: target lost + point reset to y=-64 recorded with age and point ({lo.get('aim')})")
    ir = json.loads(out[6])
    check(ir["cueShip"] == 1601 and "flare:9" in ir["seekerKeys"] and ir["decoyTicks"] > 0 and len(ir["seeker"][-1]) == 5
          and ir["seeker"][-1][3] == "flare:9", "F IR seeker state per sample: key, decoy ticks, cue ship")
    fwsrc = (SRC / "ProbeFuzeWatch.java").read_text(encoding="utf-8")
    check('tr.fwBurstHull > 8.0) return "BURST_OFF_HULL"' in fwsrc, "F burst inside the box but >8 blocks from the hull is BURST_OFF_HULL")
    ev = (SRC / "ProbeEvents.java").read_text(encoding="utf-8")
    check("ProbeFuzeWatch.reportAim(t, e, t.verdict(why));" in ev, "F aim_watch written at removal")
    check("ProbeFuzeWatch.sample(sl, t, e);" in ev and "ProbeFuzeWatch.burst(level, t, at, src.tickCount);" in ev and "ProbeFuzeWatch.report(t, e, t.verdict(why));" in ev,
          "F wired: tick sample, explosion start, end report")
    fw = (SRC / "ProbeFuzeWatch.java").read_text(encoding="utf-8")
    check(not re.search(r"setPos|discard|setCanceled|setDeltaMovement|putLong|putInt|putBoolean", fw), "F records only (no state written on the round)")


def n_test():
    """1.1.4: shipsNear fell back to nothing on the 11-03 server (VS call empty) -> no taov_hp; Early Warning ship list fallback."""
    r = (SRC / "ProbeReflect.java").read_text(encoding="utf-8")
    body = r[r.find("public static long[] shipsIntersecting("):r.find("private static boolean ewTried;")]
    check("found.length > 0 ? found : ewShipsIntersecting(level, box, max)" in body, "N shipsNear: VS first, Early Warning ships + world boxes when VS finds none")
    check('vs.getMethod("allShips", Level.class)' in r and 'vs.getMethod("worldBounds", Object.class)' in r and "wb.intersects(box)" in r,
          "N fallback uses VsPhysics.allShips / worldBounds (reflection)")


def t_test():
    """1.1.5: 11-04 log had 58 taov_hp lines, every before/after unknown (bar path failed silently)."""
    r = (SRC / "ProbeReflect.java").read_text(encoding="utf-8")
    ev = (SRC / "ProbeEvents.java").read_text(encoding="utf-8")
    check('ProbeWriter.emit(Json.of("taov_hp_diag")' in r and r.count("hpWhy(") >= 8, "T every HP-bar failure step names itself once (taov_hp_diag)")
    check('getMethod("getAttachment", Class.class)' in r and 'getDeclaredField("hpRemain")' in r and 'getMethod("getHpRemain")' in r,
          "T fallbacks: ship.getAttachment, non-public hpRemain, getter")
    check('getMethod("effectiveMass", long.class, double.class)' in r and 'getDeclaredField("HP_SPAN")' in r
          and '.d("ewDebitBefore"' in ev and '.d("ewSpan", ProbeReflect.ewSpan(d[0]))' in ev,
          "T Early Warning's own ledger (debit / span) recorded before and after each hit")
    check('d[2] == Long.MIN_VALUE ? Double.NaN' in ev, "T unknown HP written as null, not -9.2e12")
    with tempfile.TemporaryDirectory() as td:
        f = Path(td) / "p.jsonl"
        f.write_text("\n".join(json.dumps(x) for x in [
            {"ev": "session"}, {"ev": "taov_hp_diag", "why": "ship has no AIBlockNetwork attachment"},
            {"ev": "taov_hp", "ship": 7, "before": -9223372036854.775, "after": None, "ewDebitBefore": 0.0, "ewDebitAfter": 30.0, "ewSpan": 300.0},
        ]), encoding="utf-8")
        out = subprocess.run([sys.executable, str(ROOT / "tools/ai/probe_summary.py"), str(f)], capture_output=True, text=True).stdout
    check("bar unreadable 1" in out and "TAOV HP read problem: ship has no AIBlockNetwork attachment" in out
          and "1/1 hits booked" in out and "10.0% of bar" in out, "T summary: sentinel = unreadable, diag shown, ledger share")


def e_test():
    """1.1.7: delayed end (same-tick burst after discard), CAMPAIGN_TRANSFER, campaign_shot watch, ship lookup fallback."""
    ev = (SRC / "ProbeEvents.java").read_text(encoding="utf-8")
    tr = (SRC / "ProbeTrack.java").read_text(encoding="utf-8")
    cp = (SRC / "ProbeCampaign.java").read_text(encoding="utf-8")
    rf = (SRC / "ProbeReflect.java").read_text(encoding="utf-8")
    leave = ev[ev.find("public static void leave("):ev.find("private static void finish(")]
    check("ENDING.put(t.uuid, t);" in leave and "ProbeWriter.emit" not in leave, "E leave only parks the round; the end line waits")
    check("if (tick - t.endTick < ENDING_TICKS) continue;" in ev and "finish(t);" in ev and "ENDING_TICKS = 2" in ev,
          "E end line written 2 ticks later (explosion started after the discard still counts)")
    check("lookup(src.getUUID())" in ev and ev.count("TRACKS.get(src.getUUID())") == 0 and "lookup(direct.getUUID())" in ev,
          "E explosion / detonate / hurt look up parked rounds too")
    check('for (ProbeTrack t : new java.util.ArrayList<>(ENDING.values())) finish(t);' in ev, "E server stop flushes parked rounds")
    check('if (campaignTransfer && starts == 0) return "CAMPAIGN_TRANSFER";' in tr and 'getBoolean("CampaignTransfer")' in ev,
          "E CampaignCombat.adopt transfer is its own verdict")
    check('combat.getMethod("shots", ServerLevel.class)' in cp and 'runtime.getMethod("unit", ServerLevel.class, long.class)' in cp
          and 'Json.of("campaign_shot")' in cp and "ProbeCampaign.tick(tick);" in ev and "ProbeCampaign.flush();" in (SRC / "RadarProbe.java").read_text(encoding="utf-8"),
          "E campaign logical shots followed each tick, one line when they end")
    check(not __import__("re").search(r"\.set(Long|Int|Boolean|Double)?\(|\.discard\(|setPos", cp), "E campaign watch reads only")
    check("return found != null ? found : ewShipById(level, id);" in rf and 'getMethod("shipById", Level.class, long.class)' in rf,
          "E HP read: Early Warning shipById when VS getById finds nothing (11-04 'ship not loaded')")


j_test()
s_test()
c_test()
h_test()
v_test()
i_test()
f_test()
n_test()
t_test()
e_test()
for ok, n in results:
    print(("PASS " if ok else "FAIL ") + n)
bad = sum(1 for ok, _ in results if not ok)
print(f"test_radar_probe: {'PASS' if bad == 0 else 'FAIL'} ({bad} failed); Forge build NOT_RUN")
sys.exit(1 if bad else 0)
