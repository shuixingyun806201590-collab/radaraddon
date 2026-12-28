"""Local private Forge stage for the 38-second feature. --run is opt-in. Nothing in the source fixture is ever replaced."""
import argparse, ctypes as c, ctypes.wintypes as wt, csv, hashlib, json, os, re
from pathlib import Path
import shutil, subprocess, sys, time, zipfile, msvcrt

SOURCE=Path(__file__).resolve().parent
HERE=SOURCE.parents[2]/'build/promo38'
PROBE=HERE/'field92probe.jar'
TEMPLATE=Path('D:/CodexBuilds/field92-probe').parent/'flight-stalls-1211/world-template/level.dat'
BASE=Path('D:/CodexBuilds/field92-probe/run-a/game')
GAME_JAR='early-warning-0.1.7.0.jar'
ITEMS=('mechanized_kit_prop','infantry_flash','infantry_smoke_grenade')

def require(ok,msg):
    if not ok: raise RuntimeError(msg)

def jarcheck(path):
    with zipfile.ZipFile(path) as z:
        require('com/yourname/radaraddon/campaign/FrontGround.class' in z.namelist(),'candidate lacks Field 92 fronts')
        require('com/yourname/radaraddon/campaign/soldier/SoldierThrowableItem.class' in z.namelist(),'candidate lacks Field 92 throwable items')
        shapes=[]
        for key in ITEMS:
            item=json.loads(z.read('assets/radaraddon/models/item/'+key+'.json'))
            shapes.append(hashlib.sha256(json.dumps(item,sort_keys=True).encode()).digest())
        require(len(set(shapes))==3,'duplicate item model definitions')
    with path.open('rb') as f:print('candidate sha256',hashlib.file_digest(f,'sha256').hexdigest(),flush=True)

def memory():
    m=(c.c_ulonglong*8)();m[0]=64
    require(c.windll.kernel32.GlobalMemoryStatusEx(c.byref(m)),'cannot read available memory')
    return m[2]>>20,m[4]>>20

def javas():
    rows=subprocess.check_output(['tasklist','/fi','IMAGENAME eq java*','/fo','csv','/nh'],creationflags=0x08000000).decode(errors='ignore')
    ids={int(row[1]) for row in csv.reader(rows.splitlines()) if row and row[0].lower() in ('java.exe','javaw.exe')}
    if not ids:return ids
    # Standalone limb arithmetic jobs are unrelated to the graphics device.
    query='Get-CimInstance Win32_Process -Filter "Name=\'java.exe\'" | Where-Object {$_.CommandLine -match "com[.]yourname[.]radaraddon[.]limb[.]WalkSim "} | ForEach-Object {$_.ProcessId}'
    skip=subprocess.check_output(['powershell','-NoProfile','-Command',query],creationflags=0x08000000).splitlines()
    return ids-{int(pid) for pid in skip if pid.isdigit()}

def checkram():
    ram,commit=memory()
    require(ram>=13000 and commit>=14200,'low free physical or commit memory')
    print('free physical/commit (MiB)',ram,commit,flush=True)

def safe(src,base):
    require(not src.is_symlink() and not (src.stat(follow_symlinks=False).st_file_attributes & 0x400)
            and src.resolve().is_relative_to(base),'unsafe fixture link')

def copyset(fixture):
    files=[]
    for part in ['natives','mods','config','kubejs','defaultconfigs']:
        root=fixture/part
        if not root.is_dir():
            require(part not in ('mods','natives'),'incomplete isolated fixture')
            continue
        todo=[root]
        while todo:
            directory=todo.pop()
            safe(directory,fixture)
            for file in directory.iterdir():
                safe(file,fixture)
                if file.is_dir():
                    # Historical performance logs are not part of a new world.
                    if file==fixture/'config'/'super_resolution'/'reports':continue
                    if part!='mods' and file.name.lower() not in ('saves','logs','crash-reports'):todo.append(file)
                    continue
                if part=='mods' and (file.suffix.lower()!='.jar' or file.name.lower() in (GAME_JAR,'field92probe.jar','framebench.jar')
                        or any(i in file.name.lower() for i in ['simplelogin','early-warning','framebench','haihou-frame','super_resolution','wisteria','worldedit-mod','oculus-'])):continue
                files.append(file)
    return files

