"""Independent v4 target/default/launch-boundary checks. Never invokes either launcher."""
from pathlib import Path
import ast,hashlib,json,re,subprocess,tempfile,types,zipfile
ROOT=Path(__file__).resolve().parents[4];HERE=Path(__file__).resolve().parent
BENCH=Path('D:/CodexBuilds/flight-stalls-1211');BUILD=ROOT/'build/flight-trace'
checks=0
def check(value,label):
    global checks
    checks+=1
    assert value,label
def code(nodes):return compile(ast.fix_missing_locations(ast.Module(body=nodes,type_ignores=[])),'<actual launcher guards>','exec')
def accepts(program,scope):
    try:exec(program,scope);return True
    except AssertionError:return False
def main():
    launch=(ROOT/'tools/ai/flight_stalls_1211/game/launch.py').read_text(encoding='utf-8')
    run_case=(ROOT/'tools/ai/flight_stalls_1211/game/run_case.py').read_text(encoding='utf-8')
    for name in ('launch.py','run_case.py'):
        check((ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes(),'actual deployed launcher matches reviewed source '+name)
    tree=ast.parse(run_case);start=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='env')+1
    end=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='update')
    guard=code(tree.body[start:end])
    for trace in (None,'0','1'):
        for version in (None,'v1','v2','v3','v4','bogus'):
            for battle in (None,'0','1','bogus',''):
                env={k:v for k,v in [('FLIGHT_TRACE_PROBE',trace),('FLIGHT_TRACE_VERSION',version),('FLIGHT_BATTLE_ENABLED',battle)] if v is not None}
                expected=battle in (None,'0','1') and (battle!='0' or trace=='1' and version=='v4') and (trace!='1' or version in (None,'v1','v2','v3','v4'))
                scope={'env':env,'p':BENCH,'case':'pac-full'}
                check(accepts(guard,scope)==expected,'run_case environment matrix '+str((trace,version,battle)))
                if expected and battle=='0':check(Path(scope['env']['FLIGHT_PROBE'])==BENCH/'probe-trace-v4.jar','paused actual probe choice')
    path_fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths')
    start=next(i for i,n in enumerate(path_fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='battle')
    direct=code(path_fn.body[start:start+3])
    digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for version in ('v1','v2','v3','v4'):
        for probe_version in ('v3','v4'):
            env={'FLIGHT_BATTLE_ENABLED':'0','FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':version}
            check(accepts(direct,{'os':types.SimpleNamespace(environ=env),'digest':digest,'probe':BENCH/('probe-trace-'+probe_version+'.jar'),'HERE':BENCH})==(version=='v4' and probe_version=='v4'),'direct launch validates actual artifact '+str((version,probe_version)))
    for env,expected in [({},True),({'FLIGHT_BATTLE_ENABLED':'1'},True),({'FLIGHT_BATTLE_ENABLED':'0'},False),({'FLIGHT_BATTLE_ENABLED':'bad'},False)]:
        check(accepts(direct,{'os':types.SimpleNamespace(environ=env),'digest':digest,'probe':BENCH/'probe-trace-v4.jar','HERE':BENCH})==expected,'direct launch default/nontrace bounds')
    metadata=next(n.value for n in ast.walk(ast.parse(launch)) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Subscript) and isinstance(t.slice,ast.Constant) and t.slice.value=='battleEnabled' for t in n.targets))
    for env,expected in [({},True),({'FLIGHT_BATTLE_ENABLED':'1'},True),({'FLIGHT_BATTLE_ENABLED':'0'},False)]:check(eval(compile(ast.Expression(metadata),'<actual metadata>','eval'),{'os':types.SimpleNamespace(environ=env)})==expected,'metadata battle semantics')
    with zipfile.ZipFile(BENCH/'probe-trace-v4.jar') as z:
        targets=json.loads(z.read('trace-targets.json'));probe=z.read('flightperf/FlightPerfProbe.class');cfg=json.loads(z.read('flighttrace.mixins.json'))
    with zipfile.ZipFile(BENCH/'probe-trace-v3.jar') as z:before=json.loads(z.read('trace-targets.json'))
    check(targets[:len(before)]==before,'all previous exact targets/IDs retained')
    extra=targets[len(before):];check(len({r['target'] for r in extra})==6,'six added target groups')
    for r in extra:
        actual=(BUILD/(r['target']+'.javap.txt')).read_text(encoding='utf-8');check(r['method']+'(' in actual and 'descriptor: '+r['descriptor'] in actual,'actual declared target '+r['target'])
        matches=[p for p in (BUILD/'generated').glob('TraceTarget*.java') if 'targets="'+r['target']+'"' in p.read_text(encoding='utf-8')];check(len(matches)==1,'unique generated target class')
        text=matches[0].read_text(encoding='utf-8');check(text.count('method="'+r['method']+r['descriptor']+'"')==2,'HEAD/RETURN exact descriptor')
        check(matches[0].stem in cfg['client' if r['client'] else 'mixins'],'target registered in correct side')
    check(any(r['target'].endswith('GeoBlockRenderer') and r['method']=='m_6922_' for r in extra),'actual Geo block render instead of inherited defaultRender')
    generated=(BUILD/'generated/FlightPerfProbe.java').read_text(encoding='utf-8')
    match=re.search(r'data\.paused=(.*?);log\("BATTLE_BEGIN paused=',generated);check(match is not None,'single generated pause expression')
    expression=match[1].replace('System.getenv("FLIGHT_BATTLE_ENABLED")','env')
    check('if(PAC&&flight==300)' in generated and generated.count('FLIGHT_BATTLE_ENABLED')==1,'pause override only original PAC tick300 boundary')
    check('GLFW.glfwGetWindowAttrib' in generated and 'GLFW.GLFW_FOCUSED' in generated and 'mc.f_91080_==null?"none"' in generated,'focus/screen appended to original camera log')
    check(b'FLIGHT_BATTLE_ENABLED' in probe and b'glfwGetWindowAttrib' in probe and b' focused=' in probe,'compiled artifact contains changes')
    java=Path(json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe'])
    with tempfile.TemporaryDirectory(prefix='trace-v4-review-') as td:
        file=Path(td)/'PauseSemantics.java';file.write_text('public class PauseSemantics {static boolean paused(String env){return '+expression+';}public static void main(String[] args){if(paused(null)||paused("1")||!paused("0"))throw new AssertionError();System.out.println("PASS actual generated pause expression: default/1 battle on, 0 paused");}}')
        subprocess.run([str(java),'-m','jdk.compiler/com.sun.tools.javac.Main','-d',td,str(file)],check=True)
        subprocess.run([str(java),'-ea','-cp',td,'PauseSemantics'],check=True)
    print('PASS',checks,'v4 launch/default/metadata/artifact checks; no game launched')
    print('V4_SHA256',digest(BENCH/'probe-trace-v4.jar'),'targets',len(targets),'new',len(extra))
if __name__=='__main__':main()
