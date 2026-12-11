#!/usr/bin/env python3
"""Independent WX-VIS-3 rain review; originals stay unchanged."""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import time

ROOT = Path(__file__).resolve().parents[5]
OUT = Path(__file__).resolve().parent
BASE = Path('/workspace/scratch/6437c2debb1a/weather-lighting-baseline-20261211')
JDK = Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin')
env = os.environ.copy()
env['PATH'] = str(JDK) + ':' + env['PATH']
commands = [
    ('current', ['python3','tools/ai/weather_vis3/rain/softness_gpu.py','--output',str(OUT/'current')],0),
    ('baseline', ['python3','tools/ai/weather_vis3/rain/softness_gpu.py','--candidate','baseline','--output',str(OUT/'baseline')],1),
    ('retained-258', ['python3','tools/ai/weather_rain2/rain/visibility_gpu.py','--output',str(OUT/'retained-258')],1),
    ('retained-1724', ['python3','tools/ai/test_regional_precipitation.py'],0),
    ('retained-27', ['python3','tools/ai/farmesh_cloud_regression/precipitation_probe.py'],0),
    ('retained-1300', ['python3','tools/ai/weather_20261210/rain/gpu_checks.py','--output',str(OUT/'retained-1300')],0),
]
results=[]
for name,command,expected in commands:
    start=time.monotonic()
    run=subprocess.run(command,cwd=ROOT,env=env,capture_output=True,text=True)
    (OUT/(name+'.txt')).write_text(run.stdout+run.stderr)
    result={'name':name,'command':command,'exit_code':run.returncode,'expected_exit':expected,'elapsed_seconds':time.monotonic()-start}
    results.append(result)
    print(json.dumps(result),flush=True)
    if run.returncode!=expected:
        (OUT/'review-runs.json').write_text(json.dumps(results,indent=2)+'\n')
        raise SystemExit(1)
shutil.copy2(ROOT/'build/weather-tests/precipitation-gpu.json',OUT/'retained-27.json')
unchanged=[
 'tools/ai/weather_rain2/rain/visibility_gpu.py',
 'tools/ai/test_regional_precipitation.py',
 'tools/ai/farmesh_cloud_regression/precipitation_probe.py',
 'tools/ai/farmesh_cloud_regression/gl_harness.py',
 'tools/ai/weather_20261210/rain/gpu_checks.py',
 'src/main/resources/assets/radaraddon/shaders/cloud/precipitation.vert',
 'src/main/java/com/yourname/radaraddon/dhground/client/cloud/RegionalPrecipitationRenderer.java',
 'src/main/java/com/yourname/radaraddon/weather/PrecipitationLayout.java',
 'src/main/java/com/yourname/radaraddon/weather/client/PrecipitationCache.java',
]
identities=[]
for relative in unchanged:
    data=(ROOT/relative).read_bytes(); old=(BASE/relative).read_bytes()
    identities.append({'path':relative,'sha256':hashlib.sha256(data).hexdigest(),'git_blob':hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest(),'unchanged':data==old})
    assert data==old,relative
path='src/main/resources/assets/radaraddon/shaders/cloud/precipitation.frag'
data=(ROOT/path).read_bytes()
git_blob=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
assert git_blob=='f7fc68240140d2954f03a5a6b90291af6d4882e5'
current=json.loads((OUT/'current/results.json').read_text())
baseline=json.loads((OUT/'baseline/results.json').read_text())
retained=json.loads((OUT/'retained-258/results.json').read_text())
assert current['checks']==273 and not current['failed']
assert baseline['checks']==273 and len(baseline['failed'])==18
assert retained['checks']==258 and len(retained['failed'])==2
assert all('at least 100 clear pixels' in s for s in retained['failed']),retained['failed']
(OUT/'review-runs.json').write_text(json.dumps({'candidate':'9196133104d029709dae6e787163e1261a32d811','source_blob':git_blob,'commands':results,'unchanged_files':identities,'old_brightness_failures':retained['failed']},indent=2)+'\n')
