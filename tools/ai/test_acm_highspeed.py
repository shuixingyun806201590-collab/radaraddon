"""Compile production ACM classes and test the new fighter envelope; no game/build/Gradle.

Point-mass flight follows commands exactly. This checks planning and units, NOT native TAOV
tracking, missile hit probability, terrain safety or FPS. Native acceptance remains separate.
"""
from pathlib import Path
import subprocess
import sys
import tempfile
import test_acm_a1a2 as core

ROOT = Path(__file__).resolve().parents[2]

def main():
    sources = core.real_sources()
    for path in (core.ACM / 'maneuver').glob('*.java'):
        sources['maneuver/' + path.stem] = path.read_text(encoding='utf-8')
    sources['AcmHighSpeedHarness'] = (ROOT / 'tools/ai/acm/AcmHighSpeedHarness.java').read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory(prefix='acm-highspeed-') as tmp:
        if not core.build(Path(tmp), sources):
            return 1
        result = subprocess.run([core.tool('java'), '-Xmx256m', '-cp', str(Path(tmp) / 'out'),
                                 'com.yourname.radaraddon.ai.acm.AcmHighSpeedHarness'] +
                                (['legacy'] if '--legacy' in sys.argv else []), check=False)
        return result.returncode

if __name__ == '__main__':
    raise SystemExit(main())
