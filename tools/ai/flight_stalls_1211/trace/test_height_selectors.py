"""Independent v7 exact-selector and actual frozen-bytecode callsite verification."""
from pathlib import Path
import ast,hashlib,json,re,subprocess,types,zipfile
from validate_height_selectors import validate
from test_v4_probe import code,accepts
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BENCH=Path('D:/CodexBuilds/flight-stalls-1211')
checks=0
def check(v,label):
    global checks
    checks+=1
    assert v,label
def parse(raw):
    lines=raw.splitlines();found={}
    for i,line in enumerate(lines):
        if not line.startswith('  ') or line.startswith('    ') or '(' not in line or not line.endswith(';'):continue
        name=line.split('(')[0].split()[-1]
        if i+1>=len(lines) or 'descriptor:' not in lines[i+1]:continue
        desc=lines[i+1].split('descriptor:',1)[1].strip()
        end=next((j for j in range(i+2,len(lines)) if lines[j].startswith('  ') and not lines[j].startswith('    ') and '(' in lines[j] and lines[j].endswith(';')),len(lines))
        found[name+desc]='\n'.join(lines[i+2:end])
    return found
def calls(body,target,current_owner=None):
    owner,name,desc=re.fullmatch(r'L([^;]+);([^(:]+)(\(.*)',target).groups()
    prefix='(?:'+re.escape(owner+'.')+')?' if owner==current_owner else re.escape(owner+'.')
    return len(re.findall(r'// (?:InterfaceMethod|Method) '+prefix+re.escape(name+':'+desc)+r'(?:\s|$)',body))
def main():
    cp=str(BENCH/'candidate-1577fdd6c.jar');raws={};all_selectors=[]
    for path in sorted(HERE.glob('Height*Mixin.java')):
        src=path.read_text(encoding='utf-8');target=re.search(r'@Mixin\(targets="([^"]+)"',src)[1]
        raw=subprocess.run(['javap','-p','-s','-c','-classpath',cp,target],capture_output=True,text=True,encoding='utf-8',errors='replace',check=True).stdout
        methods=parse(raw);raws[target]=methods
        for annotation in re.findall(r'@(WrapOperation|Inject)\((.*?)\)\s*private',src,re.S):
            kind,body=annotation;selector=re.search(r'method="([^"]+)"',body)[1]
            check('(' in selector,'explicit descriptor '+path.name)
            check(selector in methods,'frozen target method '+selector)
            all_selectors.append((path.stem,selector))
            if kind=='WrapOperation':
                invoke=re.search(r'target="([^"]+)"',body)[1];count=calls(methods[selector],invoke,target.replace('.','/'))
                ordinal=re.search(r'ordinal=(\d+)',body)
                check(count>(int(ordinal[1]) if ordinal else 0),'actual INVOKE within selected method '+path.name)
                if path.name=='HeightProviderMixin.java':check(count==1,'private query contains exactly one prefetch')
    provider=raws['com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider']
    check(len([k for k in provider if k.startswith('query(')])==2,'real overload counterexample retained')
    wrong='query(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;J)Lcom/yourname/radaraddon/munition/terrain/TerrainResult;'
    prefetch='Lcom/yourname/radaraddon/munition/terrain/AmmoBaseHeightService;prefetch(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)I'
    check(wrong in provider and calls(provider[wrong],prefetch)==0,'valid public overload has no prefetch and must be rejected')
    source=(HERE/'HeightProviderMixin.java').read_text(encoding='utf-8')
    selector=re.search(r'method="([^"]+)"',source)[1]
    check(len(validate(source,cp))==1,'actual packaging guard accepts corrected private query')
    for bad,label in [(source.replace(selector,'query'),'reject bare overloaded query'),(source.replace(selector,wrong),'reject valid overload lacking callsite'),(source.replace(';prefetch(', ';missingPrefetch('),'reject nonexistent callee'),(source.replace(';)I"', ';)I",ordinal=1'), 'reject out of range ordinal')]:
        try:validate(bad,cp)
        except AssertionError:check(True,label)
        else:check(False,label)
    with zipfile.ZipFile(BENCH/'probe-trace-v7.jar') as z:
        manifest=z.read('trace-targets.json')
        for name,selector in all_selectors:check(selector.encode() in z.read('flightperf/trace/mixin/'+name+'.class'),'compiled selector '+name)
    with zipfile.ZipFile(BENCH/'probe-trace-v6.jar') as z:check(manifest==z.read('trace-targets.json'),'unchanged stage manifest')
    for name in ('launch.py','run_case.py'):check((ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes(),'deployed '+name)
    launch=(BENCH/'launch.py').read_text(encoding='utf-8');fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths')
    start=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='battle');end=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assert) and isinstance(n.test,ast.Call) and isinstance(n.test.func,ast.Name) and n.test.func.id=='all')
    digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for selected in ('v6','v7'):
        for mode in ('late','off'):
            scope=dict(os=types.SimpleNamespace(environ={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':'v7','FLIGHT_JFR_MODE':mode}),digest=digest,probe=BENCH/f'probe-trace-{selected}.jar',HERE=BENCH)
            check(accepts(code(fn.body[start:end]),scope)==(selected=='v7'),'v7 selected artifact authenticity')
    print('PASS exact selectors, real frozen INVOKE bodies and compiled artifact checks='+str(checks))
    print('V7_SHA256',hashlib.sha256((BENCH/'probe-trace-v7.jar').read_bytes()).hexdigest())
    print('LIMIT: bytecode verification is not a substitute for actual Mixin application during controlled launch')
if __name__=='__main__':main()