def configure(a):
    require(re.fullmatch('[a-zA-Z0-9_-]{1,28}',a.label),'use a new simple label')
    out=HERE/('run-promo'+a.label)
    require(not out.exists() and out.resolve().parent==HERE,'label already used')
    game=out/'game'
    fixture=a.fixture.resolve()
    require(fixture.is_dir() and '.minecraft' not in [p.lower() for p in fixture.parts] and
            'saves' not in [p.lower() for p in fixture.parts],'expected an independent fixture directory')
    require(a.template.is_file() and a.template.name=='level.dat' and 'saves' not in [p.lower() for p in a.template.resolve().parts],
            'a clean world-template level.dat is required')
    require(PROBE.is_file() and a.jar.is_file() and a.client.is_file(),'missing candidate, probe, or Minecraft client jar')
    require(a.java and Path(a.java).is_file(),'Java executable missing')
    require(a.assets.is_dir() and (a.assets/'indexes/5.json').is_file(),'missing asset index 5')
    spec=json.loads((SOURCE/'runtime.json').read_text(encoding='utf8'))
    lib=a.libraries.resolve()
    def jars(group):
        result=[]
        for name in spec[group]:
            f=(lib/name).resolve()
            require(f.is_relative_to(lib) and f.is_file(),'required Forge 47.3.32 runtime library unavailable')
            result.append(f.as_posix())
        return result
    cp=jars('libraries')+[a.client.resolve().as_posix()]
    modules=jars('modules')
    jarcheck(a.jar)
    files=copyset(fixture)
    size=sum(f.stat().st_size for f in files)+a.jar.stat().st_size
    require(shutil.disk_usage(HERE).free-size>3*1024**3,'insufficient free disk space for an isolated copy')
    print('isolated copies',len(files),'files',size>>20,'MiB',flush=True)
    if not a.run and not a.prepare:return
    if a.run:
        require(not javas(),'existing Java process, postpone the probe')
        checkram()
    out.mkdir()
    game.mkdir()
    (game/'field92-isolated').write_text('temporary world only')
    for f in files:
        dst=game/f.relative_to(fixture)
        dst.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(f,dst)
    shutil.copyfile(a.jar,game/'mods'/GAME_JAR)
    shutil.copyfile(PROBE,game/'mods'/PROBE.name)
    # Regional storms run on wall ticks and can roll in between passes despite /weather clear.
    # This is the radaraddon config of the fresh disposable world only.
    (game/'config/radaraddon-weather.toml').write_text('regionalWeather = false\n',encoding='utf8')
    world='Field92'+a.label
    seed=game/'saves'/world
    seed.mkdir(parents=True)
    shutil.copyfile(a.template,seed/'level.dat')
    tmp=game/'tmp';tmp.mkdir()
    nat=(game/'natives').as_posix()
    (game/'options.txt').write_text('version:3465\nlang:zh_cn\nrenderDistance:12\nsimulationDistance:6\nmaxFps:40\nenableVsync:false\npauseOnLostFocus:false\nsoundCategory_master:0.0\nfullscreen:false\njoinedFirstServer:true\nskipMultiplayerWarning:true\nshowAutosaveIndicator:false\n',encoding='utf8')
    ignore='bootstraplauncher,securejarhandler,asm-commons,asm-util,asm-analysis,asm-tree,asm,JarJarFileSystems,client-extra,fmlcore,javafmllanguage,lowcodelanguage,mclanguage,forge-,'+a.client.name
    args=['-Xms512m','-Xmx8200m','-XX:ActiveProcessorCount=8','-Dfile.encoding=UTF-8',
          '-Dfield92.fixture='+game.as_posix(),'-Dfield92.limit=15400',
          '-Djava.io.tmpdir='+tmp.as_posix(),'-Dforge.logging.console.level=info',
          '-Djava.library.path='+nat,'-Djna.tmpdir='+nat,'-Dorg.lwjgl.system.SharedLibraryExtractPath='+nat,
          '-Dio.netty.native.workdir='+nat,'-Dminecraft.launcher.brand=Field92Probe','-Dminecraft.launcher.version=1',
          '-cp',';'.join(cp),'-Djava.net.preferIPv6Addresses=system','-DignoreList='+ignore,
          '-DmergeModules=jna-5.10.0.jar,jna-platform-5.10.0.jar','-DlibraryDirectory='+lib.as_posix(),
          '-p',';'.join(modules),*spec['jvm'],'--username','FieldProbe','--version','Field92',
          '--gameDir',game.as_posix(),'--assetsDir',a.assets.resolve().as_posix(),'--assetIndex','5',
          '--uuid','00000000000040008000000000000092','--accessToken','0','--clientId','0','--xuid','0',
          '--userType','legacy','--versionType','release',*spec['forge'],'--width','1920','--height','1080',
          '--quickPlaySingleplayer',world]
    require(all(not any(k in arg for k in ['"','\n','\r']) for arg in args),'invalid launch argument')
    (out/'run.args').write_text('\n'.join('"'+arg+'"' for arg in args),encoding='utf8')
    print('isolated fixture ready',out.name,flush=True)
    return out

