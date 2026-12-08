from pathlib import Path
import os,sys,subprocess,hashlib,json
P=Path(__file__).resolve().parent;B=Path('D:/CodexBuilds/radar-bench-1129');W=B/'weather-1203';D=W/'dh-ab-1205'
jar=Path(os.environ.get('F15_JAR',str(P/'candidate-87289cb0d.jar')))
env=os.environ.copy();env.update(PYTHONPATH=str(B/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(P/'radar-probe.jar'),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_WIDTH='1600',CLOUD_HEIGHT='900',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='native-kh31+vertical-control+jfr',AP2_REUSE='true',DH_AB_JAR=str(D/'DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar'),DH_AB_SHA='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2',DH_AB_VERSION='2.4.5-b')
for k in ('HAIHOU_TIMING_COMPANION','HAIHOU_TIMING_SHA','WEATHER_IF_FAST_UPLOAD'):env.pop(k,None)
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(Path(os.environ.get('F15_ROUTE',str(W/'route_run_ap2_r10.py')))),'--role',os.environ.get('F15_ROLE','candidate'),'--mod',str(jar),'--manual-spark','--heap','10547'],env=env).returncode)
