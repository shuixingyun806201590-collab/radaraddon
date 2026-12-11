"""Narrow v6 provenance regression; no game startup and no production modifications."""
from pathlib import Path
import ast,csv,hashlib,json,os,subprocess,tempfile,types,zipfile
from test_v4_probe import ROOT,BENCH,BUILD,code,accepts
HERE=Path(__file__).resolve().parent
STUBS={
'com/llamalad7/mixinextras/injector/wrapoperation/Operation.java':'package com.llamalad7.mixinextras.injector.wrapoperation; public interface Operation<T>{T call(Object... args);}',
'com/llamalad7/mixinextras/injector/wrapoperation/WrapOperation.java':'package com.llamalad7.mixinextras.injector.wrapoperation; public @interface WrapOperation{String method();org.spongepowered.asm.mixin.injection.At at();int require();boolean remap();}',
'org/spongepowered/asm/mixin/Mixin.java':'package org.spongepowered.asm.mixin; public @interface Mixin{String targets();boolean remap();}',
'org/spongepowered/asm/mixin/injection/At.java':'package org.spongepowered.asm.mixin.injection; public @interface At{String value();String target() default "";int ordinal() default -1;}',
'org/spongepowered/asm/mixin/injection/Inject.java':'package org.spongepowered.asm.mixin.injection; public @interface Inject{String method();At at();int require();boolean remap();}',
'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java':'package org.spongepowered.asm.mixin.injection.callback; public class CallbackInfoReturnable<T>{public int getReturnValueI(){return 0;}}',
'net/minecraft/server/level/ServerLevel.java':'package net.minecraft.server.level;public class ServerLevel{}',
'net/minecraft/world/phys/Vec3.java':'package net.minecraft.world.phys;public class Vec3{public final double f_82479_,f_82481_;public Vec3(double x,double y,double z){f_82479_=x;f_82481_=z;}}',
'com/yourname/radaraddon/munition/terrain/TerrainResult.java':'package com.yourname.radaraddon.munition.terrain;public class TerrainResult{}',
'com/yourname/radaraddon/munition/terrain/AmmoHeightJob.java':'package com.yourname.radaraddon.munition.terrain;public class AmmoHeightJob{}',
'com/yourname/radaraddon/munition/terrain/AmmoHeightSample.java':'package com.yourname.radaraddon.munition.terrain;public record AmmoHeightSample(int maxHeight){}',
}
def main():
    java=json.loads((BENCH/'runs/20261211-123401-candidate-33ca0/settings.json').read_text())['javaExe']
    with tempfile.TemporaryDirectory(prefix='height-origins-independent-') as temp:
        td=Path(temp);files=[]
        for name,body in STUBS.items():
            p=td/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body);files.append(str(p))
        real=[HERE/'FlightHeightTrace.java',HERE/'HeightOriginsReview.java',*HERE.glob('Height*Mixin.java')]
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-d',str(td),*files,*map(str,real)],check=True)
        for mode in ('off','normal','limits','offerCutoff'):
            out=td/mode;env=dict(os.environ,FLIGHT_TRACE='0' if mode=='off' else '1')
            subprocess.run([java,'-ea','-cp',str(td),'flightperf.trace.HeightOriginsReview',mode,str(out)],env=env,check=True)
            rows=list(csv.DictReader((out/'height-origins.csv').open()))
            for r in rows:assert int(r['enqueueVisits'])==sum(int(r[k]) for k in ('newJobs','existingOrPending','rejected'))
            if mode=='normal':
                bysource={r['source']:r for r in rows}
                assert bysource['campaign_main_query']['horizontalLengthMilliBlocks']=='40000'
                assert bysource['other_query']['failedRequests']=='1'
                jobs=list(csv.DictReader((out/'height-jobs.csv').open()))
                assert jobs[0]['source']=='campaign_main_query'
                for j in jobs:
                    assert int(j['endNs'])>=int(j['startNs'])
                    assert int(j['cpuNs'])>=-1 and int(j['allocatedBytes'])>=-1
    launch=(ROOT/'tools/ai/flight_stalls_1211/game/launch.py').read_text(encoding='utf-8');rc=(ROOT/'tools/ai/flight_stalls_1211/game/run_case.py').read_text(encoding='utf-8')
    for name in ('launch.py','run_case.py'):assert (ROOT/'tools/ai/flight_stalls_1211/game'/name).read_bytes()==(BENCH/name).read_bytes()
    fn=next(n for n in ast.parse(launch).body if isinstance(n,ast.FunctionDef) and n.name=='paths')
    start=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='battle')
    end=next(i for i,n in enumerate(fn.body) if isinstance(n,ast.Assert) and isinstance(n.test,ast.Call) and isinstance(n.test.func,ast.Name) and n.test.func.id=='all')
    direct=code(fn.body[start:end]);digest=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
    for mode in ('late','off'):
        for selected in ('v5','v6'):
            env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':'v6','FLIGHT_JFR_MODE':mode}
            assert accepts(direct,dict(os=types.SimpleNamespace(environ=env),digest=digest,probe=BENCH/f'probe-trace-{selected}.jar',HERE=BENCH))==(selected=='v6')
    tree=ast.parse(rc);start=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id=='env')+1
    end=next(i for i,n in enumerate(tree.body) if isinstance(n,ast.Expr) and isinstance(n.value,ast.Call) and isinstance(n.value.func,ast.Attribute) and n.value.func.attr=='update')
    for mode in ('late','off'):
        for battle in ('0','1'):
            scope=dict(env={'FLIGHT_TRACE_PROBE':'1','FLIGHT_TRACE_VERSION':'v6','FLIGHT_JFR_MODE':mode,'FLIGHT_BATTLE_ENABLED':battle},p=BENCH,case='pac-full')
            assert accepts(code(tree.body[start:end]),scope)
            assert scope['env']['FLIGHT_PROBE']==str(BENCH/'probe-trace-v6.jar')
    with zipfile.ZipFile(BENCH/'probe-trace-v6.jar') as z:
        targets=z.read('trace-targets.json');cfg=json.loads(z.read('flighttrace.mixins.json'))
        for name in ('HeightCampaignMixin','HeightProviderMixin','HeightQueueMixin','HeightWorkerMixin'):assert name in cfg['mixins']
        assert 'flightperf/trace/FlightHeightTrace.class' in z.namelist()
    with zipfile.ZipFile(BENCH/'probe-trace-v5.jar') as z:assert targets==z.read('trace-targets.json')
    print('PASS provenance CSV conservation, bounded storage, source identity, launcher v6 guards and unchanged 78 scopes')
    print('LIMIT: counted Minecraft operations and annotation stubs; actual Mixin application requires controlled runtime load')
if __name__=='__main__':main()
