from pathlib import Path
import os,sys,subprocess,json
p=Path(__file__).resolve().parent;b=p.parent
role,jar=sys.argv[1:3]
env=os.environ.copy()
env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(p/'route-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600',CLOUD_PHOTOS='false')
# All paired legs use one unchanged route probe. Screenshots/readbacks are off.
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(p/'route_run.py'),'--role',role,'--mod',jar,'--manual-spark','--heap','10547'],env=env).returncode)
