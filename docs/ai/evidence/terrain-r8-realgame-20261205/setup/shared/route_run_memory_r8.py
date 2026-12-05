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
BENCH=HERE.parent
sys.path.insert(0,str(BENCH))
from run_isolated_flight import PACK, digest
INSTALL=PACK
import background_flight as bg
import terrain

def paths():
    cfg=json.loads((BENCH/'isolated-launch.json').read_text(encoding='utf8'))
    if os.environ.get('CLOUD_RUNTIME','production')=='java25':
        receipt=json.loads((HERE/'java25-runtime.json').read_text(encoding='utf8'))
        assert digest(Path(receipt['java']))==receipt['javaSha256']
        cfg['java']=receipt['java']
    elif os.environ.get('CLOUD_RUNTIME','production')!='production':
        raise ValueError('Unknown isolated runtime')
    base=BENCH/'seed-742011.dat'
    probe=Path(os.environ.get('HAIHOU_TIMING_PROBE',str(BENCH/'transition-flight/transition-probe.jar'))).resolve()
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
    desktop=bg.check_private()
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
    world=game/'saves'/'Transition742011';world.mkdir(parents=True)
    shutil.copy2(base,world/'level.dat')
    assert list(world.iterdir())==[world/'level.dat']
    regime=os.environ['HAIHOU_TERRAIN']
    input_terrain=terrain.stage(world,regime)
    assert digest(mods/'early-warning-0.1.6.9.jar')==digest(args.mod)
    (run/'mods.txt').write_text('\n'.join(names)+'\n',encoding='utf8')
    meta={'role':args.role,'seed':742011,'probe':digest(probe),'jarSha256':digest(args.mod),'diagnostics':os.environ.get('CLOUD_DIAGNOSTICS','none'),
       'templateSha256':digest(base),'planeSha256':digest(game/'noxes.tsv'),'heapMB':args.heap,'jfr':'off',
       'privateDesktop':desktop,'viewDistance':13,'distant':64,'seedInputFiles':['level.dat'],'modCount':len(names)+2,'safepointLogging':True,
       'optionsSha256':digest(game/'options.txt'),'dhConfigSha256':digest(game/'config/DistantHorizons.toml'),
       'riderConfigSha256':digest(game/'config/radaraddon-vsahead.toml'),'options':{k:re.search('(?m)^'+k+':(.*)$',options)[1].strip() for k in ('renderDistance','simulationDistance','enableVsync','maxFps','graphicsMode','resourcePacks')}}
    meta.update(dhVersion=os.environ['DH_AB_VERSION'],dhJarSha256=digest(dh),dhFilename=dh.name)
    meta.update(chunkPhotos='false',entityWitness='false',groundCase='false',transitionDiagnostics=False)
    meta['diagnosticLookDown']=os.environ.get('HAIHOU_TEST_LOOK_DOWN','0')=='1'
    if os.environ.get('CLOUD_DIAGNOSTICS','none').endswith('+jfr'):meta['jfr']='profile-from-probe'
    if os.environ.get('CLOUD_SAFEPOINT_TRACE')=='1':meta['diagnostics']='safepoint-timeout-warning'
    if os.environ.get('CLOUD_GC_DETAIL')=='1':meta['diagnostics']='gc-phase-detail'
    if os.environ.get('CLOUD_GC_FIXED')=='4':meta['diagnostics']='fixed-gc-workers-4'
    meta['modCount']+=int(timing_path is not None)
    meta.update(renderWidth=int(os.environ.get('CLOUD_WIDTH','1600')),renderHeight=int(os.environ.get('CLOUD_HEIGHT','900')))
    meta.update(cloudDisabled=os.environ.get('CLOUD_DISABLED','false'),cloudPhotos=os.environ.get('CLOUD_PHOTOS','false'))
    meta['gcProfile']=os.environ.get('CLOUD_GC_PROFILE','production')
    meta['runtimeProfile']=os.environ.get('CLOUD_RUNTIME','production')
    meta['javaExe']=cfg['java']
    meta['javaSha256']=digest(Path(cfg['java']))
    meta['javaVersion']=subprocess.run([cfg['java'],'-version'],capture_output=True,text=True,check=True).stderr
    meta.update(companionSha=timing_sha,regime=regime,terrainProvenance=input_terrain,sparkBackgroundProfiler=spark['backgroundProfiler'])
    meta['seedInputFiles']=[str(x.relative_to(world)) for x in sorted(world.rglob('*')) if x.is_file()]
    meta['allocationDiagnosis']='memory-pressure.jfc; excluded from FPS comparison'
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
    gc = os.environ['LOW30_COLLECTOR']
    assert jvm.count('-XX:+UseZGC') == 1 and jvm.count('-XX:+ZGenerational') == 1
    if meta['runtimeProfile']=='java25':
        jvm.remove('-XX:+ZGenerational') # JDK 24+ ZGC is always generational.
    if gc == 'g1':
        jvm = [flag for flag in jvm if flag not in ('-XX:+UseZGC','-XX:+ZGenerational')]
        jvm += ['-XX:+UseG1GC','-XX:MaxGCPauseMillis=20']
    elif gc != 'production':
        raise ValueError(gc)
    cache = os.environ['LOW30_CODE_CACHE']
    if cache == '512':
        assert not any(opt.startswith('-XX:ReservedCodeCacheSize=') for opt in jvm)
        jvm.append('-XX:ReservedCodeCacheSize=512m')
    elif cache != 'default':
        raise ValueError(cache)
    priority = os.environ['LOW30_JIT_PRIORITY']
    if priority == 'normal':
        assert not any(opt.startswith('-XX:CompilerThreadPriority=') for opt in jvm)
        jvm.append('-XX:CompilerThreadPriority=0')
    elif priority != 'default':
        raise ValueError(priority)
    count = os.environ['LOW30_JIT_COUNT']
    if count == '8':
        assert not any(opt.startswith('-XX:CICompilerCount=') for opt in jvm)
        jvm.append('-XX:CICompilerCount=8')
    elif count != 'default':
        raise ValueError(count)
    memory_profile=Path('D:/CodexBuilds/radar-claude-1202/tools/ai/memory_pressure/memory-pressure.jfc')
    assert memory_profile.is_file()
    jvm.append('-XX:StartFlightRecording=name=radar-memory-r8,settings='+str(memory_profile)+',disk=true,duration=420s,maxsize=256m,dumponexit=true,filename='+str(run/'memory-pressure.jfr'))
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
        proc=bg.start(argv,game,fout,desktop)
        print('Transition client',proc.pid,run,flush=True)
        import dh_ab_cleanup
        cleaner=dh_ab_cleanup.start(proc,run,cfg['java'])
        rc=proc.wait()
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
    parser.add_argument('--heap',type=int,choices=[8192,10547],default=8192)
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
    handle=bg.checked(bg.create_desktop(name,None,None,0,0x00CF,None))
    try:
        os.environ.update({bg.PRIVATE:name,bg.EVIDENCE:str(run),'ALSOFT_DRIVERS':'null','ALSOFT_LOGLEVEL':'3','ALSOFT_LOGFILE':str(run/'openal.log')})
        argv=[sys.executable,'-X','utf8',__file__,'--mod',str(args.mod),'--role',args.role,'--heap',str(args.heap),'--worker',str(run)]
        if args.manual_spark:argv.append('--manual-spark')
        print(run,flush=True)
        with (run/'launcher.log').open('wb') as f:return bg.start(argv,HERE,f,name).wait()
    finally:bg.close_desktop(handle)
if __name__=='__main__':sys.exit(main())


