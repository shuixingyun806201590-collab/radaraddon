"""Generate exact SRG companion Mixins from the jars actually used by the frozen full-pack test."""
from pathlib import Path
import argparse,hashlib,io,json,os,re,subprocess,zipfile
from validate_height_selectors import validate as validate_height_selectors

HERE=Path(__file__).resolve().parent
BENCH=Path('D:/CodexBuilds/flight-stalls-1211')
ROOT=HERE.parents[3]
BUILD=ROOT/'build/flight-trace';BUILD.mkdir(parents=True,exist_ok=True)
recipe=Path('D:/CodexBuilds/radar-bench-1129/chunk-r1-1201/build.py')
context={'__file__':str(recipe)}
exec(recipe.read_text(encoding='utf-8').split('cls=p/')[0],context)
PACK=context['PACK']
CP=[BENCH/'candidate-1577fdd6c.jar',*context['cp'],PACK/'mods/embeddium-0.3.31+mc1.20.1.jar',PACK/'mods/XaerosWorldMap_1.38.8_Forge_1.20.jar',PACK/'mods/geckolib-forge-1.20.1-4.7.jar',PACK/'mods/valkyrienskies-120-2.3.0-beta.10.jar']
CP_TEXT=os.pathsep.join(map(str,CP))
PREFIX='com.yourname.radaraddon.'
# First two must retain IDs 0/1; all other IDs are written to the versioned target manifest.
REQUESTS=[
 ('net.minecraft.client.Minecraft','m_91383_',True,True),
 ('net.minecraft.server.MinecraftServer','m_5705_',False,True),
 ('net.minecraft.client.Minecraft','m_91398_',True,False),
 ('net.minecraft.client.renderer.GameRenderer','m_109093_',True,False),
 ('net.minecraft.client.renderer.LevelRenderer','m_109599_',True,False),
 ('com.mojang.blaze3d.systems.RenderSystem','flipFrame',True,False),
 ('net.minecraft.client.multiplayer.ClientLevel','m_104804_',True,False),
 ('me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer','renderBlockEntities',True,False),
 ('me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer','renderGlobalBlockEntities',True,False),
 ('xaero.map.MapProcessor','onRenderProcess',True,False),
 (PREFIX+'fleet.client.SamModels','raw',True,False),
 (PREFIX+'fleet.client.FleetLauncherRenderer','draw',True,False),
 (PREFIX+'fleet.client.FleetMissileRenderer','m_7392_',True,False),
 (PREFIX+'dhground.client.DhGroundMesh','render',True,False),
 ('net.minecraft.server.level.ServerLevel','m_8793_',False,False),
 ('net.minecraft.server.level.ServerChunkCache','m_201698_',False,False),
 ('net.minecraft.server.level.ServerChunkCache','m_8490_',False,False),
 ('net.minecraft.world.level.Level','m_46463_',False,False),
 (PREFIX+'campaign.CampaignRuntime','run',False,False),
 (PREFIX+'campaign.CampaignCombat','tick',False,False),
 (PREFIX+'campaign.CampaignCombat','step',False,False),
 (PREFIX+'campaign.CampaignThreats','tick',False,False),
 (PREFIX+'campaign.CampaignBases','place',False,False),
 (PREFIX+'fleet.FleetLauncherBlockEntity','advance',False,False),
 (PREFIX+'fleet.FleetCruisemissileEntity','m_8119_',False,False),
 (PREFIX+'munition.terrain.AmmoHeightWorker','sample',False,True),
 (PREFIX+'campaign.CampaignRoadJob','run',False,True),
 (PREFIX+'campaign.CampaignCities','tick',False,False),
 (PREFIX+'dhground.DhGroundObjectServer','onTick',False,False),
 (PREFIX+'vs2.VsDenseTerrainFast','build',False,False),
 (PREFIX+'vs2.TaovHelmPenaltyFix','rescanTaovHelms',False,False),
 ('flightperf.FlightPerfProbe','server',False,False),
 ('flightperf.FlightPerfProbe','client',True,False),
 ('flightperf.FlightPerfProbe','frame',True,False),
]
DETAIL_REQUESTS=[
 ('net.minecraft.client.renderer.GameRenderer','m_109089_',True,False),
 ('net.minecraftforge.client.gui.overlay.ForgeGui','m_280421_',True,False),
 ('net.minecraft.client.renderer.LevelRenderer','m_172993_',True,False),
 ('net.minecraft.client.renderer.LevelRenderer','m_109517_',True,False),
 ('net.minecraft.client.renderer.texture.TextureManager','m_7673_',True,False),
 ('net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher','m_112267_',True,False),
 ('com.mojang.blaze3d.systems.RenderSystem','replayQueue',True,False),
 ('net.minecraft.server.MinecraftServer','m_130012_',False,True),
 ('net.minecraft.util.thread.BlockableEventLoop','m_18699_',False,False),
 ('net.minecraft.server.level.ServerLevel','m_8647_',False,False),
 ('net.minecraft.client.player.LocalPlayer','m_8119_',True,False),
 (PREFIX+'campaign.client.CampaignVisuals','render',True,False),
 (PREFIX+'fleet.client.FleetModels','missile',True,False),
 (PREFIX+'fleet.client.SamModels','missile',True,False),
 (PREFIX+'client.bb.BBModelRenderer','renderFaces',True,False),
 (PREFIX+'client.TieredAirborneRadarItemRenderer','m_108829_',True,False),
 (PREFIX+'dhground.client.DhGroundClient','onClientTick',True,False),
 (PREFIX+'dhground.client.DhGroundMesh','tick',True,False),
 (PREFIX+'dhground.client.DhGroundObjectClient','tick',True,False),
 (PREFIX+'dhground.client.DhGroundObjectClient','prune',True,False),
 (PREFIX+'dhground.client.DhGroundObjectClient','startBuild',True,False),
 (PREFIX+'dhground.client.DhGroundObjectClient','draw',True,False),
 (PREFIX+'dhground.client.DhGroundMeshClouds','draw',True,False),
 (PREFIX+'munition.terrain.AmmoBaseHeightService','prefetch',False,False),
 (PREFIX+'munition.terrain.AmmoBaseHeightService','prefetchChunkFree',False,False),
 (PREFIX+'munition.terrain.AmmoBaseHeightService','offer',False,False),
 (PREFIX+'munition.terrain.AmmoBaseHeightService','surfaceForMotion',False,False),
 (PREFIX+'munition.terrain.AmmoTerrainProvider','queryFlight',False,False),
 (PREFIX+'munition.terrain.AmmoChunkLeases','request',False,False),
 (PREFIX+'munition.terrain.AmmoChunkLeases','tick',False,False),
 ('xaero.map.file.worldsave.WorldDataReader','lambda$buildRegion$1',True,False),
 ('net.minecraft.server.level.ServerChunkCache','m_8419_',False,False),
 (PREFIX+'dhground.client.DhGroundNearCoverage','sample',True,False),
 (PREFIX+'dhground.client.DhGroundMesh','drawTiers',True,False),
 ('software.bernie.geckolib.renderer.GeoBlockRenderer','m_6922_',True,False),
 ('net.minecraft.client.renderer.texture.SpriteContents$InterpolationData','m_245152_',True,False),
 ('org.valkyrienskies.mod.common.util.EntityShipCollisionUtils','adjustEntityMovementForShipCollisions',False,False),
 ('net.minecraft.client.gui.Gui','m_280518_',True,False),
]

