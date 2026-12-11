"""Independent native collector/analysis checks. One short Java21 fixture; never Minecraft."""
from pathlib import Path
import ast,copy,csv,hashlib,importlib.util,json,os,subprocess,sys,tempfile,time,types
from datetime import datetime,timezone
from native_window import summarize,group
from test_v4_probe import ROOT,BENCH,code,accepts
HERE=Path(__file__).resolve().parent;COLLECTOR=HERE.parent/'game/collect_native_threads.py'
spec=importlib.util.spec_from_file_location('independent_native_collector',COLLECTOR);collector=importlib.util.module_from_spec(spec);spec.loader.exec_module(collector)
checks=0
def check(v,label):
    global checks
    checks+=1
    assert v,label
def writecsv(path,rows,fields=None):
    with path.open('w',newline='',encoding='utf-8') as f:
        w=csv.DictWriter(f,fieldnames=fields or list(rows[0]));w.writeheader();w.writerows(rows)
def offline(root):
    p=root/'offline';p.mkdir();epoch=int(datetime(2026,12,11,tzinfo=timezone.utc).timestamp())*10**9+123456789
    (p/'process-exit.json').write_text('{}');(p/'native-collector.py').write_bytes(COLLECTOR.read_bytes());digest=hashlib.sha256(COLLECTOR.read_bytes()).hexdigest()
    settings={'nativeCpuTelemetry':True,'nativeCollectorSha256':digest};receipt={'exit':0,'forced':False}
    (p/'flight.txt').write_text('FLIGHT_BEGIN epoch=2026-12-11T00:00:00.123456789Z ns=1000000000\n')
    ticks=[dict(flightTick=i,endNs=3_000_000_000+(i-300)*30_000_000,tickNs=30_000_000) for i in range(300,521)]
    systems=[];threads=[]
    for i in range(4):
        perf=20_000_000_000+i*1_000_000_000;utc=epoch+2_000_000_000+i*1_000_000_000
        systems.append(dict(sample=i,utcStartNs=utc,utcEndNs=utc+10_000_000,perfStartNs=perf,perfEndNs=perf+10_000_000,processCreated100ns=123,processCpuNs=i*200_000_000,collectorCpuNs=100_000,enumerationNs=10_000,enumerated=4+(i in (1,2)),failed=0,unnamed=0,nameFailed=0))
        for tid,name,rate in [(1,'GC Thread#0',50_000_000),(2,'C2 CompilerThread0',30_000_000),(3,'old' if i<3 else 'new',10_000_000),(4,'reused',20_000_000)]:
            cpu=i*rate;threads.append(dict(sample=i,tid=tid,created100ns=tid*100+(1 if tid==4 and i==3 else 0),name=name,nameStatus=0,cpuNs=cpu,kernelNs=0,userNs=cpu))
        if i in (1,2):threads.append(dict(sample=i,tid=5,created100ns=500,name='short-lived',nameStatus=0,cpuNs=i*20_000_000,kernelNs=0,userNs=i*20_000_000))
    health=dict(error=None,reason='target_exited',samples=4,rows=len(threads),threadReadFailures=0,unnamedRows=0,nameFailures=0)
    def write(ss=systems,tt=threads,hh=health,rr=receipt,st=settings,ts=ticks):
        writecsv(p/'native-system.csv',ss);writecsv(p/'native-threads.csv',tt);writecsv(p/'ticks.csv',ts)
        for name,obj in [('native-health.json',hh),('native-exit.json',rr),('settings.json',st)]: (p/name).write_text(json.dumps(obj))
    def rejects(label,**kwargs):
        write(**kwargs)
        try:summarize(p,300,520)
        except (AssertionError,ValueError,KeyError):check(True,label)
        else:check(False,label)
    write();r=summarize(p,300,520)
    check(r['utcBoundsNs'][0]==epoch+1_970_000_000,'nanosecond UTC anchor retained')
    check(abs(r['groups']['g1_gc']-.15)<1e-12 and abs(r['groups']['jit_compiler']-.09)<1e-12,'named GC/compiler groups')
    check(abs(r['groups']['renamed_or_unavailable']-.03)<1e-12,'renamed threads not retroactively classified')
    check((4,401) in r['newThreads'] and (4,400) in r['exitedThreads'],'reused tid distinguished by creation time')
    check(abs(r['residualCpuS']-.33)<1e-12,'short-lived/reused/unpaired work remains residual')
    check(group('C2 CompilerThread0-extra')=='other_named' and group('')=='unnamed' and group('VM Thread')=='vm_control','strict names and VM group')
    rejects('forced exit rejected',rr={'exit':0,'forced':True});rejects('collector failure rejected',rr={'exit':1,'forced':False})
    rejects('hash mismatch rejected',st={**settings,'nativeCollectorSha256':'bad'})
    rejects('duration limited evidence rejected',hh={**health,'reason':'duration_limit'})
    rejects('missing thread row rejected',tt=threads[:-1]);rejects('missing system row rejected',ss=systems[:-1])
    rejects('duplicate identity rejected',tt=[*threads,threads[0]],hh={**health,'rows':len(threads)+1})
    rejects('orphan sample row rejected',tt=[*threads,{**threads[0],'sample':99}],hh={**health,'rows':len(threads)+1})
    ss=copy.deepcopy(systems)
    for i,s in enumerate(ss):s['utcStartNs']+=i*4_000_000;s['utcEndNs']+=i*4_000_000
    rejects('cumulative UTC drift rejected',ss=ss)
    ss=copy.deepcopy(systems);ss[1]['utcEndNs']+=20_000_000;rejects('within-snapshot clock jump rejected',ss=ss)
    ss=copy.deepcopy(systems);ss[-1]['processCreated100ns']+=1;rejects('process identity changed',ss=ss)
    ss=copy.deepcopy(systems)
    for i,s in enumerate(ss):s['processCpuNs']=i
    write(ss=ss);r=summarize(p,300,520);check(r['residualCpuS']<0,'non-atomic negative residual retained rather than clamped')
    print('PASS offline native boundary/classification fixtures')
