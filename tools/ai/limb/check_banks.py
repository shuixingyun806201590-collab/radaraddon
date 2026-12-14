"""Run from repository root with JDK 17."""
import subprocess
from pathlib import Path

out = Path('build/limb-eval')
out.mkdir(parents=True, exist_ok=True)
subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, '-sourcepath', 'src/main/java',
                'tools/ai/limb/core/CoreSim.java'], check=True)
cases = [(layout, terrain, speed) for layout, speed in
         [('four', 5), ('four', 18), ('hexside', 5), ('oct', 5)]
         for terrain in ('bank', 'reversebank')]
for layout, terrain, speed in cases + [('four', 'descent', 5)]:
    r = subprocess.check_output(['java', '-Dside=false', '-cp', out,
            'com.yourname.radaraddon.limb.core.CoreSim', 'layout='+layout,
            'terrain='+terrain, f'speed={speed}', 'secs=15'], text=True).splitlines()[-1].split()
    tilt, yaw, ground, progress, lying = (float(r[i]) for i in (3, 4, 8, 17, 19))
    print(layout, terrain, speed, tilt, yaw, ground, progress, lying)
    assert tilt < 35 and abs(yaw) < 12 and ground < .15 and progress > 45 and not lying

# Side-mounted three-link legs, nonuniform ground and delayed VS observations.
for terrain in ('bank', 'diagonal', 'rough'):
    r = subprocess.check_output(['java', '-cp', out,
            'com.yourname.radaraddon.limb.core.CoreSim', 'legs3', 'layout=longside',
            'terrain='+terrain, 'speed=10', 'secs=12', 'lagjit=3'], text=True).splitlines()[-1].split()
    tilt, yaw, ground, progress, lying = (float(r[i]) for i in (3, 4, 8, 17, 19))
    print('longside', terrain, tilt, yaw, ground, progress, lying)
    assert tilt < 35 and abs(yaw) < 12 and ground < .05 and progress > 60 and not lying
