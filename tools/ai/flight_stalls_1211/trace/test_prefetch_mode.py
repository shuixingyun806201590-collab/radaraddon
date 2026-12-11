"""Only v8 single-variable prefetch switch; no old core suite or game launch."""
from pathlib import Path
import ast,hashlib,json,os,subprocess,tempfile,types,zipfile
from test_height_origins import STUBS,HERE,ROOT,BENCH
from test_v4_probe import code,accepts
def main():
    java=json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe']
    stubs=dict(STUBS)
    stubs['net/minecraft/world/phys/Vec3.java']='package net.minecraft.world.phys;public class Vec3{public final double f_82479_,f_82480_,f_82481_;public Vec3(double x,double y,double z){f_82479_=x;f_82480_=y;f_82481_=z;}public Vec3 m_82490_(double s){return new Vec3(f_82479_*s,f_82480_*s,f_82481_*s);}}'
    with tempfile.TemporaryDirectory(prefix='prefetch-mode-independent-') as td:
        td=Path(td);files=[]
        for name,body in stubs.items():
            p=td/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body);files.append(str(p))
        real=[HERE/'FlightHeightTrace.java',HERE/'HeightOriginsReview.java',HERE/'PrefetchModeReview.java',*HERE.glob('Height*Mixin.java')]
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-d',str(td),*files,*map(str,real)],check=True)
        for mode in (None,'legacy80','tick20'):
            env=dict(os.environ,FLIGHT_TRACE='1');env.pop('FLIGHT_PREFETCH_MODE',None)
            if mode:env['FLIGHT_PREFETCH_MODE']=mode
            subprocess.run([java,'-ea','-cp',str(td),'flightperf.trace.PrefetchModeReview',str(td/(mode or 'default'))],env=env,check=True)
    checks=0
    rc=(ROOT/'tools/ai/flight_stalls_1211/game/run_case.py').read_text(encoding='utf-8');launch=(ROOT/'tools/ai/flight_stalls_1211/game/launch.py').read_text(encoding='utf-8')
    tree=ast.parse(rc);start=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='env')+1;end=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='update');guard=code(tree.body[start:end])
    fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths');start=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='prefetch_mode');end=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assert) and isinstance(n.test,ast.Call) and isinstance(n.test.func,ast.Name) and n.test.func.id=='all');direct=code(fn.body[start:end]);digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for mode in ('legacy80','tick20','invalid'):
        for trace in ('0','1'):
            for version in ('v7','v8'):
                for case in ('low','pac','pac-full'):
                    env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':version,'FLIGHT_TRACE':trace,'FLIGHT_PREFETCH_MODE':mode,'FLIGHT_CASE':case}
                    expected=mode=='legacy80' or mode=='tick20' and trace=='1' and version=='v8' and case in ('pac','pac-full')
                    scope=dict(env=env.copy(),p=BENCH,case=case);assert accepts(guard,scope)==expected,(mode,trace,version,case);checks+=1
                    for artifact in ('v7','v8'):
                        valid=expected and artifact==version
                        assert accepts(direct,dict(os=types.SimpleNamespace(environ=env),digest=digest,probe=BENCH/f'probe-trace-{artifact}.jar',HERE=BENCH))==valid,(mode,trace,version,case,artifact);checks+=1
    for name in ('launch.py','run_case.py'):assert (ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes();checks+=1
    env={'FLIGHT_TRACE_PROBE':'0','FLIGHT_TRACE_VERSION':'v8','FLIGHT_TRACE':'1','FLIGHT_PREFETCH_MODE':'tick20','FLIGHT_CASE':'pac-full'}
    assert not accepts(guard,dict(env=env.copy(),p=BENCH,case='pac-full'));checks+=1
    assert not accepts(direct,dict(os=types.SimpleNamespace(environ=env),digest=digest,probe=BENCH/'probe-trace-v8.jar',HERE=BENCH));checks+=1
    with zipfile.ZipFile(BENCH/'probe-trace-v8.jar') as z:
        manifest=z.read('trace-targets.json');assert b'FLIGHT_PREFETCH_MODE' in z.read('flightperf/trace/FlightHeightTrace.class');assert b'm_82490_' in z.read('flightperf/trace/mixin/HeightProviderMixin.class')
    with zipfile.ZipFile(BENCH/'probe-trace-v7.jar') as z:assert manifest==z.read('trace-targets.json')
    from build_trace import CP_TEXT
    from test_height_selectors import parse
    raw=subprocess.run(['javap','-p','-s','-c','-classpath',CP_TEXT,'net.minecraft.world.phys.Vec3'],capture_output=True,text=True,check=True).stdout
    methods=parse(raw);scale=methods['m_82490_(D)Lnet/minecraft/world/phys/Vec3;'];multiply=methods['m_82542_(DDD)Lnet/minecraft/world/phys/Vec3;']
    assert scale.count('dload_1')==3 and 'm_82542_:(DDD)Lnet/minecraft/world/phys/Vec3;' in scale
    assert multiply.count('dmul')==3 and 'class net/minecraft/world/phys/Vec3' in multiply and 'putfield' not in multiply
    print('PASS actual Vec3 scalar multiplier delegates three equal axes and allocates a new immutable vector')
    print('PASS v8 launch guards/deployed copies checks='+str(checks)+'; unchanged 78 scopes; compiled mode/scale present')
    print('V8_SHA256',digest(BENCH/'probe-trace-v8.jar'))
    print('LIMIT: counted operations and Vec3 fixture; runtime Mixin application still requires controlled launch')
if __name__=='__main__':main()
