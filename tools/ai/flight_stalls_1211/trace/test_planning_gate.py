"""V9 planning-only review: real gate, exact bytecode descriptors, launcher guards."""
from pathlib import Path
import ast,hashlib,json,os,re,subprocess,tempfile,types,zipfile
from test_v4_probe import ROOT,BENCH,code,accepts
from test_height_selectors import parse
HERE=Path(__file__).resolve().parent
def main():
    java=json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe']
    with tempfile.TemporaryDirectory(prefix='planning-gate-independent-') as td:
        td=Path(td);subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-d',str(td),str(HERE/'FlightPlanningGate.java'),str(HERE/'PlanningGateReview.java')],check=True)
        for mode in ('default','run','phase','interrupt','timeout','finish'):
            env=os.environ.copy();env.pop('FLIGHT_PLANNING_MODE',None)
            if mode!='default':env['FLIGHT_PLANNING_MODE']='run' if mode=='run' else 'hold'
            subprocess.run([java,'-ea','-cp',str(td),'flightperf.trace.PlanningGateReview',mode,str(td/mode)],env=env,check=True,timeout=8)
    checks=0
    jar=BENCH/'probe-trace-v9.jar'
    with zipfile.ZipFile(jar) as z:
        cfg=json.loads(z.read('flighttrace.mixins.json'));manifest=z.read('trace-targets.json')
        for name in ('PlanningRoadMixin','PlanningCityMixin'):
            source=(HERE/(name+'.java')).read_text(encoding='utf-8');owner=re.search(r'@Mixin\(targets="([^"]+)"',source)[1];selector=re.search(r'method="([^"]+)"',source)[1]
            raw=subprocess.run(['javap','-p','-s','-c','-classpath',str(BENCH/'candidate-1577fdd6c.jar'),owner],capture_output=True,text=True,check=True).stdout
            assert selector in parse(raw);assert '@At("HEAD")' in source and 'cancellable' not in source and '.cancel(' not in source and '.setReturnValue(' not in source
            assert selector.encode() in z.read('flightperf/trace/mixin/'+name+'.class') and name in cfg['mixins'];checks+=3
            compiled=subprocess.run(['javap','-p','-v','-classpath',str(jar),'flightperf.trace.mixin.'+name],capture_output=True,text=True,check=True).stdout
            assert 'value="HEAD"' in compiled and 'cancellable=true' not in compiled and '.cancel:' not in compiled and '.setReturnValue:' not in compiled;checks+=1
        assert b'FLIGHT_PLANNING_MODE' in z.read('flightperf/trace/FlightPlanningGate.class');checks+=1
    with zipfile.ZipFile(BENCH/'probe-trace-v8.jar') as z:assert manifest==z.read('trace-targets.json');checks+=1
    rc=(ROOT/'tools/ai/flight_stalls_1211/game/run_case.py').read_text(encoding='utf-8');launch=(ROOT/'tools/ai/flight_stalls_1211/game/launch.py').read_text(encoding='utf-8')
    tree=ast.parse(rc);start=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='env')+1;end=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='update');guard=code(tree.body[start:end])
    fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths');start=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='planning');end=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assert) and isinstance(n.test,ast.Call) and isinstance(n.test.func,ast.Name) and n.test.func.id=='all');direct=code(fn.body[start:end]);digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for mode in (None,'run','hold','invalid'):
        for trace in ('0','1'):
            for version in ('v8','v9'):
                for case in ('low','pac','pac-full'):
                    env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':version,'FLIGHT_TRACE':trace,'FLIGHT_CASE':case}
                    if mode is not None:env['FLIGHT_PLANNING_MODE']=mode
                    expected=mode in (None,'run') or mode=='hold' and trace=='1' and version=='v9' and case in ('pac','pac-full')
                    assert accepts(guard,dict(env=env.copy(),p=BENCH,case=case))==expected,(mode,trace,version,case);checks+=1
                    for artifact in ('v8','v9'):
                        assert accepts(direct,dict(os=types.SimpleNamespace(environ=env),digest=digest,probe=BENCH/f'probe-trace-{artifact}.jar',HERE=BENCH))==(expected and artifact==version),(mode,trace,version,case,artifact);checks+=1
    for name in ('launch.py','run_case.py'):assert (ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes();checks+=1
    for extra in ({'FLIGHT_TRACE_PROBE':'0'},{'FLIGHT_PREFETCH_MODE':'tick20'}):
        env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':'v9','FLIGHT_TRACE':'1','FLIGHT_PLANNING_MODE':'hold','FLIGHT_CASE':'pac-full',**extra}
        assert not accepts(guard,dict(env=env.copy(),p=BENCH,case='pac-full'));checks+=1
        assert not accepts(direct,dict(os=types.SimpleNamespace(environ=env),digest=digest,probe=jar,HERE=BENCH));checks+=1
    print('PASS planning exact HEAD/non-cancel hooks, unchanged stages, launch/artifact boundaries checks='+str(checks))
    print('V9_SHA256',digest(jar))
    print('LIMIT: standalone gate threads and bytecode checks; real Mixin application and actual worker hold require controlled launch. Watchdog prior elapsed time is not reset.')
if __name__=='__main__':main()
