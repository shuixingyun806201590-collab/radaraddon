from pathlib import Path
import os, subprocess, hashlib, sys
p=Path(__file__).resolve().parent
pack=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
dh=next((pack/'mods').glob('DistantHorizons*.jar'))
case=sys.argv[1] if len(sys.argv)>1 else 'low'
role=sys.argv[2] if len(sys.argv)>2 else 'base'
jar=Path(sys.argv[3]) if len(sys.argv)>3 else p/'baseline-529ca4787d33.jar'
env=os.environ.copy()
assert env.get('FLIGHT_NATIVE_CPU','0') in ('0','1')
planning=env.get('FLIGHT_PLANNING_MODE','run')
assert planning in ('run','hold')
if planning=='hold':
    assert env.get('FLIGHT_TRACE_PROBE')=='1' and env.get('FLIGHT_TRACE_VERSION')=='v9' and env.get('FLIGHT_TRACE')=='1'
    assert case in ('pac','pac-full') and env.get('FLIGHT_PREFETCH_MODE','legacy80')=='legacy80'
assert env.get('FLIGHT_PREFETCH_MODE','legacy80') in ('legacy80','tick20')
if env.get('FLIGHT_PREFETCH_MODE','legacy80')=='tick20':
    assert env.get('FLIGHT_TRACE_PROBE')=='1' and env.get('FLIGHT_TRACE_VERSION')=='v8' and env.get('FLIGHT_TRACE')=='1'
    assert case in ('pac','pac-full')
assert env.get('FLIGHT_BATTLE_ENABLED','1') in ('0','1')
if env.get('FLIGHT_BATTLE_ENABLED','1')=='0':
    assert env.get('FLIGHT_TRACE_PROBE')=='1' and env.get('FLIGHT_TRACE_VERSION') in ('v4','v5','v6','v7','v8','v9')
assert env.get('FLIGHT_JFR_MODE','late') in ('late','off')
if env.get('FLIGHT_JFR_MODE','late')=='off':
    assert env.get('FLIGHT_TRACE_PROBE')=='1' and env.get('FLIGHT_TRACE_VERSION') in ('v5','v6','v7','v8','v9')
env['FLIGHT_PROBE']=str(p/('probe-low-ff995.jar' if case=='low' else 'probe-pac-prepared-v4.jar' if case in ('pac','pac-full') else 'probe-diag-8f.jar' if case=='diag' else 'probe-inland-v2.jar' if case=='inland' else 'probe.jar'))
if env.get('FLIGHT_VALIDATE_HEIGHT')=='1':env['FLIGHT_PROBE']=str(p/'probe-height-v1.jar')
if env.get('FLIGHT_VALIDATE_CITY')=='1':
    assert env.get('FLIGHT_VALIDATE_HEIGHT')=='1'
    env['FLIGHT_PROBE']=str(p/'probe-height-v2.jar')
if env.get('FLIGHT_DH_DIAGNOSTICS')=='1':
    assert env.get('FLIGHT_VALIDATE_HEIGHT')!='1'
    env['FLIGHT_PROBE']=str(p/'probe-dh-v1.jar')
if env.get('FLIGHT_VALIDATE_ICONS')=='1':
    assert env.get('FLIGHT_VALIDATE_HEIGHT')!='1' and env.get('FLIGHT_DH_DIAGNOSTICS')!='1'
    env['FLIGHT_PROBE']=str(p/'probe-icons-v1.jar')
if env.get('FLIGHT_GPU_TIMINGS')=='1':
    assert all(env.get(k)!='1' for k in ('FLIGHT_VALIDATE_ICONS','FLIGHT_VALIDATE_HEIGHT','FLIGHT_DH_DIAGNOSTICS'))
    env['FLIGHT_PROBE']=str(p/'probe-gpu-v2.jar')
if env.get('FLIGHT_TRACE_PROBE')=='1':
    assert all(env.get(k)!='1' for k in ('FLIGHT_VALIDATE_ICONS','FLIGHT_VALIDATE_HEIGHT','FLIGHT_DH_DIAGNOSTICS'))
    assert env.get('FLIGHT_TRACE','0') in ('0','1')
    version=env.get('FLIGHT_TRACE_VERSION','v1')
    assert version in ('v1','v2','v3','v4','v5','v6','v7','v8','v9')
    env['FLIGHT_PROBE']=str(p/('probe-trace-'+version+'.jar'))
env.update(HAIHOU_TERRAIN='snapshot',FLIGHT_CASE=case,AP2_REUSE='true',CLOUD_WIDTH='1600',CLOUD_HEIGHT='900',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='user-'+case+'-turns+jfr',DH_AB_JAR=str(dh),DH_AB_SHA=hashlib.sha256(dh.read_bytes()).hexdigest(),DH_AB_VERSION='2.4.5-b',PYTHONUTF8='1')
if env.get('FLIGHT_JFR_MODE','late')=='off':env['CLOUD_DIAGNOSTICS']='user-'+case+'-turns'
print('Starting',case,role,flush=True)
raise SystemExit(subprocess.run([sys.executable,'-X','utf8',str(p/'launch.py'),'--mod',str(jar),'--role',role,'--manual-spark'],env=env).returncode)