def smoke(root):
    java=json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe'];classes=root/'classes';classes.mkdir()
    subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-d',str(classes),str(HERE/'NativeCpuFixture.java')],check=True)
    ready=root/'ready.txt';log=(root/'fixture.log').open('w');proc=subprocess.Popen([java,'-cp',str(classes),'NativeCpuFixture',str(ready),'4'],stdout=log,stderr=subprocess.STDOUT)
    try:
        until=time.monotonic()+10
        while not ready.exists() and proc.poll() is None and time.monotonic()<until:time.sleep(.02)
        check(ready.exists(),'Java fixture ready');check(int(ready.read_text())==proc.pid,'actual fixture PID')
        out=root/'actual';health=collector.collect(proc.pid,out);proc.wait(timeout=5)
        check(health['reason']=='target_exited' and health['error'] is None,'target exit naturally closes collector')
        ss=list(csv.DictReader((out/'native-system.csv').open()));tt=list(csv.DictReader((out/'native-threads.csv').open(encoding='utf-8')))
        check(len(ss)>=2 and len(ss)==health['samples'] and len(tt)==health['rows'],'actual completed samples/row counts')
        check(all(int(r['cpuNs'])==int(r['kernelNs'])+int(r['userNs']) and int(r['created100ns'])>0 for r in tt),'Win32 times and creation identity')
        check(any(r['name']=='native-probe-busy' and int(r['nameStatus'])>=0 for r in tt),'real Windows thread descriptions available')
        check(any(group(r['name'])=='jit_compiler' for r in tt) and any(group(r['name'])=='g1_gc' for r in tt),'real JVM compiler and GC thread names')
        a={(r['tid'],r['created100ns']):r for r in tt if r['sample']==ss[0]['sample']};b={(r['tid'],r['created100ns']):r for r in tt if r['sample']==ss[-1]['sample']}
        busy=[int(b[k]['cpuNs'])-int(a[k]['cpuNs']) for k in a.keys()&b.keys() if a[k]['name']==b[k]['name']=='native-probe-busy'];check(len(busy)==1 and busy[0]>0,'busy native CPU advances')
        before={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in out.iterdir()}
        try:collector.collect(os.getpid(),out,seconds=0)
        except FileExistsError:check(True,'existing evidence refuses overwrite')
        else:check(False,'existing evidence refuses overwrite')
        check(before=={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in out.iterdir()},'all existing bytes unchanged')
        check(health['collectorTotalCpuNs']>=health['sampleCpuNs']>=0,'self CPU exposes sample and total cost')
        print('ACTUAL_NATIVE_SMOKE',json.dumps({k:health[k] for k in ['samples','rows','threadReadFailures','nameFailures','sampleWallNs','sampleMaxWallNs','sampleCpuNs','collectorTotalCpuNs','elapsedS','reason']}))
    finally:
        if proc.poll() is None:proc.terminate();proc.wait(timeout=5)
        log.close()
def launch_checks():
    for filename in ('run_case.py','launch.py'):
        text=(HERE.parent/'game'/filename).read_text(encoding='utf-8');tree=ast.parse(text)
        if filename=='launch.py':nodes=next(n.body for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=='paths')
        else:nodes=tree.body
        statement=next(n for n in nodes if isinstance(n,ast.Assert) and 'FLIGHT_NATIVE_CPU' in ast.get_source_segment(text,n))
        for value in (None,'0','1','invalid'):
            env={} if value is None else {'FLIGHT_NATIVE_CPU':value};check(accepts(code([statement]),{'env':env,'os':types.SimpleNamespace(environ=env)})==(value in (None,'0','1')),'native switch default/valid guard '+filename)
    launch=(HERE.parent/'game/launch.py').read_text(encoding='utf-8')
    check("digest(run/'native-collector.py')==meta['nativeCollectorSha256']" in launch,'deployed helper hash verified')
    check("str(run/'native-collector.py')" in launch and 'native_helper.wait(timeout=3)' in launch and 'forced=True;native_helper.terminate()' in launch,'actual copied helper and explicit forced receipt')
def main():
    with tempfile.TemporaryDirectory(prefix='native-cpu-independent-') as td:
        root=Path(td);offline(root);launch_checks();smoke(root)
    print('PASS native CPU independent checks='+str(checks))
    print('LIMIT: one short Java21 process, not Minecraft; snapshot endpoint CPU reads are sequential/non-atomic and no stack-level cause is inferred')
if __name__=='__main__':main()
