"""Background only. Each launch uses a new game directory and same untouched world header."""
import argparse
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import uuid

HERE=Path(__file__).resolve().parent
BENCH=Path('D:/CodexBuilds/radar-bench-1129')
sys.path.insert(0,str(BENCH))
from run_isolated_flight import PACK, digest
INSTALL=PACK
import background_flight as bg


def paths():
    assert os.environ.get('FLIGHT_NATIVE_CPU','0') in ('0','1')
    cfg=json.loads((BENCH/'isolated-launch.json').read_text(encoding='utf8'))
    if os.environ.get('CLOUD_RUNTIME','production')=='java25':
        receipt=json.loads((HERE/'java25-runtime.json').read_text(encoding='utf8'))
        assert digest(Path(receipt['java']))==receipt['javaSha256']
        cfg['java']=receipt['java']
    elif os.environ.get('CLOUD_RUNTIME','production')!='production':
        raise ValueError('Unknown isolated runtime')
    base=HERE/'world-template/level.dat'
    probe=Path(os.environ.get('FLIGHT_PROBE',str(HERE/'probe.jar')))
    planning=os.environ.get('FLIGHT_PLANNING_MODE','run')
    assert planning in ('run','hold')
    if planning=='hold' or os.environ.get('FLIGHT_TRACE_VERSION')=='v9':
        assert os.environ.get('FLIGHT_TRACE_PROBE')=='1' and os.environ.get('FLIGHT_TRACE_VERSION')=='v9'
        assert digest(probe)==digest(HERE/'probe-trace-v9.jar'),'Planning control requires actual v9 probe'
    if planning=='hold':
        assert os.environ.get('FLIGHT_TRACE')=='1' and os.environ.get('FLIGHT_CASE') in ('pac','pac-full')
        assert os.environ.get('FLIGHT_PREFETCH_MODE','legacy80')=='legacy80'
    prefetch_mode=os.environ.get('FLIGHT_PREFETCH_MODE','legacy80')
    assert prefetch_mode in ('legacy80','tick20')
    if prefetch_mode=='tick20' or os.environ.get('FLIGHT_TRACE_VERSION')=='v8':
        assert os.environ.get('FLIGHT_TRACE_PROBE')=='1' and os.environ.get('FLIGHT_TRACE_VERSION')=='v8'
        assert digest(probe)==digest(HERE/'probe-trace-v8.jar'),'Prefetch mode requires actual v8 probe'
    if prefetch_mode=='tick20':
        assert os.environ.get('FLIGHT_TRACE')=='1' and os.environ.get('FLIGHT_CASE') in ('pac','pac-full')
    battle=os.environ.get('FLIGHT_BATTLE_ENABLED','1')
    assert battle in ('0','1')
    if battle=='0':
        assert os.environ.get('FLIGHT_TRACE_PROBE')=='1' and os.environ.get('FLIGHT_TRACE_VERSION') in ('v4','v5','v6','v7','v8','v9')
        assert digest(probe)==digest(HERE/('probe-trace-'+os.environ['FLIGHT_TRACE_VERSION']+'.jar')),'Paused battle requires matching probe'
    jfr_mode=os.environ.get('FLIGHT_JFR_MODE','late')
    assert jfr_mode in ('late','off')
    if jfr_mode=='off' or os.environ.get('FLIGHT_TRACE_VERSION') in ('v5','v6','v7','v8','v9'):
        assert os.environ.get('FLIGHT_TRACE_PROBE')=='1' and os.environ.get('FLIGHT_TRACE_VERSION') in ('v5','v6','v7','v8','v9')
        assert digest(probe)==digest(HERE/('probe-trace-'+os.environ['FLIGHT_TRACE_VERSION']+'.jar')),'JFR mode control requires matching probe'
    assert all(Path(p).is_file() for p in [cfg['java'],*cfg['classpath'],base,probe,BENCH/'probe-source/noxes.tsv'])
    options=(PACK/'options.txt').read_text(encoding='utf8')
    assert re.search(r'(?m)^renderDistance:13\s*$',options)
    assert re.search(r'(?m)^fullscreen:false\s*$',options)
    assert re.search(r'(?m)^\s*lodChunkRenderDistanceRadius\s*=\s*64\s*$',(INSTALL/'config/DistantHorizons.toml').read_text(encoding='utf8'))
    return cfg,base,probe,options.replace('pauseOnLostFocus:true','pauseOnLostFocus:false')