def launch(java,out):
    require(out.resolve().parent==HERE and (out/'game/field92-isolated').is_file(),'not an isolated run')
    require(not javas(),'existing Java process, stop the benchmark attempt')
    checkram()
    game=out/'game'
    os.environ.update(ALSOFT_DRIVERS='null',TEMP=str(game/'tmp'),TMP=str(game/'tmp'))
    for key in ['JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS','CLASSPATH']:os.environ.pop(key,None)
    class SI(c.Structure):
        _fields_=[('cb',wt.DWORD),('reserve',wt.LPWSTR),('desktop',wt.LPWSTR),('title',wt.LPWSTR),('pos',wt.DWORD*7),('flags',wt.DWORD),('show',wt.WORD),('reserved',wt.WORD),('extra',c.c_void_p),('stdin',wt.HANDLE),('out',wt.HANDLE),('err',wt.HANDLE)]
    class PI(c.Structure):
        _fields_=[('process',wt.HANDLE),('thread',wt.HANDLE),('pid',wt.DWORD),('tid',wt.DWORD)]
    user=c.WinDLL('user32',use_last_error=True);k=c.WinDLL('kernel32',use_last_error=True)
    user.CreateDesktopW.restype=wt.HANDLE
    desktop='FieldProbe'+str(os.getpid())
    handle=user.CreateDesktopW(desktop,None,None,0,0x000F01FF,None)
    require(handle,'cannot create a private Win32 desktop')
    si=SI();si.cb=c.sizeof(SI);si.desktop=desktop;si.flags=0x100;info=PI()
    with (out/'bootstrap.log').open('wb') as log,open(os.devnull,'rb') as null:
        for file in [log,null]:os.set_inheritable(file.fileno(),True)
        si.out=si.err=msvcrt.get_osfhandle(log.fileno());si.stdin=msvcrt.get_osfhandle(null.fileno())
        cmd=c.create_unicode_buffer(subprocess.list2cmdline([str(java),'@'+str(out/'run.args')]))
        require(k.CreateProcessW(str(java),cmd,None,None,True,0x08000000,None,str(game),c.byref(si),c.byref(info)),
                'test process could not be created')
    print('isolated probe PID',info.pid,flush=True)
    proc=wt.HANDLE(info.process)
    k.CloseHandle(wt.HANDLE(info.thread))
    start=time.monotonic();grace=None; outsiders={}; own=set()
    while True:
        status=k.WaitForSingleObject(proc,1000)
        if status==0:break
        require(status==258,'probe monitor failed')
        ram,commit=memory()
        now=time.monotonic()
        extras=javas()-{info.pid}-own
        for pid in extras-set(outsiders):
            parent=subprocess.check_output(['powershell','-NoProfile','-Command','(Get-CimInstance Win32_Process -Filter "ProcessId='+str(pid)+'").ParentProcessId'],creationflags=0x08000000).strip()
            if parent==str(info.pid).encode():own.add(pid)
            print('extra java',pid,'parent',parent,'probe child',pid in own,flush=True)
        outsiders={pid:outsiders.get(pid,0)+1 for pid in extras-own}
        if not grace and (ram<4000 or commit<3400 or now-start>1080 or max(outsiders.values(),default=0)>2):
            (game/'quit').write_text('quit')
            print('requested orderly test stop',ram,commit,len(javas()),round(now-start),flush=True)
            grace=now
        if grace and now-grace>55:
            # Only the private, explicitly launched process handle. No PID search or shared game path.
            require(k.TerminateProcess(proc,124),'isolated process unresponsive')
            k.WaitForSingleObject(proc,10000)
            break
    code=wt.DWORD();k.GetExitCodeProcess(proc,c.byref(code));k.CloseHandle(proc)
    user.CloseDesktop(wt.HANDLE(handle))
    checks=game/'checks.txt'
    lines=checks.read_text(encoding='utf8').splitlines() if checks.is_file() else []
    outcome=lines[-1] if lines else 'no checks'
    print('exit',code.value,'elapsed',round(time.monotonic()-start),'result',outcome,flush=True)
    return 0 if code.value==0 and outcome.endswith(('PASS promo',)) else 1

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--jar',type=Path,required=True)
    p.add_argument('--client',type=Path,required=True)
    p.add_argument('--libraries',type=Path,required=True)
    p.add_argument('--assets',type=Path,required=True)
    p.add_argument('--fixture',type=Path,default=BASE)
    p.add_argument('--template',type=Path,default=TEMPLATE)
    p.add_argument('--label',default='a')
    p.add_argument('--java',default=shutil.which('java.exe'))
    mode=p.add_mutually_exclusive_group()
    mode.add_argument('--run',action='store_true')
    mode.add_argument('--prepare',action='store_true')
    a=p.parse_args()
    out=configure(a)
    if a.run:return launch(a.java,out)
    return 0

if __name__=='__main__':
    try:sys.exit(main())
    except RuntimeError as e:print('probe stopped:',str(e));sys.exit(2)
    except Exception as e:print('probe stopped:',type(e).__name__);sys.exit(2)


