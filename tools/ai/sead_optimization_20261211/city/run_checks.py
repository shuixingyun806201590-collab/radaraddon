#!/usr/bin/env python3
"""Compile the full before/after siting classes; unrelated airport APIs are fail-fast link fixtures."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PKG = Path('com/yourname/radaraddon/campaign/city')
SOURCES = ROOT / 'src/main/java' / PKG

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--java-home', type=Path, default=Path('/workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2'))
    ap.add_argument('--report', type=Path, default=HERE / 'results.json')
    args = ap.parse_args()
    baseline = (HERE / 'baseline/CitySiting.java').read_bytes()
    expected = '406c2c26f027fdad548d236418941161803006c8'
    actual = hashlib.sha1(b'blob ' + str(len(baseline)).encode() + b'\0' + baseline).hexdigest()
    if actual != expected:
        raise RuntimeError(f'baseline blob differs: {actual} != {expected}')
    with tempfile.TemporaryDirectory(prefix='city-siting-') as tmp:
        work = Path(tmp)
        src = work / 'src' / PKG
        src.mkdir(parents=True)
        for name in ['CitySiting.java', 'CityParams.java', 'CityTerrain.java']:
            shutil.copy2(SOURCES / name, src / name)
        (src / 'CitySitingBefore.java').write_text(baseline.decode().replace('CitySiting', 'CitySitingBefore'))
        # No tested town, scoring, entry, radius or ranking path calls these airport functions.
        # They throw if unexpectedly reached; production methods under test are not copied or rewritten.
        (src / 'CityPlanner.java').write_text('''package com.yourname.radaraddon.campaign.city;
import java.util.function.LongPredicate;
final class CityPlanner {
  static final int VERSION=51, AIR_CUT_MAX=22, AIR_FILL_MAX=16, TERRA=100000;
  static final class AirSite { long work; }
  static CityTerrain drained(CityTerrain t) { throw new AssertionError("untested airport path"); }
  static AirSite airportPlace(CityTerrain t, CityParams p, int x, int z, double a, LongPredicate f, int stride, boolean dry, int max, int cut, int fill, boolean terra) { throw new AssertionError("untested airport path"); }
  static CityAirport airportSite(CityTerrain t, CityParams p, int x, int z, double a, LongPredicate f, int stride, boolean dry, int max, int cut, int fill) { throw new AssertionError("untested airport path"); }
}
''')
        (src / 'CityAirport.java').write_text('package com.yourname.radaraddon.campaign.city; final class CityAirport {}\n')
        (src / 'CityNature.java').write_text('package com.yourname.radaraddon.campaign.city; final class CityNature { static final int TEMPERATE=0; }\n')
        shutil.copy2(HERE / 'CitySitingChecks.java', src / 'CitySitingChecks.java')
        out = work / 'classes'
        out.mkdir()
        subprocess.run([str(args.java_home / 'bin/javac'), '-encoding', 'UTF-8', '-d', str(out), *map(str, src.glob('*.java'))], check=True)
        result = subprocess.run([str(args.java_home / 'bin/java'), '-cp', str(out), 'com.yourname.radaraddon.campaign.city.CitySitingChecks'], check=True, text=True, capture_output=True)
        data = json.loads(result.stdout)
        # The old production class must fail the same useful-work requirement, not merely lack a new helper.
        (src / 'CitySiting.java').write_bytes(baseline)
        subprocess.run([str(args.java_home / 'bin/javac'), '-encoding', 'UTF-8', '-d', str(out), *map(str, src.glob('*.java'))], check=True)
        before_run = subprocess.run([str(args.java_home / 'bin/java'), '-cp', str(out), 'com.yourname.radaraddon.campaign.city.CitySitingChecks'], text=True, capture_output=True)
        if before_run.returncode == 0 or 'dry approach does one of eight rays' not in before_run.stderr:
            raise RuntimeError('old-version counterexample failed for an unexpected reason: ' + before_run.stderr)
        data['before_counterexample'] = 'Old full production class fails the same dry-approach read-count assertion: eight rays instead of one.'
        data['baseline_git_blob'] = actual
        data['candidate_sha256'] = hashlib.sha256((SOURCES / 'CitySiting.java').read_bytes()).hexdigest()
        data['scope'] = 'Full production CitySiting and CityParams classes. Deterministic terrain fixtures plus the production 8-block grid memo policy; no Minecraft or FPS claim. Unused airport APIs are fail-fast link fixtures.'
        data['semantic_precondition'] = 'Terrain reads are pure and stable for the search snapshot. Discarded candidates and unneeded directions do not preserve unused read side effects or exceptions.'
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')
        print(json.dumps(data, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
