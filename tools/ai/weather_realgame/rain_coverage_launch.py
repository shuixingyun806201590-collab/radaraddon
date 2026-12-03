from pathlib import Path
import os,sys,subprocess
p=Path(__file__).resolve().parent;b=p.parent
env=os.environ.copy();env.update(CLOUD_DIAGNOSTICS='rain-two-phases-coverage-timer-gpu-jfr-existing-world',CLOUD_PHOTOS='false',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600')
env['HAIHOU_TIMING_PROBE']=str(p/'rain-coverage-diagnostic-probe.jar');env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(p/'rain-coverage-diagnostic-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1')
env['WEATHER_DIAGNOSTIC_TEMPLATE']=str(p/'runs/20261203-114646-candidate-bd42b/game/saves/Transition742011')
source=p/'diagnostic_run.py'
role,jar=sys.argv[1:3]
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(source),'--role',role,'--mod',jar,'--manual-spark','--heap','10547'],env=env).returncode)
