"""Run after compileJava -I tools/director/test_export/classpath.gradle directorClasspath."""
from pathlib import Path
import subprocess
import sys
base = Path(__file__).resolve().parent
root = base.parents[3]
output = root / 'build/cannon-tests'
output.mkdir(exist_ok=True)
cp = ';'.join((str(output),str(root/'build/classes/java/main'),(root/'build/director.cp').read_text().strip()))
subprocess.run(['javac','-proc:none','-encoding','UTF-8','-classpath',cp,'-d',output,*base.glob('*.java')],check=True)
subprocess.run([sys.executable, '-B', base/'resources.py'], check=True)
subprocess.run([sys.executable, '-B', base/'gui_icons.py'], check=True)
for test in ('cannon.TurretLaunchTest', 'client.hmd.TurretProjectionTest', 'cannon.BlastProfileTest', 'audio.BlastPcmTest',
             'cannon.BellyTurretCannonTest', 'cannon.CannonAmmoTest', 'cannon.CannonVtTest', 'client.MountShiftTest',
             'cannon.seat.SeatCannonTest', 'cannon.CannonRadarTest', 'cannon.CannonEntityTest', 'cannon.CannonBallisticsTest', 'cannon.CannonFarSurfaceTest',
             'cannon.ThinBarrierTest', 'cannon.CannonPlacementTest', 'cannon.CannonShakeTest', 'cannon.BeltMotionTest', 'cannon.CannonImpactTest',
             'cannon.CannonBarrelHeatTest', 'cannon.client.CannonHeatMaskTest',
             'cannon.CannonBlockDoseTest', 'cannon.CannonPenetrationTest',
             'cannon.client.AutocannonVfxProfileTest', 'client.RotorSoundMixTest',
             'testflight.craft.client.CraftSeatInputTest', 'testflight.craft.FlightEngineAudioTest',
             'testflight.craft.client.CannonSightTest'):
    subprocess.run(['java','-cp',cp,'com.yourname.radaraddon.' + test],cwd=output,check=True)
