"""EW-10 pure-function checks. Compiles the real stress classes, never stubs of them.

--demo count    patches compare() to size-only and expects the same-count different-id case to fail
--demo exclusive patches state counting to non-exclusive and expects the dud-only case to fail
"""
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PKG = ROOT / "src/main/java/com/yourname/radaraddon/munition/stress"
PURE = [
    "MunitionSalvoShot.java",
    "MunitionSalvoPlan.java",
    "MunitionStatRow.java",
    "MunitionStatCounts.java",
    "MunitionStatLine.java",
    "MunitionSaveRow.java",
    "MunitionSaveResult.java",
    "MunitionSaveCheck.java",
]
def jdk_bins():
    suffix = ".exe" if os.name == "nt" else ""
    jdk = None
    if "--jdk" in sys.argv:
        i = sys.argv.index("--jdk")
        if i + 1 < len(sys.argv):
            jdk = sys.argv[i + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    if jdk:
        javac = Path(jdk) / "bin" / ("javac" + suffix)
        java = Path(jdk) / "bin" / ("java" + suffix)
        if javac.is_file() and java.is_file():
            return str(javac), str(java)
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        raise SystemExit("No javac found; supply --jdk pointing to JDK 17 or set JAVA_HOME")
    return javac, java

HARNESS = r"""
import com.yourname.radaraddon.munition.stress.*;
import java.util.*;
public class Ew10Harness {
  static int n;
  static void check(boolean b, String m) { if (!b) throw new AssertionError(m); n++; }
  static double axis(MunitionSalvoShot s, double ox, double oy, double oz, double ux, double uy, double uz) {
    double px = s.x()-ox, py = s.y()-oy, pz = s.z()-oz;
    double cx = py*uz - pz*uy, cy = pz*ux - px*uz, cz = px*uy - py*ux;
    return Math.sqrt(cx*cx+cy*cy+cz*cz);
  }
  static double speed(MunitionSalvoShot s) { return Math.sqrt(s.vx()*s.vx()+s.vy()*s.vy()+s.vz()*s.vz()); }
  static boolean same(MunitionSalvoShot a, MunitionSalvoShot b) {
    return a.kind()==b.kind() && bits(a.x(),b.x()) && bits(a.y(),b.y()) && bits(a.z(),b.z())
      && bits(a.vx(),b.vx()) && bits(a.vy(),b.vy()) && bits(a.vz(),b.vz());
  }
  static boolean bits(double a, double b) { return Double.doubleToRawLongBits(a)==Double.doubleToRawLongBits(b); }
  static void throwsIae(Runnable r, String m) {
    boolean threw=false;
    try { r.run(); } catch (IllegalArgumentException e) { threw=true; }
    check(threw, m);
  }
  static MunitionSaveRow row(String id, double px, long gen) {
    return new MunitionSaveRow("minecraft:overworld", UUID.fromString(id), 1, gen, px, 2, 3, 4, 5, 6, 7.5, 8.25, 0, false);
  }
  public static void main(String[] args) {
    double ox=10, oy=80, oz=-4, lx=0, ly=0, lz=1;
    int[] one = {1};
    List<MunitionSalvoShot> a = MunitionSalvoPlan.plan(ox,oy,oz,lx,ly,lz, one, 500, 8, 60, 1001L);
    List<MunitionSalvoShot> b = MunitionSalvoPlan.plan(ox,oy,oz,lx,ly,lz, one, 500, 8, 60, 1001L);
    check(a.size()==500, "count 500");
    check(a.size()==b.size(), "same seed size");
    for (int i=0;i<a.size();i++) check(same(a.get(i), b.get(i)), "same seed shot "+i);
    List<MunitionSalvoShot> other = MunitionSalvoPlan.plan(ox,oy,oz,lx,ly,lz, one, 500, 8, 60, 1002L);
    boolean differ=false;
    for (int i=0;i<a.size();i++) if (!same(a.get(i), other.get(i))) differ=true;
    check(differ, "different seed");
    for (MunitionSalvoShot s: a) {
      check(axis(s, ox, oy, oz, 0, 0, 1) <= 8+1e-9, "spread");
      check(Math.abs(speed(s)-60) <= 1e-9, "speed");
    }
    double len = Math.sqrt(3);
    List<MunitionSalvoShot> tilt = MunitionSalvoPlan.plan(0,0,0, 1,1,1, one, 20, 4, 10, 7L);
    for (MunitionSalvoShot s: tilt) {
      check(axis(s, 0,0,0, 1/len,1/len,1/len) <= 4+1e-9, "tilt spread");
      check(Math.abs(speed(s)-10) <= 1e-9, "tilt speed");
    }
    int[] mix = {0,1,2,3,4};
    List<MunitionSalvoShot> mixed = MunitionSalvoPlan.plan(0,0,0, 0,0,1, mix, 7, 1, 1, 3L);
    int[] expect = {0,1,2,3,4,0,1};
    for (int i=0;i<expect.length;i++) check(mixed.get(i).kind()==expect[i], "mix "+i);
    throwsIae(() -> MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 0, 1, 1, 1L), "count 0");
    throwsIae(() -> MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 501, 1, 1, 1L), "count 501");
    throwsIae(() -> MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 1, 65, 1, 1L), "spread 65");
    throwsIae(() -> MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 1, 1, 401, 1L), "speed 401");
    check(MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 1, 0, 0, 1L).size()==1, "bounds low");
    check(MunitionSalvoPlan.plan(0,0,0,0,0,1, one, 1, 64, 400, 1L).size()==1, "bounds high");

    List<MunitionStatRow> rows = List.of(
      new MunitionStatRow(0, true, true, true, true),
      new MunitionStatRow(1, false, true, false, false),
      new MunitionStatRow(2, false, false, true, false),
      new MunitionStatRow(3, false, false, false, false),
      new MunitionStatRow(5, false, false, false, false));
    MunitionStatCounts c = MunitionStatLine.count(rows);
    check(c.dud()==1 && c.waitEvent()==1 && c.waitTerrain()==1 && c.flying()==2, "dud exclusive");
    check(c.k0()+c.k1()+c.k2()+c.k3()+c.k4()+c.k5()==c.total(), "kinds sum");
    check(c.flying()+c.waitTerrain()+c.waitEvent()+c.dud()==c.total(), "states sum");
    check(c.virtual()==1 && c.total()==5 && c.k0()==1 && c.k5()==1 && c.k4()==0, "buckets");
    String line = MunitionStatLine.line(42, "minecraft:overworld", c, 3, 4, 5, 6, 1.5, 2.25, 0, 10, 7, 8, 9, 10, 11, 12, 13);
    String want = "MUNSTAT t=42 dim=minecraft:overworld total=5 k0=1 k1=1 k2=1 k3=1 k4=0 k5=1 flying=2 waitTerrain=1 waitEvent=1 dud=1 virtual=1 quarantine=3 tickets=4 ticketsPending=5 ticketsRejected=6 rtP50=1.500 rtP95=2.250 srvP50=0.000 srvP95=10.000 srvOver50=7 impacts=8 waitTimeouts=9 eventTimeouts=10 invalid=11 salvoQueued=12 salvoFailed=13";
    check(line.equals(want), "line text");

    String idA = "00000000-0000-0000-0000-00000000000a";
    String idB = "00000000-0000-0000-0000-00000000000b";
    MunitionSaveRow ra = row(idA, 1, 2);
    MunitionSaveRow rb = row(idB, 1, 2);
    MunitionSaveRow raNext = row(idA, 1, 3);
    MunitionSaveRow rbNext = row(idB, 1, 3);
    MunitionSaveResult same = MunitionSaveCheck.compare(List.of(ra, rb), List.of(raNext, rbNext));
    check(same.matched()==2 && same.missing()==0 && same.extra()==0 && same.changed()==0
      && same.generationNotNewer()==0 && same.duplicate()==0 && same.before()==2 && same.after()==2, "identical");
    MunitionSaveResult miss = MunitionSaveCheck.compare(List.of(ra, rb), List.of(ra));
    check(miss.missing()==1, "missing");
    MunitionSaveResult extra = MunitionSaveCheck.compare(List.of(ra), List.of(ra, rb));
    check(extra.extra()==1, "extra");
    MunitionSaveResult swapped = MunitionSaveCheck.compare(List.of(ra), List.of(rb));
    check(swapped.before()==1 && swapped.after()==1 && swapped.missing()==1 && swapped.extra()==1, "same count different id");
    MunitionSaveRow nudged = row(idA, 1+1e-9, 3);
    MunitionSaveResult ch = MunitionSaveCheck.compare(List.of(ra), List.of(nudged));
    check(ch.changed()==1 && ch.matched()==1, "px bits");
    MunitionSaveRow older = row(idA, 1, 2);
    MunitionSaveResult gen = MunitionSaveCheck.compare(List.of(ra), List.of(older));
    check(gen.generationNotNewer()==1 && gen.changed()==0, "generation not newer");
    MunitionSaveRow newer = row(idA, 1, 3);
    MunitionSaveResult dup = MunitionSaveCheck.compare(List.of(ra), List.of(newer, newer));
    check(dup.duplicate()==1 && dup.matched()==1 && dup.extra()==0 && dup.generationNotNewer()==0, "duplicate");
    String csv = MunitionSaveCheck.toCsv(List.of(
      new MunitionSaveRow("minecraft:the_nether", UUID.fromString(idA), 4, 9, 1e-9, Math.PI, -1.25, Double.MAX_VALUE, Double.MIN_VALUE, 1.0/3.0, 0.0, 8.0, 2, true)));
    List<MunitionSaveRow> back = MunitionSaveCheck.fromCsv(csv);
    check(back.size()==1, "csv size");
    MunitionSaveRow z = back.get(0);
    check(bits(z.px(), 1e-9) && bits(z.py(), Math.PI) && bits(z.pz(), -1.25) && bits(z.vx(), Double.MAX_VALUE)
      && bits(z.vy(), Double.MIN_VALUE) && bits(z.vz(), 1.0/3.0) && bits(z.elapsed(), 0.0) && bits(z.fuel(), 8.0), "csv bits");
    check(z.pendingImpact() && z.dudTicks()==2 && z.kind()==4 && z.generation()==9, "csv fields");
    String munsave = same.line(4);
    check(munsave.equals("MUNSAVE before=2 after=2 matched=2 missing=0 extra=0 changed=0 genNotNewer=0 duplicate=0 quarantine=4"), "munsave text");
    System.out.println("PASS "+n);
  }
}
"""


def sources(demo):
    texts = {}
    for name in PURE:
        text = (PKG / name).read_text(encoding="utf-8")
        if "net.minecraft" in text or "net.minecraftforge" in text:
            raise SystemExit("pure class imports minecraft: " + name)
        texts[name] = text
    if demo == "count":
        old = texts["MunitionSaveCheck.java"]
        start = old.index("    public static MunitionSaveResult compare(")
        end = old.index("    private static Map<String, List<MunitionSaveRow>> group(")
        broken = """    public static MunitionSaveResult compare(List<MunitionSaveRow> before, List<MunitionSaveRow> after) {
        int matched = Math.min(before.size(), after.size());
        int missing = Math.max(0, before.size() - after.size());
        int extra = Math.max(0, after.size() - before.size());
        return new MunitionSaveResult(before.size(), after.size(), matched, missing, extra, 0, 0, 0);
    }

"""
        texts["MunitionSaveCheck.java"] = old[:start] + broken + old[end:]
    elif demo == "exclusive":
        old = texts["MunitionStatLine.java"]
        needle = """            if (row.dud()) dud++;
            else if (row.pendingImpact()) waitEvent++;
            else if (row.waitingTerrain()) waitTerrain++;
            else flying++;"""
        broken = """            if (row.dud()) dud++;
            if (row.pendingImpact()) waitEvent++;
            if (row.waitingTerrain()) waitTerrain++;
            if (!row.dud() && !row.pendingImpact() && !row.waitingTerrain()) flying++;"""
        if needle not in old:
            raise SystemExit("exclusive needle missing")
        texts["MunitionStatLine.java"] = old.replace(needle, broken, 1)
    return texts


def run(demo):
    javac, java = jdk_bins()
    texts = sources(demo)
    with tempfile.TemporaryDirectory(prefix="ew10-") as tmp:
        root = Path(tmp)
        for name, text in texts.items():
            dest = root / "src/com/yourname/radaraddon/munition/stress" / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(text, encoding="utf-8")
        harness = root / "src/Ew10Harness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        cmd = [javac, "-encoding", "UTF-8", "-d", str(root / "classes"), str(harness)]
        cmd += [str(root / "src/com/yourname/radaraddon/munition/stress" / name) for name in PURE]
        compiled = subprocess.run(cmd, capture_output=True, text=True)
        if compiled.returncode != 0:
            sys.stderr.write(compiled.stdout + compiled.stderr)
            return compiled.returncode
        ran = subprocess.run([java, "-cp", str(root / "classes"), "Ew10Harness"], capture_output=True, text=True)
        sys.stdout.write(ran.stdout)
        sys.stderr.write(ran.stderr)
        return ran.returncode


def main():
    demo = None
    if len(sys.argv) >= 3 and sys.argv[1] == "--demo":
        demo = sys.argv[2]
        if demo not in ("count", "exclusive"):
            raise SystemExit("demo is count or exclusive")
    code = run(demo)
    if demo is None and code == 0:
        print("ALL PASS")
    raise SystemExit(code)


if __name__ == "__main__":
    main()
