"""Only v5 JFR mode gates and preserved launch timing; no game or recording starts."""
from pathlib import Path
import ast,hashlib,json,os,re,subprocess,tempfile,types,zipfile
from test_v4_probe import ROOT,BENCH,BUILD,code,accepts
checks=0
def check(v,why):
    global checks
    checks+=1
    assert v,why
def block(text,start):
    at=text.index(start);opening=text.index('{',at);depth=1;i=opening+1
    while depth:
        depth+=(text[i]=='{')-(text[i]=='}');i+=1
    return text[at:i]
JAVA=r'''
import java.nio.file.*;import java.util.*;
public class JfrGateFixture {
 static int checks,age,setupAge=100,firstFlight;static boolean mounted=true,started,VALIDATE_ICONS=false,iconsValidated,PAC=true;
 static final Object ship=new Object(),p=new Object(),level=new Object();static final Path OUT=Path.of("unused");
 static FixtureRecording recording;static final boolean JFR_DISABLED=__DISABLED__;
 static void log(String s){}static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static class CampaignSavedData{static boolean pacTestReset;static CampaignSavedData get(Object x){return new CampaignSavedData();}}
 static class VsPhysics{static void setStatic(Object x,boolean b){}}
 static class CraftSessions{static String enable(Object p,boolean b,int speed){return null;}}
 static class FixtureConfiguration{static Object getConfiguration(String s){return new Object();}}
 static class FixtureRecording{static int constructions,starts,stops,dumps,closes;FixtureRecording(Object c){constructions++;}void setMaxSize(long v){}FixtureRecording enable(String s){return this;}FixtureRecording withThreshold(java.time.Duration d){return this;}FixtureRecording withPeriod(java.time.Duration d){return this;}void start(){starts++;}void stop(){stops++;}void dump(Path p){dumps++;}void close(){closes++;}}
 static void tick(){__RECORD__ __FLIGHT__}
 static void finish(){__FINISH__}
 public static void main(String[] args){
  for(age=100;age<420;age++){tick();check(!started,"never starts before original 320-tick warmup");}
  check((JFR_DISABLED?0:1)==FixtureRecording.constructions,"OFF constructs no Recording; default/late constructs once");
  check((JFR_DISABLED?0:1)==FixtureRecording.starts,"OFF starts no Recording");
  VALIDATE_ICONS=true;age=420;tick();check(!started,"icon gate retained");iconsValidated=true;CampaignSavedData.pacTestReset=true;tick();check(!started,"PAC reset gate retained");CampaignSavedData.pacTestReset=false;mounted=false;tick();check(!started,"mount gate retained");mounted=true;age=421;tick();check(!started,"original 20-tick cadence retained");age=440;tick();check(started,"eligible original cadence starts");finish();check(FixtureRecording.dumps==(JFR_DISABLED?0:1)&&FixtureRecording.closes==(JFR_DISABLED?0:1),"OFF never dumps/closes null Recording");
  System.out.println("PASS JFR_GATE mode="+(JFR_DISABLED?"off":"late")+" checks="+checks+" constructions="+FixtureRecording.constructions);
 }
}
'''
def main():
    launch=(ROOT/'tools/ai/flight_stalls_1211/game/launch.py').read_text();rc=(ROOT/'tools/ai/flight_stalls_1211/game/run_case.py').read_text()
    for name in ('launch.py','run_case.py'):check((ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes(),'actual deployed '+name)
    tree=ast.parse(rc);start=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='env')+1
    end=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='update');guard=code(tree.body[start:end])
    for trace in (None,'0','1'):
        for version in (None,'v1','v2','v3','v4','v5'):
            for mode in (None,'late','off','invalid'):
                env={k:v for k,v in [('FLIGHT_TRACE_PROBE',trace),('FLIGHT_TRACE_VERSION',version),('FLIGHT_JFR_MODE',mode)] if v is not None}
                expected=mode in (None,'late','off') and (mode!='off' or trace=='1' and version=='v5')
                scope={'env':env,'p':BENCH,'case':'pac-full'};check(accepts(guard,scope)==expected,'run_case JFR matrix '+str((trace,version,mode)))
                if expected and mode=='off':check(Path(scope['env']['FLIGHT_PROBE'])==BENCH/'probe-trace-v5.jar','OFF selects v5')
    fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths');start=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='battle');end=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assert) and isinstance(n.test,ast.Call) and isinstance(n.test.func,ast.Name) and n.test.func.id=='all');direct=code(fn.body[start:end])
    digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for version in ('v1','v2','v3','v4','v5'):
        for selected in ('v4','v5'):
            env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':version,'FLIGHT_JFR_MODE':'off'}
            check(accepts(direct,{'os':types.SimpleNamespace(environ=env),'digest':digest,'probe':BENCH/('probe-trace-'+selected+'.jar'),'HERE':BENCH})==(version=='v5' and selected=='v5'),'direct OFF validates actual artifact')
    worker=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='worker')
    metadata=[n for n in worker.body if "meta['jfr']" in (ast.get_source_segment(launch,n) or '') or "meta['jfrMode']" in (ast.get_source_segment(launch,n) or '')]
    check(len(metadata)==3,'isolated actual JFR metadata statements')
    for mode,want in [(None,'profile-from-probe'),('late','profile-from-probe'),('off','off')]:
        env={'FLIGHT_TRACE_VERSION':'v5','CLOUD_DIAGNOSTICS':'user-pac-full-turns'}
        if mode is not None:env['FLIGHT_JFR_MODE']=mode
        scope={'meta':{'jfr':'off'},'os':types.SimpleNamespace(environ=env)};exec(code(metadata),scope);check(scope['meta']['jfr']==want and scope['meta']['jfrMode']==(mode or 'late'),'metadata accurately distinguishes off/late')
    generated=(BUILD/'generated/FlightPerfProbe.java').read_text();check(generated.count('new jdk.jfr.Recording(')==1,'only one Recording construction site')
    record=block(generated,'if(!JFR_DISABLED&&mounted&&!started&&recording==null');flight=block(generated,'if(mounted&&!started&&(recording!=null||JFR_DISABLED)');finish=block(generated,'if(recording!=null){recording.stop();')
    disabled=re.search(r'JFR_DISABLED=(.*?);',generated)[1]
    with zipfile.ZipFile(BENCH/'probe-trace-v5.jar') as z:
        targets=z.read('trace-targets.json');compiled=z.read('flightperf/FlightPerfProbe.class')
    with zipfile.ZipFile(BENCH/'probe-trace-v4.jar') as z:check(targets==z.read('trace-targets.json'),'no unrelated target changes')
    check(b'JFR_DISABLED' in compiled and b'FLIGHT_JFR_MODE' in compiled,'switch present in compiled artifact')
    source=JAVA.replace('__DISABLED__',disabled).replace('__RECORD__',record).replace('__FLIGHT__',flight).replace('__FINISH__',finish).replace('jdk.jfr.Recording','FixtureRecording').replace('jdk.jfr.Configuration','FixtureConfiguration')
    java=json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe']
    with tempfile.TemporaryDirectory(prefix='trace-v5-review-') as td:
        file=Path(td)/'JfrGateFixture.java';file.write_text(source,encoding='utf-8');subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-d',td,str(file)],check=True)
        for mode in (None,'late','off'):
            env=os.environ.copy();env.pop('FLIGHT_JFR_MODE',None)
            if mode:env['FLIGHT_JFR_MODE']=mode
            subprocess.run([java,'-ea','-cp',td,'JfrGateFixture'],env=env,check=True)
    print('PASS',checks,'v5 actual gate/metadata/artifact checks; Recording and game calls are explicit counted fixtures')
    print('V5_SHA256',digest(BENCH/'probe-trace-v5.jar'))
if __name__=='__main__':main()
