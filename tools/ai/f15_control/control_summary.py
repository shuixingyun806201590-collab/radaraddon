from pathlib import Path
import re,json,sys,statistics
root=Path(sys.argv[1]); rows=[]
for line in (root/'craft-flight.txt').read_text(encoding='utf-8').splitlines():
 if not line.startswith('TRACK ') or 'inactive' in line: continue
 d={k:float(v) for k,v in re.findall(r'(\w+)=(-?\d+(?:\.\d+)?(?:E[+-]?\d+)?)',line)}
 rows.append(d)
def section(lo,hi):
 r=[r for r in rows if lo<=r['t']<hi]; last=r[-20:]
 return {'count':len(r),'speedMax':max((x['mps'] for x in r),default=None),'endErrorMedian':statistics.median(x['error'] for x in last) if last else None,'endBankMedian':statistics.median(x['bank'] for x in last) if last else None,'omegaMax':max((x['omega'] for x in r),default=None),'omegaLastMedian':statistics.median(x['omega'] for x in last) if last else None,'last':r[-1] if r else None}
result={f'{lo}-{hi}':section(lo,hi) for lo,hi in [(400,800),(800,1200),(1200,1600),(1600,2000),(2000,2400),(2400,2800),(2800,3200),(3200,3600),(3600,4000),(4000,4400)]}
for start in [1200,2000,2800,3600]:
 r=[x for x in rows if start<x['t']<start+400]
 settled=next((x['t'] for i,x in enumerate(r) if all(z['error']<3 and abs(z['bank'])<5 for z in r[i:])),None)
 result[f'{start}-{start+400}']['settleUnder3degBankUnder5Seconds']=None if settled is None else (settled-start)/20
print(json.dumps(result,ensure_ascii=False,indent=2))
