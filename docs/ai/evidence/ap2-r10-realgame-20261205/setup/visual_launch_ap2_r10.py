from pathlib import Path
import os,sys,subprocess
v=Path(__file__).resolve().parent
if (v/'DhAbVisual.java').stat().st_mtime>(v/'visual-probe.jar').stat().st_mtime:subprocess.run([sys.executable,'-X','utf8',str(v/'build_visual.py')],check=True)
w=Path(__file__).resolve().parent.parent;p=w/'wholeframe';b=w.parent
env=os.environ.copy()
for k in ('HAIHOU_TIMING_COMPANION','HAIHOU_TIMING_SHA','WEATHER_IF_FAST_UPLOAD'):env.pop(k,None)
env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(Path(__file__).resolve().parent/'visual-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='whole-frame-cpu-gpu-native+jfr')
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(w/'route_run_ap2_r10.py'),'--role','candidate','--mod',sys.argv[1],'--manual-spark','--heap','10547'],env=env).returncode)
