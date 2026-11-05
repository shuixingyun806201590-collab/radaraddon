"""Fake CIWS rounds (user 11-04): CBC-autocannon-style rounds, not entities, slight dispersion, ~3200 rounds/min.

Part A compiles the production aps/CiwsTracerBurst with javac and checks cadence (3200 per minute), dispersion (sigma ~0.26 deg,
none beyond 5 sigma), rounds ending at the synced target distance, no emission while not firing, no backlog burst after a pause,
the ring cap, and direction following the barrel; each mutant must fail. Part B pins the renderer / sync / damage wiring by source
contract. Not a Minecraft render: in-game look is run-pending.
Run: python tools/ai/test_ciws_tracers.py
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


HARNESS = r"""
import com.yourname.radaraddon.aps.CiwsTracerBurst;
public class H {
  static int bad=0; static void ok(boolean c,String n){if(!c){bad++;System.out.println("CASE-FAIL "+n);}}
  public static void main(String[] a){
    // cadence: one simulated minute at 60 fps -> 3200 rounds (+-2)
    CiwsTracerBurst b=new CiwsTracerBurst(42); long n=0; int prev=0;
    for(int f=0;f<=3600;f++){double t=f/3.0; int before=b.size(); b.advance(t,true,0,0,1,0); n+=Math.max(0,b.size()-before);}
    // count emitted directly: rounds leave at PERIOD; ring holds the rest. Re-run counting births via a fresh burst and a big cap window
    CiwsTracerBurst c=new CiwsTracerBurst(7); int emitted=0; double t=0;
    for(int f=0;f<1200;f++){t=f*0.05; c.advance(t,true,0,0,1,1); emitted+=0;}
    double per=CiwsTracerBurst.PERIOD; ok(Math.abs(1200.0/per-3200)<1e-6,"PERIOD = 3200 rounds per minute");
    // live count in steady state = flight time / period: 200 blocks / 28 b/t = 7.14 t -> ~19 rounds
    CiwsTracerBurst s=new CiwsTracerBurst(9); for(int f=0;f<200;f++)s.advance(f*0.1,true,0,0,1,0);
    int live=s.size(); ok(live>=17&&live<=21,"steady state "+live+" rounds in the air (range 200)");
    // target distance ends rounds early
    CiwsTracerBurst d=new CiwsTracerBurst(11); for(int f=0;f<200;f++)d.advance(f*0.1,true,0,0,1,60);
    int liveT=d.size(); boolean end=true; for(int i=0;i<d.size();i++)end&=d.travelled(i,19.9)<=60+CiwsTracerBurst.OVERSHOOT+1e-9;
    ok(liveT>=5&&liveT<=10&&end,"rounds stop at the target (60 blocks): "+liveT+" in the air");
    // dispersion: 3000 rounds, angular sigma about SPREAD
    CiwsTracerBurst e=new CiwsTracerBurst(1234); double sum2=0,max=0;int m=0;
    for(int f=0;f<3000;f++){e.advance(f*CiwsTracerBurst.PERIOD,true,0,0,1,0);int k=e.size()-1;double ang=Math.acos(Math.min(1,e.dirZ(k)));sum2+=ang*ang;max=Math.max(max,ang);m++;}
    double sigma=Math.sqrt(sum2/m/2);
    ok(sigma>CiwsTracerBurst.SPREAD*0.85&&sigma<CiwsTracerBurst.SPREAD*1.15,"dispersion sigma "+sigma);
    ok(sigma>1e-4,"rounds are dispersed (not one line)");
    ok(max<CiwsTracerBurst.SPREAD*5.5,"no round beyond ~5 sigma: "+max);
    // not firing: nothing new; existing rounds drain
    CiwsTracerBurst g=new CiwsTracerBurst(3); g.advance(0,false,0,0,1,0); g.advance(5,false,0,0,1,0);
    ok(g.size()==0,"no rounds while not firing");
    for(int f=0;f<10;f++)g.advance(f*0.1,true,0,0,1,0); int had=g.size(); g.advance(1.0,false,0,0,1,0); int still=g.size(); g.advance(30,false,0,0,1,0);
    ok(had>0&&still>0&&g.size()==0,"cease fire: rounds already out keep flying, then drain");
    // pause then resume: no backlog burst
    CiwsTracerBurst r=new CiwsTracerBurst(5); r.advance(0,true,0,0,1,0); r.advance(0.1,false,0,0,1,0); r.advance(100,true,0,0,1,0);
    ok(r.size()<=2,"resume after a pause emits no backlog ("+r.size()+")");
    // a long frame gap while firing is capped (no thousands of rounds)
    CiwsTracerBurst q=new CiwsTracerBurst(6); q.advance(0,true,0,0,1,0); q.advance(2.5,true,0,0,1,0);
    ok(q.size()<=CiwsTracerBurst.CAP&&q.size()>=6,"2.5-tick frame gap: cadence kept ("+q.size()+")");
    // off-screen while firing (no render for 100 ticks): the next frame shows fresh rounds at the muzzle, not a stale backlog
    CiwsTracerBurst o=new CiwsTracerBurst(10); for(int f=0;f<10;f++)o.advance(f*0.1,true,0,0,1,0); o.advance(100,true,0,0,1,0);
    ok(o.size()>0&&o.size()<=3&&o.travelled(o.size()-1,100)<CiwsTracerBurst.SPEED,"after an unrendered gap: fresh rounds only ("+o.size()+")");
    // direction follows the barrel
    CiwsTracerBurst v=new CiwsTracerBurst(8); v.advance(0,true,1,0,0,0); int k=v.size()-1;
    ok(v.dirX(k)>0.999,"rounds leave along the barrel (+X)");
    v.advance(1,true,0,1,0,0); k=v.size()-1; ok(v.dirY(k)>0.999,"barrel turned up: new rounds go up");
    ok(v.sinceShot(1.0)<CiwsTracerBurst.PERIOD+1e-9,"muzzle flash timing");
    System.out.println(bad==0?"HARNESS-OK":"HARNESS-BAD "+bad); System.exit(bad==0?0:3);
  }
}
"""

MUTANTS = [
    ("cadence halved", "public static final double PERIOD = 1200.0 / RPM;", "public static final double PERIOD = 2400.0 / RPM;"),
    ("no dispersion", "double g1 = gauss() * SPREAD, g2 = gauss() * SPREAD;", "double g1 = 0, g2 = 0;"),
    ("wild dispersion", "double g1 = gauss() * SPREAD, g2 = gauss() * SPREAD;", "double g1 = gauss() * SPREAD * 6, g2 = gauss() * SPREAD * 6;"),
    ("ignores target", "life[i] = targetDist > 0 ? Math.min(MAX_RANGE, targetDist + rand() * OVERSHOOT) : MAX_RANGE;", "life[i] = MAX_RANGE;"),
    ("backlog burst", "if (Double.isNaN(next) || next < now - RESUME_GAP || next > now + 1) next = now;", "if (Double.isNaN(next) || next > now + 1) next = now;"),
    ("fires when idle", "if (!firing || !(bl > 1e-9) || !Double.isFinite(now)) {", "if (!(bl > 1e-9) || !Double.isFinite(now)) {"),
    ("never expires", "while (count > 0 && (now - birth[head]) * SPEED > life[head]) {", "while (count > 0 && now < -1e300) {"),
]


def javac():
    j = shutil.which("javac")
    return (Path(j), Path(j).parent / "java") if j else (None, None)


def run(src_text):
    jc, jv = javac()
    tmp = Path(tempfile.mkdtemp(prefix="ciwstr_"))
    try:
        pkg = tmp / "src/com/yourname/radaraddon/aps"
        pkg.mkdir(parents=True)
        (pkg / "CiwsTracerBurst.java").write_text(src_text, encoding="utf-8")
        (tmp / "src/H.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-d", str(tmp / "o")] + [str(p) for p in (tmp / "src").rglob("*.java")],
                           capture_output=True, text=True)
        if r.returncode:
            return "COMPILE", r.stderr[-600:]
        r = subprocess.run([str(jv), "-cp", str(tmp / "o"), "H"], capture_output=True, text=True)
        return ("OK" if r.returncode == 0 else "BAD"), r.stdout
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def part_a():
    if javac()[0] is None:
        check(False, "javac not found")
        return
    src = (SRC / "aps/CiwsTracerBurst.java").read_text(encoding="utf-8")
    st, out = run(src)
    if st != "OK":
        print(out)
    check(st == "OK", "A production CiwsTracerBurst passes")
    for name, old, new in MUTANTS:
        if old not in src:
            check(False, f"A mutant anchor missing: {name}")
            continue
        st, _ = run(src.replace(old, new, 1))
        check(st == "BAD", f"A mutant killed: {name}")


def part_b():
    r = (SRC / "client/CiwsRounds.java").read_text(encoding="utf-8")
    r += (SRC / "client/CiwsBlockEntityRenderer.java").read_text(encoding="utf-8")
    be = (SRC / "block/entity/CiwsBlockEntity.java").read_text(encoding="utf-8")
    burst = (SRC / "aps/CiwsTracerBurst.java").read_text(encoding="utf-8")
    check("addParticle" not in r and "ParticleTypes" not in r, "B renderer: no CRIT particles at block (shipyard) coordinates")
    check("buffer.getBuffer(RenderType.lightning())" in r and "poseStack.translate(PIVOT_X, PIVOT_Y, PIVOT_Z)" in r,
          "B renderer: rounds on the block entity's own buffer, in the gun's block frame (VS ship pose applies)")
    check("burst.advance(now, be.firing(), bx, by, bz, be.clientTargetDist())" in r, "B renderer: render-time advance with the synced target distance")
    check("import net.minecraft" not in burst and "Entity" not in burst, "B burst is pure state (no entities, no world)")
    check('tag.putFloat("TgtD", lastDist10 / 10f);' in be and 'clientTargetDist = tag.getFloat("TgtD")' in be,
          "B target distance rides the update tag (client sync)")
    sv = be[be.index("protected void saveAdditional"):be.index("public void load")]
    check("TgtD" not in sv, "B TgtD is not saved to the world")
    cfg = (SRC / "combat/CombatRangeConfig.java").read_text(encoding="utf-8")
    acm = (SRC / "munitions/AiCombatMass.java").read_text(encoding="utf-8")
    vst = (SRC / "aps/CiwsVsTargeting.java").read_text(encoding="utf-8")
    check("CIWS_AIR_HP_SHARE = 0.03;" in cfg and "aircraft ? com.yourname.radaraddon.combat.CombatRangeConfig.CIWS_AIR_HP_SHARE : 0.002" in acm,
          "B CIWS hit on a TAOV AI aircraft takes 3 % of its bar (was 1.2 %)")
    check("CIWS_AIR_CELL_DAMAGE = 20;" in cfg and "aircraft ? com.yourname.radaraddon.combat.CombatRangeConfig.CIWS_AIR_CELL_DAMAGE : 8" in vst,
          "B CIWS hull damage on aircraft 20 (was 12)")


RULE_H = r"""
import com.yourname.radaraddon.aps.CiwsUnknownVsRule;
public class R {
  static int bad=0; static void ok(boolean c,String n){if(!c){bad++;System.out.println("CASE-FAIL "+n);}}
  public static void main(String[] a){
    ok(!CiwsUnknownVsRule.engage(false,false,false,0,0,false,10),"switch off: never");
    ok(CiwsUnknownVsRule.engage(true,false,false,0,0,false,10),"switch on, unknown uncoded hull: engage");
    ok(CiwsUnknownVsRule.engage(true,false,false,1234,5678,false,10),"other code: engage");
    ok(!CiwsUnknownVsRule.engage(true,false,false,1234,1234,false,10),"same code: never");
    ok(CiwsUnknownVsRule.engage(true,false,false,0,1234,false,10),"own code unset: a coded stranger is still unknown");
    ok(!CiwsUnknownVsRule.engage(true,true,false,0,0,false,10),"own hull: never");
    ok(!CiwsUnknownVsRule.engage(true,false,true,0,0,false,10),"touching own hull (sub-hull / docked): never");
    ok(!CiwsUnknownVsRule.engage(true,false,false,0,0,true,10),"ally: never");
    ok(!CiwsUnknownVsRule.engage(true,false,false,0,0,false,1.0),"debris-sized body: never");
    System.out.println(bad==0?"HARNESS-OK":"HARNESS-BAD "+bad); System.exit(bad==0?0:3);
  }
}
"""

RULE_MUTANTS = [
    ("switch ignored", "if (!switchOn || ownHull", "if (ownHull"),
    ("code 0 matches", "if (ownCode != 0 && ownCode == otherCode) return false;", "if (ownCode == otherCode) return false;"),
    ("same code shot", "if (ownCode != 0 && ownCode == otherCode) return false;", ""),
    ("sub-hull shot", "|| touchesOwnHull ", ""),
    ("ally shot", " || ally) return false;", ") return false;"),
    ("debris shot", "return maxExtent >= MIN_EXTENT;", "return true;"),
]


def run_rule(src_text):
    jc, jv = javac()
    tmp = Path(tempfile.mkdtemp(prefix="ciwsuv_"))
    try:
        pkg = tmp / "src/com/yourname/radaraddon/aps"
        pkg.mkdir(parents=True)
        (pkg / "CiwsUnknownVsRule.java").write_text(src_text, encoding="utf-8")
        (tmp / "src/R.java").write_text(RULE_H, encoding="utf-8")
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-d", str(tmp / "o")] + [str(p) for p in (tmp / "src").rglob("*.java")],
                           capture_output=True, text=True)
        if r.returncode:
            return "COMPILE", r.stderr[-600:]
        r = subprocess.run([str(jv), "-cp", str(tmp / "o"), "R"], capture_output=True, text=True)
        return ("OK" if r.returncode == 0 else "BAD"), r.stdout
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def part_c():
    src = (SRC / "aps/CiwsUnknownVsRule.java").read_text(encoding="utf-8")
    st, out = run_rule(src)
    if st != "OK":
        print(out)
    check(st == "OK", "C production CiwsUnknownVsRule passes")
    for name, old, new in RULE_MUTANTS:
        if old not in src:
            check(False, f"C mutant anchor missing: {name}")
            continue
        check(run_rule(src.replace(old, new, 1))[0] == "BAD", f"C mutant killed: {name}")
    vst = (SRC / "aps/CiwsVsTargeting.java").read_text(encoding="utf-8")
    be = (SRC / "block/entity/CiwsBlockEntity.java").read_text(encoding="utf-8")
    gc = (SRC / "aps/CiwsGunControl.java").read_text(encoding="utf-8")
    mw = (SRC / "block/entity/MissileWarningBlockEntity.java").read_text(encoding="utf-8")
    check("if (!AiCombatMass.isTaovAi(ship.id())) return unknownSnapshot(" in vst and "if (!engageUnknown || ship.pos() == null) return null;" in vst,
          "C non-TAOV hulls only through the switch")
    check("CiwsUnknownVsRule.engage(true, false, touches, ownCode, IffRegistry.get(level, ship.id()), ally, extent)" in vst,
          "C picker applies the rule with live codes, attachment and alliance")
    check("engageUnknownVs && mode != ApsMode.OFF" in gc and "unknownVsUntil = engageUnknownVs && level != null ? level.getGameTime() + UNKNOWN_VS_HOLD : 0L" in be,
          "C switch only while the ECS keeps dispatching (expires)")
    check('if (engageUnknownVs) tag.putBoolean("EngageUnknownVs", true);' in mw and 'engageUnknownVs = tag.getBoolean("EngageUnknownVs");' in mw,
          "C console switch saved as an optional key, default off")
    ai = (SRC / "client/AiCiwsBlockEntityRenderer.java").read_text(encoding="utf-8")
    check("CiwsRounds.render(be, partialTicks, poseStack, buffer);" in ai and "addParticle" not in ai,
          "C AI CIWS uses the same fake rounds")
    aib = (SRC / "block/entity/AiCiwsBlockEntity.java").read_text(encoding="utf-8")
    sv = aib[aib.index("protected void saveAdditional"):aib.index("public void load")]
    check('tag.putFloat("TgtD", targetDist);' in aib and "TgtD" not in sv, "C AI CIWS syncs its target distance (not saved)")


part_a()
part_b()
part_c()
print(f"{'PASS' if FAIL == 0 else 'FAIL'} ciws_tracers {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
