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
    check(cfg.get("required") is False and cfg["mixins"] == ["MixinBlastWorldPointGuard"] and cfg["injectors"]["defaultRequire"] == 0,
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
    check("version = '1.1.1'" in build and '.s("probe", "1.1.1")' in srcs["RadarProbe.java"] and "radar-probe-1.1.1.jar" in (P / "README.md").read_text(encoding="utf-8"),
          "V version 1.1.1 everywhere")


j_test()
s_test()
c_test()
h_test()
v_test()
for ok, n in results:
    print(("PASS " if ok else "FAIL ") + n)
bad = sum(1 for ok, _ in results if not ok)
print(f"test_radar_probe: {'PASS' if bad == 0 else 'FAIL'} ({bad} failed); Forge build NOT_RUN")
sys.exit(1 if bad else 0)
