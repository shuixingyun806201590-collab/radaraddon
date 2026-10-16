"""PL004-W2 acceptance 1: compile the real TorpedoDropEnvelope / DropVerdict / TorpedoAirborne /
TorpedoWaterEntry (no Minecraft types) and check the drop envelope, the airborne rule and the
water-entry rule, including exact-threshold cases. Each threshold demo mutates one constant and
must make the matching case fail."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TORP = ROOT / 'src/main/java/com/yourname/radaraddon/torpedo'
REAL = ['TorpedoDropEnvelope', 'DropVerdict', 'TorpedoAirborne', 'TorpedoWaterEntry']


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


PROBE = r'''
import com.yourname.radaraddon.torpedo.*;
public class EnvelopeProbe {
  static int n;
  static void ok(boolean b, String s){ n++; if(!b) throw new AssertionError(s); }
  static DropVerdict ev(double alt,double spd,double pitch,double water){ return TorpedoDropEnvelope.evaluate(alt,spd,pitch,water); }
  static double[] atIncidence(double deg,double speed){ double r=Math.toRadians(deg); return new double[]{Math.sin(r)*speed,-Math.cos(r)*speed,0}; }
  static TorpedoWaterEntry entry(double[] v,int skips){ return TorpedoDropEnvelope.classifyEntry(v[0],v[1],v[2],skips); }
  public static void main(String[] a){
    // five verdicts, one plain example each
    ok(ev(30,1.0,0,10)==DropVerdict.OK,"plain drop is OK");
    ok(ev(120,1.0,0,0)==DropVerdict.TOO_HIGH,"120 high is TOO_HIGH");
    ok(ev(30,2.5,0,0)==DropVerdict.TOO_FAST,"2.5 b/t is TOO_FAST");
    ok(ev(30,1.0,-40,0)==DropVerdict.TOO_STEEP,"40 deg dive is TOO_STEEP");
    ok(ev(Double.NaN,1.0,0,Double.NaN)==DropVerdict.NO_WATER_AHEAD,"no water is NO_WATER_AHEAD");
    // exact thresholds are OK, a little past is the matching refusal
    ok(ev(60.0,1.0,0,0)==DropVerdict.OK,"altitude exactly 60 is OK");
    ok(ev(60.01,1.0,0,0)==DropVerdict.TOO_HIGH,"altitude 60.01 is TOO_HIGH");
    ok(ev(30,1.8,0,0)==DropVerdict.OK,"speed exactly 1.8 is OK");
    ok(ev(30,1.81,0,0)==DropVerdict.TOO_FAST,"speed 1.81 is TOO_FAST");
    ok(ev(30,1.0,15.0,0)==DropVerdict.OK,"pitch exactly +15 is OK");
    ok(ev(30,1.0,-15.0,0)==DropVerdict.OK,"pitch exactly -15 is OK");
    ok(ev(30,1.0,15.01,0)==DropVerdict.TOO_STEEP,"pitch 15.01 is TOO_STEEP");
    ok(ev(30,1.0,-15.01,0)==DropVerdict.TOO_STEEP,"pitch -15.01 is TOO_STEEP");
    ok(ev(30,1.0,0,40.0)==DropVerdict.OK,"water exactly 40 ahead is OK");
    ok(ev(30,1.0,0,40.01)==DropVerdict.NO_WATER_AHEAD,"water 40.01 ahead is NO_WATER_AHEAD");
    ok(ev(Double.NaN,1.0,0,5)==DropVerdict.NO_WATER_AHEAD,"no surface height means no water");
    // order: no water wins over the rest; then height before speed before pitch
    ok(ev(Double.NaN,9,90,Double.NaN)==DropVerdict.NO_WATER_AHEAD,"no water reported first");
    ok(ev(120,9,90,0)==DropVerdict.TOO_HIGH,"height reported before speed");
    ok(ev(30,9,90,0)==DropVerdict.TOO_FAST,"speed reported before pitch");
    // pitch of the final initial velocity
    ok(Math.abs(TorpedoDropEnvelope.pitchDeg(1,0,0))<1e-9,"level velocity has pitch 0");
    ok(Math.abs(TorpedoDropEnvelope.pitchDeg(1,-1,0)+45)<1e-9,"45 deg dive is -45");
    ok(TorpedoDropEnvelope.pitchDeg(0,0,0)==0,"zero speed has pitch 0");
    // refusal text carries the verdict name (chat and log grep for it)
    ok(TorpedoDropEnvelope.describe(DropVerdict.TOO_HIGH,120,1,0,0).startsWith("TOO_HIGH"),"TOO_HIGH text");
    ok(TorpedoDropEnvelope.describe(DropVerdict.NO_WATER_AHEAD,Double.NaN,1,0,Double.NaN).startsWith("NO_WATER_AHEAD"),"NO_WATER text");
    ok(TorpedoDropEnvelope.describe(DropVerdict.TOO_FAST,30,2,0,0).startsWith("TOO_FAST"),"TOO_FAST text");
    ok(TorpedoDropEnvelope.describe(DropVerdict.TOO_STEEP,30,1,40,0).startsWith("TOO_STEEP"),"TOO_STEEP text");

    // airborne: hull bottom 2 above water -> true, 1.9 -> false, no water -> true, not on a ship -> false
    ok(TorpedoAirborne.isAirborne(65.0,63.0),"hull 2.0 above water is airborne");
    ok(!TorpedoAirborne.isAirborne(64.9,63.0),"hull 1.9 above water is not airborne");
    ok(!TorpedoAirborne.isAirborne(62.0,63.0),"hull in the water is not airborne");
    ok(TorpedoAirborne.isAirborne(65.0,Double.NaN),"no water below is airborne (envelope refuses)");
    ok(!TorpedoAirborne.isAirborne(Double.NaN,63.0),"tube not on a ship is never airborne");
    ok(!TorpedoAirborne.isAirborne(Double.NaN,Double.NaN),"shore tube without water is still not airborne");

    // water entry: normal, broken by speed, skip by incidence, skip count limit
    ok(entry(new double[]{1.0,-1.0,0},0)==TorpedoWaterEntry.NORMAL,"45 deg at 1.4 enters normally");
    ok(entry(new double[]{0,-2.5,0},0)==TorpedoWaterEntry.NORMAL,"speed exactly 2.5 enters normally");
    ok(entry(new double[]{0,-2.51,0},0)==TorpedoWaterEntry.BROKEN,"speed 2.51 breaks");
    ok(entry(atIncidence(69.9,1.5),0)==TorpedoWaterEntry.NORMAL,"incidence 69.9 enters normally");
    ok(entry(atIncidence(70.1,1.5),0)==TorpedoWaterEntry.SKIP,"incidence 70.1 skips");
    ok(entry(atIncidence(85,3.0),0)==TorpedoWaterEntry.BROKEN,"too fast wins over skip");
    ok(entry(atIncidence(80,1.5),2)==TorpedoWaterEntry.SKIP,"third skip still skips");
    ok(entry(atIncidence(80,1.5),3)==TorpedoWaterEntry.BROKEN,"skip after MAX_SKIPS breaks");
    ok(entry(new double[]{Double.NaN,-1,0},0)==TorpedoWaterEntry.BROKEN,"non-finite entry breaks");
    ok(TorpedoDropEnvelope.skipVy(-1.0)==0.5,"skip: vertical speed reversed and halved");
    ok(Math.abs(TorpedoDropEnvelope.incidenceDeg(0,-1,0))<1e-9,"straight down is incidence 0");

    // phase rules
    ok(TorpedoAirborne.gateOpen(false,false,0,0,25),"sea torpedo gate always open");
    ok(!TorpedoAirborne.gateOpen(true,false,500,0,25),"air torpedo never armed before water entry");
    ok(!TorpedoAirborne.gateOpen(true,true,124,100,25),"24 ticks after entry not armed");
    ok(TorpedoAirborne.gateOpen(true,true,125,100,25),"25 ticks after entry armed");
    ok(TorpedoAirborne.straightRun(139,100),"39 ticks after entry still straight");
    ok(!TorpedoAirborne.straightRun(140,100),"40 ticks after entry homing allowed");
    ok(!TorpedoAirborne.lifeOver(1299,100,1200),"life counts from entry (1199)");
    ok(TorpedoAirborne.lifeOver(1300,100,1200),"life over 1200 ticks after entry");
    ok(!TorpedoAirborne.dryOver(199),"dry 199 ok");
    ok(TorpedoAirborne.dryOver(200),"dry 200 over");
    ok(TorpedoAirborne.entryEdge(false,true)&&!TorpedoAirborne.entryEdge(true,true)&&!TorpedoAirborne.entryEdge(false,false),"dry-to-wet edge only");
    System.out.println("torpedo envelope assertions: "+n+" passed");
  }
}
'''


def build_and_run(sources: dict, javac: str, java: str, capture=False):
    with tempfile.TemporaryDirectory(prefix='torp-env-') as tmp:
        work = Path(tmp)
        files = []
        for rel, text in sources.items():
            path = work / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            files.append(str(path))
        subprocess.run([javac, '--release', '17', '-encoding', 'UTF-8', '-d', str(work / 'out'), *files], check=True)
        return subprocess.run([java, '-cp', str(work / 'out'), 'EnvelopeProbe'], capture_output=capture, text=True,
                              check=not capture)


def real_sources():
    src = {'com/yourname/radaraddon/torpedo/' + n + '.java': (TORP / (n + '.java')).read_text(encoding='utf-8') for n in REAL}
    src['EnvelopeProbe.java'] = PROBE
    return src


DEMOS = [
    ('altitude threshold 60 -> 65', 'TorpedoDropEnvelope', 'MAX_ALTITUDE = 60.0;', 'MAX_ALTITUDE = 65.0;', 'altitude 60.01'),
    ('speed threshold 1.8 -> 2.0', 'TorpedoDropEnvelope', 'MAX_SPEED = 1.8;', 'MAX_SPEED = 2.0;', 'speed 1.81'),
    ('pitch threshold 15 -> 20', 'TorpedoDropEnvelope', 'MAX_PITCH_DEG = 15.0;', 'MAX_PITCH_DEG = 20.0;', 'pitch 15.01'),
    ('water ahead 40 -> 30', 'TorpedoDropEnvelope', 'WATER_AHEAD_MAX = 40.0;', 'WATER_AHEAD_MAX = 30.0;', 'water exactly 40'),
    ('airborne gap 2 -> 1.5', 'TorpedoAirborne', 'AIR_GAP = 2.0;', 'AIR_GAP = 1.5;', 'hull 1.9'),
    ('break speed 2.5 -> 2.6', 'TorpedoDropEnvelope', 'BREAK_SPEED = 2.5;', 'BREAK_SPEED = 2.6;', 'speed 2.51'),
    ('skip angle 70 -> 75', 'TorpedoDropEnvelope', 'SKIP_INCIDENCE_DEG = 70.0;', 'SKIP_INCIDENCE_DEG = 75.0;', 'incidence 70.1'),
]


def main():
    javac, java = tool('javac'), tool('java')
    build_and_run(real_sources(), javac, java)
    for label, cls, old, new, expect in DEMOS:
        src = real_sources()
        key = 'com/yourname/radaraddon/torpedo/' + cls + '.java'
        if src[key].count(old) != 1:
            raise SystemExit('demo anchor missing: ' + label)
        src[key] = src[key].replace(old, new)
        run = build_and_run(src, javac, java, capture=True)
        out = (run.stderr or '') + (run.stdout or '')
        if run.returncode == 0:
            raise SystemExit('demo unexpectedly passed: ' + label)
        if expect not in out:
            raise SystemExit('demo failed on the wrong case: ' + label + '\n' + out[-600:])
        line = next((l for l in out.splitlines() if 'AssertionError' in l), out.strip().splitlines()[-1])
        print('demo (' + label + ') fails as expected:', line.strip())


if __name__ == '__main__':
    main()
