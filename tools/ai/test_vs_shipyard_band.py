"""VS-01: compile real ShipyardBand with javac --release 17 and assert 2.3.0-beta.10 claim-band geometry.

Usage: python tools/ai/test_vs_shipyard_band.py
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/vs2/ShipyardBand.java'


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name(name + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


HARNESS = r'''
package harness;
import com.yourname.radaraddon.vs2.ShipyardBand;
public class TestVsBand {
  static int fails;
  static void eq(boolean want, boolean got, String msg) {
    if (want != got) { fails++; System.out.println("FAIL " + msg + " want=" + want + " got=" + got); }
  }
  static void isTrue(boolean v, String msg) { eq(true, v, msg); }
  static void isFalse(boolean v, String msg) { eq(false, v, msg); }
  public static void main(String[] args) {
    // unconfigured -> always true
    isTrue(ShipyardBand.maybeShipyardChunk(0, 0), "unconfigured origin chunk");
    isTrue(ShipyardBand.maybeShipyardBlock(100000, -100000), "unconfigured world block");
    ShipyardBand.disable("test");
    isTrue(ShipyardBand.maybeShipyardChunk(7, 7), "disabled still true");

    isFalse(ShipyardBand.configure(0, 0, 3000, 7001, 8), "illegal min==max X");
    isTrue(ShipyardBand.maybeShipyardChunk(0, 0), "illegal configure must not load");
    isFalse(ShipyardBand.configure(-7000, 7001, 3000, 7001, 17), "illegal shift 17");
    isFalse(ShipyardBand.configure(-7000, 7001, 3000, 7001, -1), "illegal shift -1");

    isTrue(ShipyardBand.configure(-7000, 7001, 3000, 7001, 8), "load 2.3 constants");
    int size = 1 << 8;
    // X inclusive -7000, exclusive 7001; Z inclusive 3000, exclusive 7001
    isTrue(ShipyardBand.maybeShipyardChunk(-7000 * size, 3000 * size), "SW corner in");
    isTrue(ShipyardBand.maybeShipyardChunk(-7000 * size, 7000 * size + (size - 1)), "NW last chunk in");
    isTrue(ShipyardBand.maybeShipyardChunk(7000 * size + (size - 1), 3000 * size), "SE last X in");
    isTrue(ShipyardBand.maybeShipyardChunk(7000 * size, 7000 * size), "NE in");
    isFalse(ShipyardBand.maybeShipyardChunk((-7000 * size) - 1, 3000 * size), "X-1 out");
    isFalse(ShipyardBand.maybeShipyardChunk(-7001 * size, 3000 * size), "claim X-1 out");
    isFalse(ShipyardBand.maybeShipyardChunk(7001 * size, 3000 * size), "claim X excl out");
    isFalse(ShipyardBand.maybeShipyardChunk(0, 2999 * size), "Z-1 out");
    isFalse(ShipyardBand.maybeShipyardChunk(0, 7001 * size), "Z excl out");
    isFalse(ShipyardBand.maybeShipyardChunk(-1, -1), "neg world-like out (Z claim 0)");
    isTrue(ShipyardBand.maybeShipyardChunk(-1, 3000 * size), "X claim -1 with Z in-band");
    isFalse(ShipyardBand.maybeShipyardChunk(-7000 * size, -1), "Z claim -1 out");

    int worldChunk = 100000 >> 4; // 6250
    for (int cx = -worldChunk; cx <= worldChunk; cx += 17) {
      for (int cz = -worldChunk; cz <= worldChunk; cz += 17) {
        if (ShipyardBand.maybeShipyardChunk(cx, cz)) {
          fails++; System.out.println("FAIL world sample in-band cx="+cx+" cz="+cz);
        }
      }
    }
    for (int x : new int[]{-100000,-16,0,16,100000}) {
      for (int z : new int[]{-100000,-16,0,16,100000}) {
        isFalse(ShipyardBand.maybeShipyardBlock(x, z), "world block "+x+","+z);
      }
    }
    // dense: every chunk whose blocks sit in |x|,|z|<=100000
    for (int cx = -worldChunk; cx <= worldChunk; cx++) {
      for (int cz = -worldChunk; cz <= worldChunk; cz++) {
        if (ShipyardBand.maybeShipyardChunk(cx, cz)) {
          fails++; System.out.println("FAIL world chunk in-band "+cx+","+cz);
          System.exit(1);
        }
      }
    }

    if (fails != 0) {
      System.out.println("FAIL count="+fails);
      System.exit(1);
    }
    System.out.println("PASS vs shipyard band");
  }
}
'''


def compile_and_run(src_java: Path, work: Path, expect_pass: bool) -> str:
    pkg = work / 'com/yourname/radaraddon/vs2'
    pkg.mkdir(parents=True)
    shutil.copy(src_java, pkg / 'ShipyardBand.java')
    (work / 'harness').mkdir()
    (work / 'harness' / 'TestVsBand.java').write_text(HARNESS, encoding='utf-8')
    javac = tool('javac')
    java = tool('java')
    sources = [str(pkg / 'ShipyardBand.java'), str(work / 'harness' / 'TestVsBand.java')]
    r = subprocess.run([javac, '--release', '17', '-d', str(work), '-encoding', 'UTF-8'] + sources,
                       cwd=str(work), capture_output=True, text=True)
    if r.returncode != 0:
        return 'COMPILE_FAIL\n' + r.stdout + r.stderr
    p = subprocess.run([java, '-cp', str(work), 'harness.TestVsBand'],
                       cwd=str(work), capture_output=True, text=True)
    out = (p.stdout or '') + (p.stderr or '')
    ok = p.returncode == 0 and 'PASS vs shipyard band' in (p.stdout or '')
    if expect_pass and not ok:
        return 'RUN_FAIL\n' + out
    if not expect_pass and ok:
        return 'DEMO_SHOULD_FAIL_BUT_PASSED\n' + out
    return out


def mutate_le(src: Path, dest: Path):
    text = src.read_text(encoding='utf-8')
    old = 'return ix >= minX && ix < maxXExcl && iz >= minZ && iz < maxZExcl;'
    new = 'return ix >= minX && ix <= maxXExcl && iz >= minZ && iz < maxZExcl;'
    if old not in text:
        raise SystemExit('boundary compare not found for demo mutate')
    dest.write_text(text.replace(old, new, 1), encoding='utf-8')


def main():
    if not SRC.is_file():
        raise SystemExit('missing ' + str(SRC))
    with tempfile.TemporaryDirectory() as td:
        work = Path(td) / 'ok'
        out = compile_and_run(SRC, work, True)
        print(out.strip())
        if 'PASS vs shipyard band' not in out:
            raise SystemExit('band tests failed')
    with tempfile.TemporaryDirectory() as td:
        mutated = Path(td) / 'ShipyardBand.java'
        mutate_le(SRC, mutated)
        work = Path(td) / 'demo'
        out = compile_and_run(mutated, work, False)
        print('DEMO mutate < to <= on maxX:')
        print(out.strip())
        if 'FAIL' not in out and 'claim X excl out' not in out:
            # harness prints FAIL claim X excl out when maybeShipyardChunk(7001*size) is true
            raise SystemExit('demo did not fail as required')
        print('DEMO failed as required')
    print('ALL PASS')


if __name__ == '__main__':
    sys.exit(main())
