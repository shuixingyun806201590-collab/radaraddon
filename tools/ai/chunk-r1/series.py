"""Serial AB pairs; never deploys, never deletes a world or stops another game.

Run only after functional qualification. --until 1 makes the first pair a checkpoint;
subsequent invocations resume the immutable manifest and retain every completed run.
"""
import argparse, hashlib, json, os, subprocess, sys, time
from datetime import datetime
from pathlib import Path
import analyze

ROOT=Path(__file__).resolve().parent
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,data):p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--until',type=int,choices=range(1,6),default=5)
    ap.add_argument('--candidate',type=Path,required=True)
    args=ap.parse_args()
    jars={'base':ROOT/'baseline-179b4c7cc.jar','candidate':args.candidate.resolve()}
    files={str(p.relative_to(ROOT)):sha(p) for p in [*jars.values(),ROOT/'chunk-probe.jar',ROOT/'run.py',ROOT/'launch.py',ROOT/'analyze.py']}
    manifest=ROOT/'series.json'
    data=json.loads(manifest.read_text(encoding='utf8')) if manifest.exists() else {'created':datetime.now().isoformat(),'files':files,'runs':[]}
    assert data['files']==files,'Frozen inputs changed; use a separate series, do not mix versions'
    save(manifest,data)
    env=os.environ.copy()
    for name in list(env):
        if name.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')):env.pop(name)
    env.update(CHUNK_PHOTOS='false',CHUNK_SENTINEL='false',CHUNK_ADAPTIVE='true',CLOUD_DISABLED='false',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='none',CLOUD_GC_PROFILE='production')
    reference=None
    equal=('probe','templateSha256','planeSha256','heapMB','viewDistance','distant','modCount','optionsSha256','dhConfigSha256','riderConfigSha256','options','renderWidth','renderHeight','javaSha256','gcProfile','runtimeProfile','terrainProvenance','seedInputFiles','sparkBackgroundProfiler','adaptiveFlightRadius')
    for n,run in enumerate(data['runs']):
        assert run['role']==('base' if n%2==0 else 'candidate')
        reference=reference or run['result']['settings']
    for i in range(len(data['runs']),args.until*2):
        if (ROOT/'STOP-AFTER-CURRENT-RUN').exists():print('Stopped between runs by checkpoint file',flush=True);return 3
        role=('base','candidate')[i%2];pair=i//2+1
        log=ROOT/f'series-{pair}-{role}.log'
        assert not log.exists(),'A previous incomplete attempt needs explicit review: '+str(log)
        print(f'START pair={pair} role={role} {datetime.now().isoformat()}',flush=True)
        with log.open('xb') as out:
            result=subprocess.run([sys.executable,'-X','utf8',str(ROOT/'launch.py'),role,str(jars[role])],env=env,stdout=out,stderr=subprocess.STDOUT)
        assert result.returncode==0,f'Launch failed {result.returncode}: {log}'
        folder=Path(log.read_text(encoding='utf8').splitlines()[0].strip())
        score=analyze.read(folder,formal=True)
        settings=score['settings'];reference=reference or settings
        assert all(settings[k]==reference[k] for k in equal),{k:(reference[k],settings[k]) for k in equal if settings[k]!=reference[k]}
        assert settings['jarSha256'].lower()==sha(jars[role]).lower()
        assert settings['probe'].lower()==sha(ROOT/'chunk-probe.jar').lower()
        data['runs'].append(dict(pair=pair,role=role,result=score))
        save(manifest,data)
        print(f'END pair={pair} role={role} low={score["low"]["fps1pctLow"]:.3f} p99={score["low"]["p99Ms"]:.3f} slow33={score["low"]["slow33"]} landing={score["landing"]}',flush=True)
        time.sleep(3)
    return 0
if __name__=='__main__':sys.exit(main())
