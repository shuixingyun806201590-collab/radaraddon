"""Attribute diagnostic frame elapsed time; not an FPS acceptance benchmark."""
from pathlib import Path
import argparse,csv,json,statistics,math

def percentile(xs,p):
    xs=sorted(xs)
    return xs[min(len(xs)-1,max(0,math.ceil(p*len(xs))-1))] if xs else None

def analyze(run):
    receipt=(run/'session.txt').read_text(encoding='utf-8')
    if 'result=PERF_FINISHED' not in receipt:raise ValueError('Incomplete diagnostic: '+receipt)
    rows=list(csv.DictReader((run/'rain-perf.csv').open(encoding='utf-8',newline='')))
    phases=[]
    for phase in (0,1):
        data=[r for r in rows if int(r['phase'])==phase]
        if not data:raise ValueError('Missing phase '+str(phase))
        for r in data:
            if float(r['rainLevel'])<.8 or (r['regionalActive']=='true')!=(phase==1):raise ValueError('Not a stable wet paired phase')
            if int(r['coverageCalls'])<1 or not 0<=int(r['coverageScans'])<=int(r['coverageCalls']):raise ValueError('Missing timing witness')
        cost=[float(r['coverageNs'])/1e6 for r in data]
        scans=[float(r['coverageScanNs'])/1e6 for r in data]
        frames=[float(r['frameMs']) for r in data]
        slow=[r for r in data if float(r['frameMs'])>50]
        worst=sorted(data,key=lambda r:float(r['frameMs']),reverse=True)[:10]
        phases.append(dict(phase=phase,regional=bool(phase),frames=len(data),rainMin=min(float(r['rainLevel']) for r in data),
            coverageMeanMs=statistics.mean(cost),coverageP99Ms=percentile(cost,.99),coverageMaxMs=max(cost),
            scanMeanMs=statistics.mean(scans),coverageShareOfElapsedPercent=100*sum(cost)/sum(frames),
            callsPerFrameMean=statistics.mean(int(r['coverageCalls']) for r in data),scansPerFrameMean=statistics.mean(int(r['coverageScans']) for r in data),
            slowFrames=len(slow),slowCoverageMeanMs=statistics.mean(float(r['coverageNs'])/1e6 for r in slow) if slow else None,
            slowCoverageMaxMs=max((float(r['coverageNs'])/1e6 for r in slow),default=None),
            worstFrames=[dict(frameMs=float(r['frameMs']),coverageMs=float(r['coverageNs'])/1e6,scanMs=float(r['coverageScanNs'])/1e6,calls=int(r['coverageCalls']),scans=int(r['coverageScans'])) for r in worst]))
    return dict(purpose='Wall-time attribution only; injected timers, GPU queries and JFR enabled; not FPS acceptance or pure CPU time',run=str(run),phases=phases)

if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('run',type=Path);ap.add_argument('--output',type=Path);args=ap.parse_args()
    result=analyze(args.run);encoded=json.dumps(result,ensure_ascii=False,indent=2)+'\n'
    if args.output:args.output.write_text(encoded,encoding='utf-8')
    print(encoded,end='')
