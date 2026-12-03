from pathlib import Path
import os,sys,subprocess
p=Path(__file__).resolve().parent;b=p.parent
env=os.environ.copy();env.update(CLOUD_DIAGNOSTICS='rain-driver-khr-gpu-stacks-not-performance-acceptance',CLOUD_GC_DETAIL='1',CLOUD_PHOTOS='false',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600')
env['HAIHOU_TIMING_PROBE']=str(p/'rain-driver-diagnostic-probe.jar');env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(p/'rain-driver-diagnostic-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1')
env['WEATHER_DIAGNOSTIC_TEMPLATE']=str(p/'runs/20261203-131119-candidate-4d27d/game/saves/Transition742011')
source=p/'diagnostic_run.py'
role,jar=sys.argv[1:3]
if len(sys.argv)>3:
    assert sys.argv[3:] == ['--without-fast-upload']
    env['WEATHER_IF_FAST_UPLOAD']='off'
    env['CLOUD_DIAGNOSTICS']='rain-driver-without-IF-fast-upload-diagnostic-only'
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(source),'--role',role,'--mod',jar,'--manual-spark','--heap','10547'],env=env).returncode)
