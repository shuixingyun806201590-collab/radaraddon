"""DIM-1 (user 10-29 screenshot: a campaign "CH-53 运输直升机" flying in radaraddon:industry, not the overworld).

VS ship ids are global: VsPhysics.shipById / allShips called with the overworld also return hulls of other dimensions, and the campaign
(overworld only) took and flew such hulls with no dimension check, while TAOV's pool spawn keeps a pooled hull's own dimension.

1. The real ShipDimGuard (norm / foreign / note throttle) compiled and run; mutants must fail.
2. The real VsPhysics.shipDimension / levelDimension / knownElsewhere bodies, cut from the source and compiled against stub Level / ship
   classes (VS 2.3 ids, registry-key fallback, unknown and throwing ships); a mutant treating unknown as elsewhere must fail.
3. javac parse of every changed file (syntax only: Minecraft / VS / TAOV are not on this machine's classpath).
4. Source contracts: schedule exiles first, update / shell / bind / MATERIALIZING scan / reconcile refuse a foreign hull, exile never
   deletes a VS ship, the hull goes back through TAOV's discard only when it carries our tags and no player is aboard, kinematic
   teleports never cross dimensions, [DIM-1] logs are throttled.
Run: python tools/ai/test_campaign_dimension.py
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


def javac():
    return shutil.which("javac"), shutil.which("java")


def quiet(text):
    return "\n".join(x for x in text.splitlines() if not x.startswith("Picked up JAVA_TOOL_OPTIONS"))


GUARD_TEST = r'''package com.yourname.radaraddon.vs2;
public class GuardTest {
 static int n;
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);n++;}
 public static void main(String[] a){
  check(ShipDimGuard.foreign("minecraft:dimension:radaraddon:industry","minecraft:dimension:minecraft:overworld"),"industry hull seen from the overworld is elsewhere");
  check(!ShipDimGuard.foreign("minecraft:dimension:minecraft:overworld","minecraft:overworld"),"VS id and registry key of the overworld are the same");
  check(ShipDimGuard.foreign("radaraddon:industry","minecraft:overworld"),"registry keys differ");
  check(!ShipDimGuard.foreign(null,"minecraft:overworld"),"unknown ship dimension is not elsewhere");
  check(!ShipDimGuard.foreign("radaraddon:industry",null),"unknown level dimension is not elsewhere");
  check(!ShipDimGuard.foreign("","minecraft:overworld"),"empty is unknown");
  check(ShipDimGuard.norm("ResourceKey[minecraft:dimension / radaraddon:industry]").equals("radaraddon:industry"),"ResourceKey text form");
  check(!ShipDimGuard.foreign("ResourceKey[minecraft:dimension / minecraft:overworld]","minecraft:dimension:minecraft:overworld"),"ResourceKey vs VS id");
  check(ShipDimGuard.note(7,"schedule",1000),"first line logs");
  check(!ShipDimGuard.note(7,"schedule",1000+ShipDimGuard.LOG_GAP_MS-1),"same ship+source within a minute is quiet");
  check(ShipDimGuard.note(7,"bind",1001),"another source logs");
  check(ShipDimGuard.note(8,"schedule",1001),"another ship logs");
  check(ShipDimGuard.note(7,"schedule",1000+ShipDimGuard.LOG_GAP_MS),"after a minute it logs again");
  System.out.println("PASS "+n+" ShipDimGuard cases");
 }
}'''

GUARD_MUTANTS = [
    ("no normalisation", 'if (d.startsWith("minecraft:dimension:")) d = d.substring("minecraft:dimension:".length());', "",
     "VS id and registry key"),
    ("unknown counts as elsewhere", "return !a.isEmpty() && !b.isEmpty() && !a.equals(b);", "return !a.equals(b);",
     "unknown ship dimension"),
    ("no throttle", "if (last != null && nowMs - last < LOG_GAP_MS) return false;", "", "within a minute is quiet"),
]


def run_guard(source):
    jc, jv = javac()
    with tempfile.TemporaryDirectory(prefix="dim1-guard-") as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/vs2"
        pkg.mkdir(parents=True)
        (pkg / "ShipDimGuard.java").write_text(source, encoding="utf-8")
        (pkg / "GuardTest.java").write_text(GUARD_TEST, encoding="utf-8")
        c = subprocess.run([jc, "-encoding", "UTF-8", "-d", str(t / "out"), *map(str, pkg.glob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return False, c.stderr[-800:]
        r = subprocess.run([jv, "-cp", str(t / "out"), "com.yourname.radaraddon.vs2.GuardTest"], capture_output=True, text=True)
        return r.returncode == 0, quiet(r.stdout + r.stderr)[-800:]


STUB_LEVEL = r'''package net.minecraft.world.level;
public class Level {
 public static class Loc{final String s;Loc(String s){this.s=s;}public String toString(){return s;}}
 public static class Key{final String s;Key(String s){this.s=s;}public Loc location(){return new Loc(s);}}
 final String key;public Level(String key){this.key=key;}
 public Key dimension(){return key==null?null:new Key(key);}
}'''
STUB_VS_LEVEL = r'''package fake;
public class VsLevel extends net.minecraft.world.level.Level {
 final String vs;public VsLevel(String key,String vs){super(key);this.vs=vs;}
 public String getDimensionId(){return vs;}
}'''
STUB_SHIPS = r'''package fake;
public class Ships {
 public static class Claim{final Object d;public Claim(Object d){this.d=d;}public Object getChunkClaimDimension(){return d;}}
 public static class NoClaim{}
 public static class Broken{public Object getChunkClaimDimension(){throw new IllegalStateException("not ready");}}
}'''
STUB_CACHE = r'''package com.yourname.radaraddon.vs2;
final class ReflectCache {
 static java.lang.reflect.Method publicMethod(Class<?> c,String name){try{return c.getMethod(name);}catch(NoSuchMethodException e){return null;}}
}'''
VS_TEST = r'''package com.yourname.radaraddon.vs2;
import fake.*;
public class VsDimTest {
 static int n;
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);n++;}
 public static void main(String[] a){
  var over=new VsLevel("minecraft:overworld","minecraft:dimension:minecraft:overworld");
  var ind=new VsLevel("radaraddon:industry","minecraft:dimension:radaraddon:industry");
  var plain=new net.minecraft.world.level.Level("minecraft:overworld"); // no VS mixin: registry key
  Object inInd=new Ships.Claim("minecraft:dimension:radaraddon:industry"),inOver=new Ships.Claim("minecraft:dimension:minecraft:overworld");
  check(VsDimCut.knownElsewhere(over,inInd),"industry hull from the overworld campaign is elsewhere");
  check(!VsDimCut.knownElsewhere(over,inOver),"overworld hull is home");
  check(VsDimCut.knownElsewhere(ind,inOver),"overworld hull from the industry level is elsewhere (kinematic teleport guard)");
  check(VsDimCut.knownElsewhere(plain,inInd),"level without the VS id falls back to its registry key");
  check(!VsDimCut.knownElsewhere(plain,inOver),"registry-key fallback matches the VS id of the same dimension");
  check(!VsDimCut.knownElsewhere(over,new Ships.NoClaim()),"ship without a claim getter is unknown, not elsewhere");
  check(!VsDimCut.knownElsewhere(over,new Ships.Broken()),"throwing getter is unknown, not elsewhere");
  check(!VsDimCut.knownElsewhere(over,new Ships.Claim(null)),"null claim is unknown");
  check(!VsDimCut.knownElsewhere(null,inInd)&&!VsDimCut.knownElsewhere(over,null),"null level / ship");
  check(VsDimCut.shipDimension(inInd).equals("minecraft:dimension:radaraddon:industry"),"claim read as text");
  System.out.println("PASS "+n+" VsPhysics dimension cases");
 }
}'''


def cut_vs_methods(text):
    out = []
    for name in ("shipDimension", "levelDimension", "knownElsewhere"):
        m = re.search(r"\n(   (?:/\*\*[^\n]*\*/\n   )?(?:@Nullable\n   )?public static [^\n]*\b" + name + r"\(.*?\n   \}\n)", text, re.S)
        if not m:
            return None
        out.append(m.group(1).replace("@Nullable", ""))
    return "package com.yourname.radaraddon.vs2;\nimport java.lang.reflect.Method;\nimport net.minecraft.world.level.Level;\nfinal class VsDimCut {\n" + "".join(out) + "}\n"


def run_vs(vs_text, guard_text):
    jc, jv = javac()
    cut = cut_vs_methods(vs_text)
    if cut is None:
        return False, "could not cut the three methods from VsPhysics"
    with tempfile.TemporaryDirectory(prefix="dim1-vs-") as tmp:
        t = Path(tmp)
        files = {
            "net/minecraft/world/level/Level.java": STUB_LEVEL, "fake/VsLevel.java": STUB_VS_LEVEL, "fake/Ships.java": STUB_SHIPS,
            "com/yourname/radaraddon/vs2/ReflectCache.java": STUB_CACHE, "com/yourname/radaraddon/vs2/ShipDimGuard.java": guard_text,
            "com/yourname/radaraddon/vs2/VsDimCut.java": cut, "com/yourname/radaraddon/vs2/VsDimTest.java": VS_TEST}
        for rel, body in files.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
        c = subprocess.run([jc, "-encoding", "UTF-8", "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return False, c.stderr[-1200:]
        r = subprocess.run([jv, "-cp", str(t / "out"), "com.yourname.radaraddon.vs2.VsDimTest"], capture_output=True, text=True)
        return r.returncode == 0, quiet(r.stdout + r.stderr)[-800:]


PARSER = r'''import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.util.*;
public class ParseOnly {
 public static void main(String[] a) throws Exception {
  JavaCompiler jc=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject> diag=new DiagnosticCollector<>();
  try(StandardJavaFileManager fm=jc.getStandardFileManager(diag,null,java.nio.charset.StandardCharsets.UTF_8)){
   JavacTask task=(JavacTask)jc.getTask(null,fm,diag,List.of("-proc:none"),null,fm.getJavaFileObjects(a));task.parse();
  }
  int bad=0;for(var d:diag.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR){bad++;System.out.println(d);}
  System.exit(bad==0?0:1);
 }
}'''


def parse_only(paths):
    jc, jv = javac()
    with tempfile.TemporaryDirectory(prefix="dim1-parse-") as tmp:
        t = Path(tmp)
        (t / "ParseOnly.java").write_text(PARSER, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t), str(t / "ParseOnly.java")], capture_output=True, text=True)
        if c.returncode:
            return False, c.stderr
        r = subprocess.run([jv, "-cp", str(t), "ParseOnly", *map(str, paths)], capture_output=True, text=True)
        return r.returncode == 0, (r.stdout + r.stderr)[-1500:]


def body(text, signature):
    i = text.find(signature)
    if i < 0:
        return ""
    j = text.find("\n    }", i)
    return text[i:j if j > 0 else len(text)]


def contracts(bodies, vs2ops, shell, vs):
    b = bodies
    sched = body(b, "public static void schedule(ServerLevel l,CampaignSavedData d){")
    yield sched.find("exiles(l,d);") >= 0 and sched.find("exiles(l,d);") < sched.find("reclaimHulls(l,d);"), "schedule runs exiles before reclaimHulls"
    ex = body(b, "static void exiles(ServerLevel l,CampaignSavedData d){")
    yield "knownElsewhere(l,ship)" in ex and 'exile(l,d,u,ship,"schedule")' in ex, "exiles lets a live unit's foreign hull go"
    yield 'dimLog(l,u.shipId,ship,"forget",u);u.shipId=0;' in ex, "a dead / virtual unit only forgets a foreign hull"
    yield "d.clock%SWEEP_TICKS==0)sweepForeign(l,d)" in ex, "orphan sweep is periodic"
    exile = body(b, "static void exile(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship,String source){")
    yield "CampaignAiPilots.release(l,id,ship" in exile and "release(l,id);" in exile, "exile releases pilots, DeadlyStrike program, far-keep and slug"
    yield "if(ours)giveBack(l,id,ship);" in exile and "matches(vs,u)" in exile, "exile gives back only a hull carrying our team/slug"
    yield "revert(l,d,u,true)" in exile and 'u.diagnostic="hull_other_dimension"' in exile and "spawnRetryAt" in exile, "exile: unit virtual with a backoff"
    give = body(b, "static void giveBack(ServerLevel l,long id,Object ship){")
    yield "hasPlayerOnShip(home,ship)" in give and "home==null" in give, "giveBack leaves a hull with a player aboard (or unknown level)"
    yield "TEARDOWN.add(id);try{AiCombatMass.discardAi(l,id);}finally{TEARDOWN.remove(id);}" in give, "giveBack uses TAOV's discard under TEARDOWN"
    no_delete = "".join([exile, give, ex, body(b, "static void sweepForeign(")])
    yield "deleteShip" not in no_delete, "no DIM-1 path deletes a VS ship"
    sweep = body(b, "static void sweepForeign(ServerLevel l,CampaignSavedData d){")
    yield 'startsWith("ai_campaign_")' in sweep and "held.contains(id)" in sweep and "knownElsewhere(l,ship)" in sweep, "sweep: only unheld ai_campaign_* hulls known elsewhere"
    upd = body(b, "public static void update(ServerLevel l,CampaignSavedData d,CampaignUnit u){")
    yield upd.find("knownElsewhere(l,ship))return;") >= 0 and upd.find("knownElsewhere(l,ship))return;") < upd.find("CampaignAiPilots.tick"), "update never flies a foreign hull"
    bind = body(b, "private static boolean bind(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){")
    yield bind.find('exile(l,d,u,ship,"bind");return false;') >= 0 and bind.find('exile(l,d,u,ship,"bind")') < bind.find("vs.setSlug(slug(u))"), "bind refuses a foreign hull before tagging it"
    yield "matches(vs,u)&&!VsPhysics.knownElsewhere(l,candidate)){ship=candidate;" in sched, "MATERIALIZING scan skips foreign hulls"
    rec = body(b, "public static String reconcile(")
    yield rec.find('exile(l,d,u,bound,"reconcile");return "";') >= 0 and rec.find('exile(l,d,u,bound,"reconcile")') < rec.find("deleteShipById"), "reconcile never deletes across dimensions"
    yield "matches(vs,u)&&!VsPhysics.knownElsewhere(l,candidate))hulls.add(candidate);" in rec, "reconcile scan skips foreign hulls"
    log = body(b, "static void dimLog(ServerLevel l,long id,Object ship,String source,CampaignUnit u){")
    yield "ShipDimGuard.note(id,source,System.currentTimeMillis()))return;" in log and "[DIM-1]" in log, "[DIM-1] line throttled per ship and source"
    st = body(shell, "static void tick(ServerLevel l, CampaignSavedData d, CampaignUnit u) {")
    yield st.find("knownElsewhere(l, ship)) return;") >= 0 and st.find("knownElsewhere(l, ship)) return;") < st.find("teleportKinematic"), "shell tick never poses a foreign hull"
    kin = body(vs2ops, "public static boolean teleportKinematic(ServerLevel level, Object ship, Vec3 pos, org.joml.Quaterniondc rot, Vec3 vel) {")
    yield kin.find("VsPhysics.knownElsewhere(level, ship)") >= 0 and kin.find("VsPhysics.knownElsewhere(level, ship)") < kin.find("tp.invoke"), "kinematic teleport refuses a cross-dimension move"
    yield 'ShipDimGuard.note(id, "teleportKinematic"' in kin and "[DIM-1]" in kin, "kinematic refusal logged with throttle"
    yield "ShipDimGuard.foreign(shipDimension(ship), levelDimension(level))" in vs, "VsPhysics.knownElsewhere goes through ShipDimGuard"


def main():
    jc, jv = javac()
    if not jc or not jv:
        print("FAIL javac/java not found")
        return 1
    guard = (SRC / "vs2/ShipDimGuard.java").read_text(encoding="utf-8")
    ok, out = run_guard(guard)
    check(ok, "real ShipDimGuard cases" + ("" if ok else ": " + out))
    if ok:
        print(out.strip())
    for name, old, new, expect in GUARD_MUTANTS:
        if old not in guard:
            check(False, "mutant anchor missing: " + name)
            continue
        ok_m, out_m = run_guard(guard.replace(old, new, 1))
        check(not ok_m and expect in out_m, "mutant caught: " + name)
    vs = (SRC / "vs2/VsPhysics.java").read_text(encoding="utf-8")
    ok, out = run_vs(vs, guard)
    check(ok, "real VsPhysics.knownElsewhere cases" + ("" if ok else ": " + out))
    if ok:
        print(out.strip())
    m_old = "return level != null && ship != null && ShipDimGuard.foreign(shipDimension(ship), levelDimension(level));"
    ok_m, out_m = run_vs(vs.replace(m_old, "return level != null && ship != null && !java.util.Objects.equals(ShipDimGuard.norm(shipDimension(ship)), ShipDimGuard.norm(levelDimension(level)));"), guard)
    check(not ok_m and "unknown, not elsewhere" in out_m, "mutant caught: knownElsewhere treats unknown as elsewhere")
    changed = [SRC / p for p in ("campaign/CampaignBodies.java", "campaign/CampaignShell.java", "vs2/VsPhysics.java", "vs2/VS2ShipOps.java", "vs2/ShipDimGuard.java")]
    ok, out = parse_only(changed)
    check(ok, "javac parse (syntax) of changed files" + ("" if ok else ": " + out))
    bodies = (SRC / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
    vs2ops = (SRC / "vs2/VS2ShipOps.java").read_text(encoding="utf-8")
    shell = (SRC / "campaign/CampaignShell.java").read_text(encoding="utf-8")
    for ok_c, why in contracts(bodies, vs2ops, shell, vs):
        check(ok_c, "contract: " + why)
    # Contract mutants: dropping a guard must be noticed.
    for name, file_text, old, new in [
        ("schedule without exiles", "b", "        exiles(l,d);\n        reclaimHulls(l,d);", "        reclaimHulls(l,d);"),
        ("update flies foreign hull", "b", "        if(VsPhysics.knownElsewhere(l,ship))return; // DIM-1: never flown", "        // DIM-1: never flown"),
        ("kinematic guard dropped", "k", "if (VsPhysics.knownElsewhere(level, ship)) {", "if (false) {"),
        ("exile deletes", "b", "if(ours)giveBack(l,id,ship);", "if(ours)VS2ShipOps.deleteShipById(l,id);"),
    ]:
        b2, k2 = bodies, vs2ops
        if file_text == "b":
            b2 = bodies.replace(old, new, 1)
        else:
            k2 = vs2ops.replace(old, new, 1)
        changed_text = (b2 != bodies) or (k2 != vs2ops)
        caught = changed_text and not all(ok_c for ok_c, _ in contracts(b2, k2, shell, vs))
        check(caught, "contract mutant caught: " + name)
    print(("FAILED %d" % len(FAILS)) if FAILS else "ALL PASS")
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
