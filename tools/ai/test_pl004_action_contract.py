"""PL-004 W1：动作契约（枚举、资源、仲裁次序、前提）。

用法：python tools/ai/test_pl004_action_contract.py
      python tools/ai/test_pl004_action_contract.py --no-demo
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找（与 test_ds_blocks.py 的 tool() 同类）。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / 'src/main/java/com/yourname/radaraddon/deadlystrike/v2'


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        jdk = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')
        cand = jdk / (name + suffix)
        if cand.is_file():
            return str(cand)
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


HARNESS = r'''
package com.yourname.radaraddon.deadlystrike.v2;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockEmit;
import java.util.*;
public class Pl004W1Test {
  static int n;
  static void check(boolean v, String m){ n++; if(!v) throw new AssertionError(m); }

  static final String[] BASE19 = {
    "BOMB_RELEASE","NOSE_GUN_BURST","TAIL_GUN_BURST","AAM_CLOSE","AAM_FAR","AGM_FIRE",
    "COUNTERMEASURE","HELI_GUN_BURST","FLIGHT_MANEUVER","GRAPH_WAIT","GRAPH_TURN",
    "GRAPH_CLIMB","GRAPH_DIVE","GRAPH_SPEED","GRAPH_FACE","GRAPH_DEFEND","GRAPH_ENGAGE",
    "GRAPH_RTB","GRAPH_SEPARATE"
  };

  static DsActionProposal p(String id, String inst, DsActionKind k, int pri, int order){
    return new DsActionProposal(id, inst, k, "", DsBrainRuntime.resourcesFor(k, false), pri, order, true, 0);
  }
  static DsWeaponStock stock(boolean present, int ammo, int cool){
    return new DsWeaponStock("G","src", present, true, ammo, cool);
  }
  static DsActionPrereqInput in(DsActionKind k, DsWeaponStock s, DsGuidanceHint h,
      boolean fix, boolean laser, boolean lock, boolean emitter, boolean env, boolean self){
    return new DsActionPrereqInput(k,s,h,fix,laser,lock,emitter,env,self);
  }

  public static void main(String[] a){
    enumOrder();
    resourcesOld();
    arbiter();
    resourcesNew();
    prereq();
    check("PGM".equals(DsWeaponBinding.PGM) && "TORPEDO".equals(DsWeaponBinding.TORPEDO)
        && "ARM".equals(DsWeaponBinding.ARM), "weapon group names");
    System.out.println("PASS "+n+" pl004 w1 contract");
  }

  static void enumOrder(){
    DsActionKind[] v = DsActionKind.values();
    check(v.length==25, "kind count 25");
    for(int i=0;i<19;i++) check(v[i].name().equals(BASE19[i]), "kind "+i+" "+v[i]);
    check(v[19]==DsActionKind.PGM_RELEASE && v[20]==DsActionKind.TORPEDO_RELEASE && v[21]==DsActionKind.ARM_FIRE, "appended three");
    check(v[22]==DsActionKind.SALVO_WAIT && v[23]==DsActionKind.SALVO_OPEN && v[24]==DsActionKind.MINE_DROP, "salvo then mine");
    check(DsActionKind.parse("PGM_RELEASE")==DsActionKind.PGM_RELEASE, "parse PGM");
    check(DsActionKind.parse(" TORPEDO_RELEASE ")==DsActionKind.TORPEDO_RELEASE, "parse trim");
    check(DsActionKind.parse("nope")==null && DsActionKind.parse("")==null, "parse unknown");
  }

  static void resourcesOld(){
    Map<DsActionKind,List<String>> base = new LinkedHashMap<>();
    base.put(DsActionKind.NOSE_GUN_BURST, List.of("WEAPON:NOSE_GUN"));
    base.put(DsActionKind.TAIL_GUN_BURST, List.of("WEAPON:TAIL_GUN"));
    base.put(DsActionKind.HELI_GUN_BURST, List.of("WEAPON:HELI_GUN"));
    base.put(DsActionKind.AAM_CLOSE, List.of("WEAPON:AAM_CLOSE"));
    base.put(DsActionKind.AAM_FAR, List.of("WEAPON:AAM_FAR"));
    base.put(DsActionKind.AGM_FIRE, List.of("WEAPON:AGM"));
    base.put(DsActionKind.COUNTERMEASURE, List.of("COUNTERMEASURE:CHAFF"));
    for(int i=0;i<19;i++){
      DsActionKind k = DsActionKind.valueOf(BASE19[i]);
      List<String> got = DsBlockEmit.resources(k);
      List<String> want = base.getOrDefault(k, List.of("LOCOMOTION"));
      check(got.equals(want), "block emit "+k+" "+got);
    }
  }

  static void resourcesNew(){
    check(DsBrainRuntime.resourcesFor(DsActionKind.PGM_RELEASE,false).equals(DsBlockEmit.resources(DsActionKind.PGM_RELEASE)), "rt PGM");
    check(DsBrainRuntime.resourcesFor(DsActionKind.TORPEDO_RELEASE,false).equals(DsBlockEmit.resources(DsActionKind.TORPEDO_RELEASE)), "rt TORPEDO");
    check(DsBrainRuntime.resourcesFor(DsActionKind.ARM_FIRE,false).equals(DsBlockEmit.resources(DsActionKind.ARM_FIRE)), "rt ARM");
    check(DsBlockEmit.resources(DsActionKind.PGM_RELEASE).equals(List.of("WEAPON:PGM","LOCOMOTION")), "block PGM");
    check(DsBlockEmit.resources(DsActionKind.TORPEDO_RELEASE).equals(List.of("WEAPON:TORPEDO","LOCOMOTION")), "block TORPEDO");
    check(DsBlockEmit.resources(DsActionKind.ARM_FIRE).equals(List.of("WEAPON:ARM")), "block ARM");
    check(DsBrainRuntime.resourcesFor(DsActionKind.MINE_DROP,false).equals(DsBlockEmit.resources(DsActionKind.MINE_DROP)), "rt MINE");
    check(DsBlockEmit.resources(DsActionKind.MINE_DROP).equals(List.of("WEAPON:MINE","LOCOMOTION")), "block MINE");
  }

  static void arbiter(){
    DsActionFrame f;
    f = DsActionArbiter.grant(List.of(
      p("pgm","i1",DsActionKind.PGM_RELEASE,10,0),
      p("fly","i2",DsActionKind.FLIGHT_MANEUVER,10,1)));
    boolean a31 = f.grants("i2", DsActionKind.FLIGHT_MANEUVER) && !f.grants("i1", DsActionKind.PGM_RELEASE);
    if (!a31) System.out.println("FAIL 3.1 granted="+f.granted.size()+" denied="+f.denied.size());

    f = DsActionArbiter.grant(List.of(
      p("arm","i1",DsActionKind.ARM_FIRE,10,0),
      p("fly","i2",DsActionKind.FLIGHT_MANEUVER,10,0)));
    check(f.grants("i1", DsActionKind.ARM_FIRE) && f.grants("i2", DsActionKind.FLIGHT_MANEUVER), "3.2 arm+flight");

    f = DsActionArbiter.grant(List.of(
      p("a1","i1",DsActionKind.ARM_FIRE,10,0),
      p("a2","i2",DsActionKind.ARM_FIRE,10,1)));
    check(f.granted.size()==1 && f.denied.size()==1, "3.3 one arm");

    f = DsActionArbiter.grant(List.of(
      p("cm","i1",DsActionKind.COUNTERMEASURE,10,0),
      p("tor","i2",DsActionKind.TORPEDO_RELEASE,10,0)));
    check(f.grants("i1", DsActionKind.COUNTERMEASURE) && f.grants("i2", DsActionKind.TORPEDO_RELEASE), "3.4 cm+torpedo");

    f = DsActionArbiter.grant(List.of(
      p("pgm","i1",DsActionKind.PGM_RELEASE,10,0),
      p("fly","i1",DsActionKind.FLIGHT_MANEUVER,10,1)));
    boolean a35 = f.grants("i1", DsActionKind.FLIGHT_MANEUVER) && f.granted.size()==1 && f.denied.size()==1;
    if (!a35) System.out.println("FAIL 3.5 grantedKind="+(f.granted.isEmpty()?"none":f.granted.get(0).kind));
    check(a31, "3.1 self-defense first");
    check(a35, "3.5 same instance");
  }

  static void prereq(){
    DsWeaponStock ok = stock(true,1,0);
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,null,DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.NO_WEAPON, "C1 null stock");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,stock(false,5,0),DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.NO_WEAPON, "C1 absent");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,stock(true,0,0),DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.NO_AMMO, "C1 ammo0");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,stock(true,-1,0),DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.UNKNOWN_STOCK, "C1 unknown stock");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.OK, "C1 known ammo");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,stock(true,1,3),DsGuidanceHint.GPS,true,false,false,false,true,false))==DsActionVerdict.COOLDOWN, "C1 cooldown");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.GPS,true,false,false,false,true,true))==DsActionVerdict.SELF_DEFENSE, "C2 pgm self");
    check(DsActionPrereq.check(in(DsActionKind.TORPEDO_RELEASE,ok,DsGuidanceHint.NONE,false,false,false,false,true,true))==DsActionVerdict.SELF_DEFENSE, "C2 torpedo self");
    check(DsActionPrereq.check(in(DsActionKind.ARM_FIRE,ok,DsGuidanceHint.NONE,false,false,false,true,true,true))==DsActionVerdict.OK, "C2 arm self ok");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.GPS,false,false,false,false,true,false))==DsActionVerdict.NEED_FIX_POINT, "C3 gps");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.LASER,true,false,false,false,true,false))==DsActionVerdict.NEED_LASER, "C3 laser");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.TV,true,true,false,false,true,false))==DsActionVerdict.NEED_LOCK, "C3 tv");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.NONE,true,true,true,false,true,false))==DsActionVerdict.NEED_FIX_POINT, "C3 none");
    check(DsActionPrereq.check(in(DsActionKind.PGM_RELEASE,ok,DsGuidanceHint.LASER,false,true,false,false,true,false))==DsActionVerdict.OK, "C3 laser ok");
    check(DsActionPrereq.check(in(DsActionKind.TORPEDO_RELEASE,ok,DsGuidanceHint.NONE,false,false,false,false,false,false))==DsActionVerdict.OUT_OF_ENVELOPE, "C4 envelope");
    check(DsActionPrereq.check(in(DsActionKind.TORPEDO_RELEASE,ok,DsGuidanceHint.NONE,false,false,false,false,true,false))==DsActionVerdict.OK, "C4 ok");
    check(DsActionPrereq.check(in(DsActionKind.ARM_FIRE,ok,DsGuidanceHint.NONE,false,false,false,false,true,false))==DsActionVerdict.NEED_EMITTER, "C5 emitter");
    check(DsActionPrereq.check(in(DsActionKind.ARM_FIRE,ok,DsGuidanceHint.NONE,false,false,false,true,true,false))==DsActionVerdict.OK, "C6 arm ok");
  }
}
'''


def sources_from(v2: Path):
    return [str(p) for p in v2.glob('*.java')] + [str(p) for p in (v2 / 'blocks').glob('*.java')]


def compile_run(v2: Path, harness_text: str, work: Path):
    work.mkdir(parents=True, exist_ok=True)
    test = work / 'Pl004W1Test.java'
    test.write_text(harness_text, encoding='utf-8')
    out = work / 'out'
    out.mkdir(exist_ok=True)
    r = subprocess.run(
        [tool('javac'), '-encoding', 'UTF-8', '-d', str(out), str(test), *sources_from(v2)],
        capture_output=True, text=True)
    if r.returncode != 0:
        return r
    return subprocess.run(
        [tool('java'), '-cp', str(out), 'com.yourname.radaraddon.deadlystrike.v2.Pl004W1Test'],
        capture_output=True, text=True)


def copy_v2(dst: Path):
    shutil.copytree(V2, dst)


def patch(path: Path, old: str, new: str):
    text = path.read_text(encoding='utf-8')
    if old not in text:
        raise SystemExit('patch miss ' + str(path) + ' :: ' + old[:80])
    path.write_text(text.replace(old, new, 1), encoding='utf-8')


def expect_fail(label: str, v2: Path, work: Path):
    r = compile_run(v2, HARNESS, work)
    print('--- DEMO', label, 'exit', r.returncode)
    print((r.stdout or '') + (r.stderr or ''))
    if r.returncode == 0:
        raise SystemExit('demo ' + label + ' unexpectedly passed')


def demos():
    print('===== 验收5 演示（预期失败）=====')
    with tempfile.TemporaryDirectory(prefix='pl004-d1-') as t:
        v2 = Path(t) / 'v2'
        copy_v2(v2)
        patch(v2 / 'DsActionArbiter.java',
              '\t\t\t\t.thenComparingInt(p -> kindOrder(p.kind))\n',
              '')
        expect_fail('no kindOrder', v2, Path(t) / 'w')
    with tempfile.TemporaryDirectory(prefix='pl004-d2-') as t:
        v2 = Path(t) / 'v2'
        copy_v2(v2)
        patch(v2 / 'DsBrainRuntime.java',
              'case PGM_RELEASE -> List.of("WEAPON:PGM", "LOCOMOTION");',
              'case PGM_RELEASE -> List.of("WEAPON:PGM");')
        patch(v2 / 'blocks' / 'DsBlockEmit.java',
              'case PGM_RELEASE -> List.of("WEAPON:PGM", "LOCOMOTION");',
              'case PGM_RELEASE -> List.of("WEAPON:PGM");')
        expect_fail('pgm no locomotion', v2, Path(t) / 'w')
    with tempfile.TemporaryDirectory(prefix='pl004-d3-') as t:
        v2 = Path(t) / 'v2'
        copy_v2(v2)
        patch(v2 / 'DsActionPrereq.java',
              'if (in.selfDefenseActive() && (kind == DsActionKind.PGM_RELEASE || kind == DsActionKind.TORPEDO_RELEASE)) {\n'
              '\t\t\treturn DsActionVerdict.SELF_DEFENSE;\n'
              '\t\t}\n',
              '')
        expect_fail('no C2 self-defense', v2, Path(t) / 'w')
    with tempfile.TemporaryDirectory(prefix='pl004-d4-') as t:
        v2 = Path(t) / 'v2'
        copy_v2(v2)
        patch(v2 / 'DsActionPrereq.java',
              'if (stock.ammo == 0) return DsActionVerdict.NO_AMMO;',
              'if (stock.ammo <= 0) return DsActionVerdict.NO_AMMO;')
        expect_fail('unknown treated as unlimited', v2, Path(t) / 'w')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    if not args.no_demo:
        demos()
    with tempfile.TemporaryDirectory(prefix='pl004-w1-') as t:
        r = compile_run(V2, HARNESS, Path(t))
        print(r.stdout)
        if r.returncode != 0:
            print(r.stderr)
            raise SystemExit('harness failed')
        if 'PASS' not in (r.stdout or ''):
            raise SystemExit('missing PASS')


if __name__ == '__main__':
    main()
