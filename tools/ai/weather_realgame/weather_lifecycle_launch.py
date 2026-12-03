from pathlib import Path
import os,sys,subprocess
p=Path(__file__).resolve().parent;b=p.parent
env=os.environ.copy();env.update(CLOUD_DIAGNOSTICS='weather-dimension-disconnect-lifecycle',CLOUD_PHOTOS='false',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600')
env['HAIHOU_TIMING_PROBE']=str(p/'weather-lifecycle-probe.jar');env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(p/'weather-lifecycle-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1')
source=p/'run.py'
role,jar=sys.argv[1:3]
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(source),'--role',role,'--mod',jar,'--manual-spark','--heap','10547'],env=env).returncode)