def physically_available(heap):
    check="""$ErrorActionPreference='Stop'
$m = Get-CimInstance Win32_PerfFormattedData_PerfOS_Memory
$mc = Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'" | Where-Object {$_.CommandLine -match 'BootstrapLauncher|cpw.mods.modlauncher.Launcher'}
if ($mc) {exit 9}
if ($m.CommitLimit-$m.CommittedBytes -lt 13GB -or $m.AvailableMBytes -lt 10240) {exit 8}
"""
    p=subprocess.run(['powershell.exe','-NoProfile','-Command',check],creationflags=subprocess.CREATE_NO_WINDOW)
    if p.returncode:raise RuntimeError(f'Preflight {p.returncode}. 9=another MC, 8=system memory currently occupied')

def immutable(src,dst):
    try:os.link(src,dst)
    except OSError:shutil.copy2(src,dst)
    return str(dst)

def worker(args,run):
    cfg,base,probe,options=paths()
    visible=os.environ.get('FLIGHT_VISIBLE')=='1'
    desktop=bg.input_name() if visible else bg.check_private()
    physically_available(args.heap)
    if os.environ.get('CLOUD_RUNTIME')=='java25':
        bg.verify_openal()
        audio=HERE/'java25-audio'
        spec=json.loads((audio/'verified.json').read_text())
        assert Path(cfg['java']).samefile(spec['java']) and digest(audio/'hse-silent.jar')==spec['sha256']
        flags=['--patch-module=java.desktop='+str(audio/'hse-silent.jar')]
        assert flags==spec['flags']
        receipt=run/'silent-java.log'
        with receipt.open('wb') as fout:
            rc=bg.start([cfg['java'],*flags,'-cp',str(audio/'helpers'),'SilentProbe'],BENCH,fout,desktop).wait()
        assert rc==0 and 'mixer=HSE Silent softwareBytes=17640 frames=4410' in receipt.read_text()
    elif visible:
        bg.verify_openal()
        audio=BENCH/'background-audio/game'
        patch=audio/'hse-silent.jar'
        spec=json.loads((audio/'verified.json').read_text(encoding='utf8'))
        flags=['--patch-module=java.desktop='+str(patch)]
        assert Path(cfg['java']).samefile(spec['java']) and flags==spec['flags'] and digest(patch)==spec['sha256']
        receipt=run/'silent-java.log'
        with receipt.open('wb') as fout:
            rc=subprocess.run([cfg['java'],*flags,str(audio.parent/'SilentProbe.java')],cwd=BENCH,stdout=fout,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW).returncode
        assert rc==0 and 'mixer=HSE Silent softwareBytes=17640 frames=4410' in receipt.read_text(encoding='utf8')
    else:
        flags=bg.silent_jvm_flags(cfg['java'])
    game=run/'game'
    mods=game/'mods';mods.mkdir(parents=True)
    staged=sorted((INSTALL/'mods').glob('*.jar'))
    names=[]
    for src in staged:
        if src.name=='[简单登录] SimpleLogin-1.20.1-1.0.2-all.jar':continue # Offline disposable world only; production mod untouched.
        if src.name.lower().startswith('early-warning-') or 'hse-bench-probe' in src.name.lower():continue
        if src.name.lower().startswith('distanthorizons-'):continue
        immutable(src,mods/src.name);names.append(src.name)
    dh=Path(os.environ['DH_AB_JAR']).resolve()
    assert digest(dh)==os.environ['DH_AB_SHA']
    shutil.copy2(dh,mods/dh.name);names.append(dh.name)
    assert len(names)>50
    shutil.copy2(args.mod,mods/'early-warning-0.1.6.9.jar')
    shutil.copy2(probe,mods/'hse-bench-probe.jar')
    timing_path=os.environ.get('HAIHOU_TIMING_COMPANION')
    timing_sha=None
    if timing_path:
        timing_sha=digest(Path(timing_path))
        assert timing_sha==os.environ['HAIHOU_TIMING_SHA']
        shutil.copy2(timing_path,mods/'transition-client-timing.jar')

    for folder in ('config','defaultconfigs','kubejs'):
        if (INSTALL/folder).is_dir():shutil.copytree(INSTALL/folder,game/folder)
    if os.environ['DH_AB_VERSION']=='3.2.0-b':shutil.copy2(HERE/'dh-ab-1205/DistantHorizons-3.2-matched.toml',game/'config/DistantHorizons.toml')
    dh_threads=os.environ.get('FLIGHT_DH_THREADS')
    if dh_threads is not None:
        assert dh_threads in ('1','2','3','4')
        dh_config=game/'config/DistantHorizons.toml'
        changed,count=re.subn(r'^([ \t]*numberOfThreads[ \t]*=[ \t]*)\d+[ \t]*$',lambda m:m[1]+dh_threads,dh_config.read_text(encoding='utf8'),flags=re.M)
        assert count==1
        dh_config.write_text(changed,encoding='utf8')
    ground_threads=os.environ.get('FLIGHT_GROUND_THREADS')
    if ground_threads is not None:
        assert ground_threads in ('1','2','3','4','6','8')
        ground_config=game/'config/radaraddon-dhground.toml'
        changed,count=re.subn(r'^([ \t]*threads[ \t]*=[ \t]*)\d+[ \t]*$',lambda m:m[1]+ground_threads,ground_config.read_text(encoding='utf8'),flags=re.M)
        assert count==1
        ground_config.write_text(changed,encoding='utf8')
    terrain_mode=os.environ.get('FLIGHT_TERRAIN_MODE')
    if terrain_mode is not None:
        assert terrain_mode in ('native','legacy')
        ground_config=game/'config/radaraddon-dhground.toml'
        changed,count=re.subn(r'^([ \t]*terrainMode[ \t]*=[ \t]*)"(?:native|legacy|off)"[ \t]*$',lambda m:m[1]+'"'+terrain_mode+'"',ground_config.read_text(encoding='utf8'),flags=re.M)
        assert count==1
        ground_config.write_text(changed,encoding='utf8')
    c2me_threads=os.environ.get('FLIGHT_C2ME_THREADS')
    if c2me_threads is not None:
        assert c2me_threads in ('2','3','4','6','8','9')
        c2me_config=game/'config/c2me.toml'
        changed,count=re.subn(r'^([ \t]*globalExecutorParallelism[ \t]*=[ \t]*)(?:"default"|\d+)[ \t]*$',lambda m:m[1]+c2me_threads,c2me_config.read_text(encoding='utf8'),flags=re.M)
        assert count==1
        c2me_config.write_text(changed,encoding='utf8')
    spark_config=game/'config/spark/config.json'
    spark=json.loads(spark_config.read_text(encoding='utf8'))
    if args.manual_spark:
        spark['backgroundProfiler']=False
        spark_config.write_text(json.dumps(spark,indent=2)+'\n',encoding='utf8')
    for folder in ('resourcepacks','shaderpacks'):
        if (PACK/folder).is_dir():shutil.copytree(PACK/folder,game/folder,copy_function=immutable)
    (game/'options.txt').write_text(options,encoding='utf8')
    shutil.copy2(BENCH/'probe-source/noxes.tsv',game/'noxes.tsv')
    tmp=game/'tmp';tmp.mkdir()
    for key in ('TEMP','TMP','TMPDIR'):os.environ[key]=str(tmp)
    native=BENCH/'isolated-flight-instance/forge-natives'
    world=game/'saves'/'FlightStalls';world.parent.mkdir(parents=True)
    if shutil.disk_usage(HERE).free < 4 * 1024**3:
        raise SystemExit('Test volume needs at least 4 GiB free before copying the disposable world; game not started.')
    shutil.copytree(HERE/'world-template',world)
    regime=os.environ['HAIHOU_TERRAIN']
    input_terrain={'source':'frozen-user-world-copy'}
    assert digest(mods/'early-warning-0.1.6.9.jar')==digest(args.mod)
    (run/'mods.txt').write_text('\n'.join(names)+'\n',encoding='utf8')
    meta={'role':args.role,'seed':1035533366142517453,'probe':digest(probe),'jarSha256':digest(args.mod),'diagnostics':os.environ.get('CLOUD_DIAGNOSTICS','none'),
       'templateSha256':digest(base),'planeSha256':digest(game/'noxes.tsv'),'heapMB':args.heap,'jfr':'off',
       'privateDesktop':None if visible else desktop,'visibleDesktop':desktop if visible else None,'viewDistance':13,'distant':64,'seedInputFiles':['level.dat'],'modCount':len(names)+2,'safepointLogging':True,
       'case':os.environ['FLIGHT_CASE'],'dhThreadsOverride':dh_threads,'groundThreadsOverride':ground_threads,'groundConfigSha256':digest(game/'config/radaraddon-dhground.toml'),'optionsSha256':digest(game/'options.txt'),'dhConfigSha256':digest(game/'config/DistantHorizons.toml'),
       'riderConfigSha256':digest(game/'config/radaraddon-vsahead.toml'),'options':{k:re.search('(?m)^'+k+':(.*)$',options)[1].strip() for k in ('renderDistance','simulationDistance','enableVsync','maxFps','graphicsMode','resourcePacks')}}
    meta.update(terrainModeOverride=terrain_mode,dhVersion=os.environ['DH_AB_VERSION'],dhJarSha256=digest(dh),dhFilename=dh.name,
                c2meThreadsOverride=c2me_threads,c2meConfigSha256=digest(game/'config/c2me.toml'))
    meta.update(chunkPhotos='false',entityWitness='false',groundCase='false',transitionDiagnostics=False)
    meta['diagnosticLookDown']=os.environ.get('HAIHOU_TEST_LOOK_DOWN','0')=='1'
    if os.environ.get('CLOUD_DIAGNOSTICS','none').endswith('+jfr') or os.environ.get('FLIGHT_TRACE_VERSION') in ('v5','v6','v7','v8','v9'):meta['jfr']='profile-from-probe'
    if os.environ.get('FLIGHT_JFR_MODE','late')=='off':meta['jfr']='off'
    meta['jfrMode']=os.environ.get('FLIGHT_JFR_MODE','late')
    if os.environ.get('CLOUD_SAFEPOINT_TRACE')=='1':meta['diagnostics']='safepoint-timeout-warning'
    if os.environ.get('CLOUD_GC_DETAIL')=='1':meta['diagnostics']='gc-phase-detail'
    if os.environ.get('CLOUD_GC_FIXED')=='4':meta['diagnostics']='fixed-gc-workers-4'
    meta['modCount']+=int(timing_path is not None)
    meta.update(renderWidth=int(os.environ.get('CLOUD_WIDTH','1600')),renderHeight=int(os.environ.get('CLOUD_HEIGHT','900')))
    meta.update(cloudDisabled=os.environ.get('CLOUD_DISABLED','false'),cloudPhotos=os.environ.get('CLOUD_PHOTOS','false'))
    meta['gcProfile']=os.environ.get('CLOUD_GC_PROFILE','production')
    g1_new_percent=os.environ.get('FLIGHT_G1_NEW_PERCENT','20')
    assert g1_new_percent in ('5','10','20')
    flight_gc=os.environ.get('FLIGHT_GC','g1')
    assert flight_gc in ('g1','zgen')
    meta['flightGc']=flight_gc
    meta['gpuTimings']=os.environ.get('FLIGHT_GPU_TIMINGS')=='1'
    meta['traceProbe']=os.environ.get('FLIGHT_TRACE_PROBE')=='1'
    meta['traceEnabled']=os.environ.get('FLIGHT_TRACE')=='1'
    meta['traceVersion']=os.environ.get('FLIGHT_TRACE_VERSION','v1') if meta['traceProbe'] else None
    meta['battleEnabled']=os.environ.get('FLIGHT_BATTLE_ENABLED','1')!='0'
    meta['prefetchMode']=os.environ.get('FLIGHT_PREFETCH_MODE','legacy80')
    meta['planningMode']=os.environ.get('FLIGHT_PLANNING_MODE','run')
    meta['nativeCpuTelemetry']=os.environ.get('FLIGHT_NATIVE_CPU','0')=='1'
    if meta['nativeCpuTelemetry']:
        meta['nativeCollectorSha256']=digest(Path(__file__).with_name('collect_native_threads.py'))
        shutil.copy2(Path(__file__).with_name('collect_native_threads.py'),run/'native-collector.py')
        assert digest(run/'native-collector.py')==meta['nativeCollectorSha256']
    meta['hardwareTelemetry']=os.environ.get('FLIGHT_HARDWARE')=='1'
    meta['gpuAbMask']=int(os.environ.get('FLIGHT_GPU_AB_MASK','0'))
    meta['g1NewSizePercent']=int(g1_new_percent) if flight_gc=='g1' else None
    meta['runtimeProfile']=os.environ.get('CLOUD_RUNTIME','production')
    meta['javaExe']=cfg['java']
    meta['javaSha256']=digest(Path(cfg['java']))
    meta['javaVersion']=subprocess.run([cfg['java'],'-version'],capture_output=True,text=True,check=True).stderr
    meta.update(companionSha=timing_sha,regime=regime,terrainProvenance=input_terrain,sparkBackgroundProfiler=spark['backgroundProfiler'])
    meta['seedInputFiles']=[str(x.relative_to(world)) for x in sorted(world.rglob('*')) if x.is_file()]
    (run/'settings.json').write_text(json.dumps(meta,indent=2),encoding='utf8')
    redirect={'-Djava.library.path':native,'-Djna.tmpdir':tmp,'-Dorg.lwjgl.system.SharedLibraryExtractPath':native,'-Dio.netty.native.workdir':tmp}
    jvm=[(opt.split('=',1)[0]+'='+str(redirect[opt.split('=',1)[0]])) if opt.split('=',1)[0] in redirect else opt for opt in cfg['jvm']]
    jvm += ['-Dradar.clouds.disabled=' + os.environ.get('CLOUD_DISABLED','false'), '-Dcloud.photos=' + os.environ.get('CLOUD_PHOTOS','false')]
    if os.environ.get('CLOUD_SAFEPOINT_TRACE')=='1':
        jvm += ['-XX:+UnlockDiagnosticVMOptions','-XX:+SafepointTimeout','-XX:SafepointTimeoutDelay=10','-XX:-AbortVMOnSafepointTimeout']
    if os.environ.get('CLOUD_GC_FIXED')=='4':
        jvm += ['-XX:-UseDynamicNumberOfGCThreads','-XX:ConcGCThreads=4']
    if meta['gcProfile']=='fixed-3x3':
        assert not os.environ.get('CLOUD_GC_FIXED')
        jvm += ['-XX:+UnlockDiagnosticVMOptions','-XX:-UseDynamicNumberOfGCThreads','-XX:ConcGCThreads=6','-XX:ZYoungGCThreads=3','-XX:ZOldGCThreads=3']
    elif meta['gcProfile']!='production':raise ValueError(meta['gcProfile'])
    gc_log = '-Xlog:gc:file=bench-gc.log:utctime,uptime,level,tags'
    sp_log = '-Xlog:safepoint=info:file=bench-safepoint.log:utctime,uptime,level,tags'
    if os.environ.get('CLOUD_GC_DETAIL')=='1':
        gc_log = '-Xlog:gc=info,gc+phases=debug,gc+task=debug:file=bench-gc.log:utctime,uptime,level,tags:filecount=0'
        sp_log = '-Xlog:safepoint*=debug:file=bench-safepoint.log:utctime,uptime,level,tags:filecount=0'
    # Default matches the user's Spark VM arguments; alternative collectors are explicit diagnostics only.
    jvm=[x for x in jvm if not x.startswith(('-XX:', '-Xmn', '-Xmx', '-Xms'))]
    if flight_gc=='g1':
        jvm += ['-XX:+UseG1GC','-XX:+UnlockExperimentalVMOptions','-XX:G1HeapRegionSize=32M','-XX:G1NewSizePercent='+g1_new_percent,'-XX:G1ReservePercent=20','-XX:MaxGCPauseMillis=50','-XX:MaxHeapFreeRatio=40','-XX:MinHeapFreeRatio=25']
    else:
        jvm += ['-XX:+UseZGC','-XX:+ZGenerational']
    jvm += ['-XX:ReservedCodeCacheSize=512m','-XX:CompilerThreadPriority=0','-XX:+PerfDisableSharedMem','-XX:-OmitStackTraceInFastThrow']
    jvm.append('-Dradar.perf.ap2Reuse='+os.environ.get('AP2_REUSE','false'))
    (run/'jvm.txt').write_text('\n'.join(jvm),encoding='utf8')
    if meta['diagnosticLookDown']:jvm.append('-Dtransition.lookDown=true')
    argv=[cfg['java'],*flags,f'-Xmx{args.heap}m',*jvm,'-Djava.io.tmpdir='+str(tmp),
        '-Dhse.transitionDiagnostics=false','-Dchunk.photos=false','-Dchunk.sentinel=false','-Dchunk.groundCase=false','-Dmatrix.physics=true','-Dmatrix.manual=true',f'-Dtransition.out={run}',f'-Dtransition.world={world}',
        gc_log,sp_log,'-cp',';'.join(cfg['classpath']),'cpw.mods.bootstraplauncher.BootstrapLauncher',
        '--username','HseBench','--version',PACK.name,'--gameDir',str(game),'--assetsDir',str(PACK.parents[1]/'assets'),'--assetIndex','5',
        '--uuid','00000000000000000000000000000001','--accessToken','0','--clientId','0','--xuid','0','--userType','legacy',
        '--versionType','release','--launchTarget','forgeclient','--fml.forgeVersion','47.3.32','--fml.mcVersion','1.20.1',
        '--fml.forgeGroup','net.minecraftforge','--fml.mcpVersion','20230612.114412','--width',os.environ.get('CLOUD_WIDTH','1600'),'--height',os.environ.get('CLOUD_HEIGHT','900'),'--quickPlaySingleplayer',world.name]
    with (run/'console.log').open('wb') as fout:
        physically_available(args.heap)
        proc=subprocess.Popen(argv,cwd=game,stdin=subprocess.DEVNULL,stdout=fout,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW) if visible else bg.start(argv,game,fout,desktop)
        if visible: proc.handle=int(proc._handle) # Existing Windows saved-world cleanup reads the process handle.
        print('Transition client',proc.pid,run,flush=True)
        sys.path.insert(0,str(BENCH/'weather-1203'))
        import dh_ab_cleanup
        cleaner=dh_ab_cleanup.start(proc,run,cfg['java'])
        hardware=[]
        hardware_files=[]
        native_helper=None
        native_log=None
        try:
            if meta['nativeCpuTelemetry']:
                native_log=(run/'native-console.txt').open('wb')
                try:
                    native_helper=subprocess.Popen([sys.executable,'-X','utf8',str(run/'native-collector.py'),'--pid',str(proc.pid),'--out',str(run)],stdin=subprocess.DEVNULL,stdout=native_log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
                except OSError as failure:
                    native_log.write(('NATIVE_START_FAILED '+str(failure)+'\n').encode('utf-8'));native_log.flush()
            if meta['hardwareTelemetry']:
                commands=[('hardware-gpu.csv',[r'C:\Windows\system32\nvidia-smi.exe','--query-gpu=timestamp,name,utilization.gpu,utilization.memory,clocks.current.graphics,clocks.current.memory,power.draw,temperature.gpu,memory.used','--format=csv,noheader,nounits','-l','1']),
                          ('hardware-cpu-console.txt',['powershell.exe','-NoProfile','-File',str(Path(__file__).with_name('collect_hardware.ps1')),'-OutputFile',str(run/'hardware-cpu.csv')])]
                for name,command in commands:
                    handle=(run/name).open('wb');hardware_files.append(handle)
                    try:
                        hardware.append(subprocess.Popen(command,stdin=subprocess.DEVNULL,stdout=handle,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW))
                    except OSError as failure:
                        handle.write(('TELEMETRY_START_FAILED '+str(failure)+'\n').encode('utf-8'));handle.flush()
            rc=proc.wait()
        finally:
            if native_helper is not None:
                forced=False
                try:native_rc=native_helper.wait(timeout=3)
                except subprocess.TimeoutExpired:
                    forced=True;native_helper.terminate();native_rc=native_helper.wait(timeout=10)
                (run/'native-exit.json').write_text(json.dumps(dict(exit=native_rc,forced=forced)),encoding='utf-8')
            if native_log is not None:native_log.close()
            for helper in hardware:
                if helper.poll() is None:helper.terminate()
                helper.wait(timeout=10)
            for handle in hardware_files:handle.close()
        cleaner.join(timeout=10)
        cleaned=(run/'cleanup-receipt.json').exists() and json.loads((run/'cleanup-receipt.json').read_text()).get('terminated',False)
        (run/'process-exit.json').write_text(json.dumps(dict(exit=rc,cleanedSavedResidue=cleaned)),encoding='utf8')
        if cleaned:rc=0
    if rc or not (run/'session.txt').is_file():
        raise RuntimeError(f'Client ended with rc={rc}, session receipt={ (run/"session.txt").is_file() }; see {run}')
    return 0

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mod',type=Path,required=True)
    parser.add_argument('--role',choices=['base','candidate'],required=True)
    parser.add_argument('--heap',type=int,choices=[15360],default=15360)
    parser.add_argument('--check',action='store_true')
    parser.add_argument('--manual-spark',action='store_true')
    parser.add_argument('--worker',type=Path,help=argparse.SUPPRESS)
    args=parser.parse_args();args.mod=args.mod.resolve()
    if not args.mod.is_file():parser.error('pack jar not found')
    if args.check:
        cfg,seed,probe,_=paths()
        print('Classpath, 13/256, template and probe present; no game started.',digest(seed),digest(probe),digest(args.mod));return 0
    if args.worker:return worker(args,args.worker)
    priority=HERE/'priority-before-r6-resident.json'
    if priority.is_file() and args.mod.name=='flight-0f07fd8dfd4a.jar' and os.environ.get('HAIHOU_TERRAIN')=='resident':
        # This bench process has not created its desktop or started its game.
        consumed=priority.with_suffix('.started')
        priority.rename(consumed)
        with (HERE/'r7-priority.log').open('xb') as recording:
            priority_rc=subprocess.run([sys.executable,'-X','utf8',str(HERE/'priority.py'),str(consumed)],cwd=HERE,
                                       stdout=recording,stderr=subprocess.STDOUT).returncode
        consumed.with_suffix('.exit').write_text(str(priority_rc))
    physically_available(args.heap)
    name='HseFlight_'+uuid.uuid4().hex
    run=HERE/'runs'/(datetime.now().strftime('%Y%m%d-%H%M%S')+'-'+args.role+'-'+name[-5:])
    run.mkdir(parents=True)
    if os.environ.get('FLIGHT_VISIBLE')=='1':
        os.environ.update({bg.EVIDENCE:str(run),'ALSOFT_DRIVERS':'null','ALSOFT_LOGLEVEL':'3','ALSOFT_LOGFILE':str(run/'openal.log')})
        print(run,flush=True)
        return worker(args,run)
    handle=bg.checked(bg.create_desktop(name,None,None,0,0x00CF,None))
    try:
        os.environ.update({bg.PRIVATE:name,bg.EVIDENCE:str(run),'ALSOFT_DRIVERS':'null','ALSOFT_LOGLEVEL':'3','ALSOFT_LOGFILE':str(run/'openal.log')})
        argv=[sys.executable,'-X','utf8',__file__,'--mod',str(args.mod),'--role',args.role,'--heap',str(args.heap),'--worker',str(run)]
        if args.manual_spark:argv.append('--manual-spark')
        print(run,flush=True)
        with (run/'launcher.log').open('wb') as f:return bg.start(argv,HERE,f,name).wait()
    finally:bg.close_desktop(handle)
if __name__=='__main__':sys.exit(main())


