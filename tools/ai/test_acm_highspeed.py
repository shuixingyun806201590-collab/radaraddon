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
    if '--formation' in sys.argv:
        sources['AcmFormationHighSpeedHarness'] = (ROOT / 'tools/ai/acm/AcmFormationHighSpeedHarness.java').read_text(encoding='utf-8')
    if '--tac' in sys.argv:
        for name in ('TacV', 'TacMode', 'TacPicture', 'TacMemory', 'TacCommand', 'TacPlanner'):
            sources['../tac/' + name] = (core.ACM.parent / 'tac' / (name + '.java')).read_text(encoding='utf-8')
        sources['../../compat/taov/TaovFlightEnvelope'] = (core.ACM.parent.parent / 'compat/taov/TaovFlightEnvelope.java').read_text(encoding='utf-8')
        sources['TacHighSpeedHarness'] = (ROOT / 'tools/ai/acm/TacHighSpeedHarness.java').read_text(encoding='utf-8')
    if '--ace' in sys.argv:
        sources['../../campaign/AceFlightEnvelope'] = (core.ACM.parent.parent / 'campaign/AceFlightEnvelope.java').read_text(encoding='utf-8')
        sources['AceHighSpeedHarness'] = (ROOT / 'tools/ai/acm/AceHighSpeedHarness.java').read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory(prefix='acm-highspeed-') as tmp:
        if not core.build(Path(tmp), sources):
            return 1
        result = subprocess.run([core.tool('java'), '-Xmx256m', '-cp', str(Path(tmp) / 'out'),
                                 'com.yourname.radaraddon.ai.acm.' + ('AcmFormationHighSpeedHarness' if '--formation' in sys.argv else 'AceHighSpeedHarness' if '--ace' in sys.argv else 'TacHighSpeedHarness' if '--tac' in sys.argv else 'AcmHighSpeedHarness')] +
                                (['legacy'] if '--legacy' in sys.argv else []), check=False)
        return result.returncode

if __name__ == '__main__':
    raise SystemExit(main())