def run(args):
    p=subprocess.run(args,capture_output=True,text=True,encoding='utf-8',errors='replace')
    if p.returncode:raise RuntimeError(p.stdout+'\n'+p.stderr)
    return p.stdout

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--version',choices=['v9'],default='v9');args=parser.parse_args()
    generated=BUILD/'generated';generated.mkdir(exist_ok=True)
    classes=BUILD/'classes';classes.mkdir(exist_ok=True)
    manifest=[];parsed={};groups={};roots=[]
    with zipfile.ZipFile(PACK/'mods/embeddium-0.3.31+mc1.20.1.jar') as outer:
        with zipfile.ZipFile(io.BytesIO(outer.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:
            extras=BUILD/'mixinextras-0.3.5.jar';extras.write_bytes(nested.read('META-INF/jars/MixinExtras-0.3.5.jar'))
    fullcp=CP_TEXT+os.pathsep+str(BENCH/'probe-gpu-v2.jar')+os.pathsep+str(extras)
    for target,name,client,root in REQUESTS+DETAIL_REQUESTS:
        if target not in parsed:
            raw=run(['javap','-p','-s','-classpath',fullcp,target])
            (BUILD/(target+'.javap.txt')).write_text(raw,encoding='utf-8')
            lines=raw.splitlines();methods=[]
            for i,line in enumerate(lines):
                if '(' not in line or not line.rstrip().endswith(';'):continue
                sig=line.strip();method=sig.split('(')[0].split()[-1]
                if i+1<len(lines) and 'descriptor:' in lines[i+1]:methods.append((method,lines[i+1].split('descriptor:',1)[1].strip(),' static ' in ' '+sig))
            parsed[target]=methods
        found=[m for m in parsed[target] if m[0]==name]
        if not found:raise RuntimeError('No actual method: '+target+'.'+name)
        for method,desc,static in found:
            idx=len(manifest)
            if idx>=128:raise RuntimeError('Too many stage IDs')
            row=dict(id=idx,target=target,method=method,descriptor=desc,static=static,client=client,root=root)
            manifest.append(row);groups.setdefault((target,client),[]).append(row)
            if root:roots.append(idx)
    assert manifest[0]['method']=='m_91383_' and manifest[1]['method']=='m_5705_'
    files=[];cfg=dict(required=True,minVersion='0.8',package='flightperf.trace.mixin',compatibilityLevel='JAVA_17',mixins=[],client=[])
    for number,((target,client),rows) in enumerate(groups.items()):
        cls='TraceTarget'+str(number);cfg['client' if client else 'mixins'].append(cls)
        body=['package flightperf.trace.mixin;','import org.spongepowered.asm.mixin.Mixin;','import org.spongepowered.asm.mixin.injection.*;','import org.spongepowered.asm.mixin.injection.callback.*;','import flightperf.trace.FlightTrace;',f'@Mixin(targets="{target}",remap=false,priority=1)',f'public abstract class {cls} {{']
        for row in rows:
            idx=row['id'];callback='CallbackInfo' if row['descriptor'].endswith('V') else 'CallbackInfoReturnable<?>'
            for where,action in [('HEAD','enter'),('RETURN','exit')]:
                body.append('@Inject(method="'+row['method']+row['descriptor']+'",at=@At("'+where+'"),require=1,remap=false)')
                body.append('private '+('static ' if row['static'] else '')+'void trace$'+action+str(idx)+'('+callback+' ci){FlightTrace.'+action+'('+str(idx)+');}')
        body.append('}');f=generated/(cls+'.java');f.write_text('\n'.join(body),encoding='utf-8');files.append(f)
    rootsfile=generated/'TraceRoots.java';rootsfile.write_text('package flightperf.trace; final class TraceRoots {static boolean isRoot(int id){return '+ ' || '.join('id=='+str(i) for i in roots)+';}}',encoding='utf-8');files.append(rootsfile)
    # Keep gameplay fixture identical; only add tracing phase/finish and observe its own handlers.
    source=(BENCH/'FlightPerfProbe.java').read_text(encoding='utf-8')
    assert source.count('flight++;serverTimes[flight]')==1 and source.count('FlightGpuCapture.finish();')==1
    source=source.replace('flight++;serverTimes[flight]','flight++;flightperf.trace.FlightTrace.phase(flight);serverTimes[flight]')
    source=source.replace('FlightGpuCapture.finish();','flightperf.trace.FlightTrace.finish();\n    FlightGpuCapture.finish();')
    battle='data.paused=false;log("BATTLE_BEGIN node="'
    assert source.count(battle)==1
    source=source.replace(battle,'data.paused="0".equals(System.getenv("FLIGHT_BATTLE_ENABLED"));log("BATTLE_BEGIN paused="+data.paused+" node="')
    camera='+" pos="+mc.f_91074_.m_20182_()'
    assert source.count(camera)==1
    source=source.replace(camera,camera+'+" focused="+org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(mc.m_91268_().m_85439_(),org.lwjgl.glfw.GLFW.GLFW_FOCUSED)+" screen="+(mc.f_91080_==null?"none":mc.f_91080_.getClass().getName())')
    # Append bounded server-thread counters to the existing once-per-20-ticks TRACK write.
    # Keep them in both ON/OFF probes; no additional synchronous writes or game mutations.
    counter_marker='+" missiles="+missiles+" "+CraftSessions.diagnostic(p)'
    assert source.count(counter_marker)==1
    terrain=PREFIX+'munition.terrain.'
    counters=[('shots',PREFIX+'campaign.CampaignCombat.shots(level).size()'),
              ('heightPending',terrain+'AmmoBaseHeightService.pending(level)'),
              ('heightCached',terrain+'AmmoBaseHeightService.cached(level)'),
              ('heightRejected',terrain+'AmmoBaseHeightService.rejected(level)'),
              ('leaseActive',terrain+'AmmoChunkLeases.active(level)'),
              ('leasePending',terrain+'AmmoChunkLeases.pending(level)'),
              ('leaseRejected',terrain+'AmmoChunkLeases.rejected(level)')]
    suffix=''.join('+" '+name+'="+'+call for name,call in counters)
    source=source.replace(counter_marker,'+" missiles="+missiles'+suffix+'+" "+CraftSessions.diagnostic(p)')
    marker='recording.start();log("JFR_WARM ns="'
    assert source.count(marker)==1
    extra='recording.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10));'
    for event in ('jdk.ThreadPark','jdk.JavaMonitorEnter','jdk.JavaMonitorWait','jdk.FileRead','jdk.FileWrite'):
        extra+='recording.enable("'+event+'").withThreshold(java.time.Duration.ofMillis(2));'
    source=source.replace(marker,extra+marker)
    # OFF does not construct a Recording; retain the original >=320 tick flight start.
    for before,after in [
        ('static jdk.jfr.Recording recording;', 'static jdk.jfr.Recording recording;static final boolean JFR_DISABLED="off".equals(System.getenv("FLIGHT_JFR_MODE"));'),
        ('if(mounted&&!started&&recording==null&&age-setupAge>=160)', 'if(!JFR_DISABLED&&mounted&&!started&&recording==null&&age-setupAge>=160)'),
        ('if(mounted&&!started&&recording!=null&&age-setupAge>=320', 'if(mounted&&!started&&(recording!=null||JFR_DISABLED)&&age-setupAge>=320'),
        ('started=true;log("FLIGHT_BEGIN epoch="', 'started=true;log("JFR_MODE "+(JFR_DISABLED?"off":"late"));log("FLIGHT_BEGIN epoch="')]:
        assert source.count(before)==1,before
        source=source.replace(before,after)
    probe=generated/'FlightPerfProbe.java';probe.write_text(source,encoding='utf-8');files.append(probe)
    source=source.replace('flightperf.trace.FlightTrace.phase(flight);','flightperf.trace.FlightTrace.phase(flight);flightperf.trace.FlightHeightTrace.phase(flight);')
    source=source.replace('flightperf.trace.FlightTrace.finish();','flightperf.trace.FlightTrace.finish();flightperf.trace.FlightHeightTrace.finish(OUT);')
    source=source.replace('started=true;log("JFR_MODE "','started=true;log("PREFETCH_MODE "+flightperf.trace.FlightHeightTrace.prefetchMode());log("JFR_MODE "')
    source=source.replace('flightperf.trace.FlightHeightTrace.phase(flight);','flightperf.trace.FlightHeightTrace.phase(flight);flightperf.trace.FlightPlanningGate.phase(flight);')
    source=source.replace('flightperf.trace.FlightTrace.finish();','flightperf.trace.FlightPlanningGate.release();flightperf.trace.FlightTrace.finish();')
    source=source.replace('flightperf.trace.FlightHeightTrace.finish(OUT);','flightperf.trace.FlightHeightTrace.finish(OUT);flightperf.trace.FlightPlanningGate.finish(OUT);')
    source=source.replace('started=true;log("PREFETCH_MODE "','started=true;log("PLANNING_MODE "+flightperf.trace.FlightPlanningGate.mode());log("PREFETCH_MODE "')
    probe.write_text(source,encoding='utf-8')
    files.extend([HERE/'FlightHeightTrace.java',HERE/'FlightPlanningGate.java'])
    selector_checks=[]
    for name in ('HeightCampaignMixin','HeightProviderMixin','HeightQueueMixin','HeightWorkerMixin','PlanningRoadMixin','PlanningCityMixin'):
        selector_checks.extend(validate_height_selectors((HERE/(name+'.java')).read_text(encoding='utf-8'),fullcp))
        files.append(HERE/(name+'.java'));cfg['mixins'].append(name)
    (BUILD/'height-selectors.json').write_text(json.dumps(selector_checks,indent=2),encoding='utf-8')
    files.extend(HERE.glob('FlightTrace*.java'))
    run(['javac','--release','17','-proc:none','-encoding','UTF-8','-cp',fullcp,'-d',str(classes),*map(str,files)])
    out=BENCH/('probe-trace-'+args.version+'.jar')
    with zipfile.ZipFile(BENCH/'probe-gpu-v2.jar') as old,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as jar:
        for entry in old.infolist():
            if not (classes/entry.filename).is_file():jar.writestr(entry,old.read(entry.filename))
        for f in classes.rglob('*.class'):jar.write(f,f.relative_to(classes).as_posix())
        jar.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\nMixinConfigs: flighttrace.mixins.json\r\n\r\n')
        jar.writestr('flighttrace.mixins.json',json.dumps(cfg))
        jar.writestr('trace-targets.json',json.dumps(manifest,indent=2))
    (BUILD/'trace-targets.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
    print('Targets',len(manifest),'roots',roots,'SHA256',hashlib.sha256(out.read_bytes()).hexdigest(),out)

if __name__=='__main__':main()
