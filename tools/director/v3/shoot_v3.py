"""Operate a real Forge world using a pinned, unmodified shipping jar and a separate field crew."""
import argparse,hashlib,json,os,re,shutil,sys,zipfile,subprocess
from pathlib import Path

HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent/'promo'))
import shoot,forge
ROOT=HERE.parents[2]
BASE=ROOT/'build/promo38-v3'
SHIP="f9a84c68b0f5439cc8630af2256fa0dfac2a25ea143d54d9cdb30bca9a1e63fc"
def check_pool():
    # Read only. Never boot a stopped distro, take its locks or stop a running client.
    opts=dict(timeout=10,creationflags=0x08000000)
    active=subprocess.check_output(['wsl.exe','--list','--running','--quiet'],**opts)
    if 'HseBench' in active.replace(b'\0',b'').decode('utf8','replace').split():
        names=subprocess.check_output(['wsl.exe','-d','HseBench','-e','ps','-eo','comm='],**opts).split()
        if b'java' in names or b'Xvfb' in names:raise RuntimeError('WSL game pool busy, defer filming')
def game_processes():
    # Explicit Gradle builds have no game window. An unreadable Java process may be a player.
    query=r"""$ErrorActionPreference='Stop'
    $all=Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'"
    $builders=@($all | Where-Object {$_.CommandLine -match 'org[.]gradle[.](wrapper[.]GradleWrapperMain|launcher[.]daemon[.]bootstrap[.]GradleDaemon)\b'} | ForEach-Object {$_.ProcessId})
    foreach ($p in $all) {
        # The standalone tread arithmetic check has neither a game nor a graphics context.
        if ($p.CommandLine -match '\scom[.]yourname[.]radaraddon[.]vehicle[.]wheel[.]TrackLoopCacheProbe(?:\s|$)' -and
            $p.CommandLine -notmatch 'forgeclient|bootstraplauncher|--gameDir|net[.]minecraft[.]client[.]main' -and
            !(Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue).MainWindowTitle) { continue }
        if(!$p.CommandLine -or $p.CommandLine -match '\bforgeclient(?:userdev|dev)?\b|net\.minecraft\.client\.main\.Main\b|--gameDir|\.minecraft[\\/]versions[\\/]|bootstraplauncher\.BootstrapLauncher' -or
           (Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue).MainWindowTitle -match 'Minecraft|海猴' -or
           ($p.ProcessId -notin $builders -and $p.ParentProcessId -notin $builders)) { $p.ProcessId }
    }"""
    try:
        lines=subprocess.check_output(['powershell','-NoProfile','-Command',query],timeout=12,creationflags=0x08000000).splitlines()
    except (subprocess.TimeoutExpired,subprocess.CalledProcessError):
        # CIM can stall while Forge is loading. Treat every Java process as a player on fallback.
        lines=subprocess.check_output(['powershell','-NoProfile','-Command',
                   'Get-Process | Where-Object {$_.ProcessName -in "java","javaw"} | ForEach-Object {$_.Id}'],
                   timeout=20,creationflags=0x08000000).splitlines()
    return {int(line) for line in lines if line.isdigit()}
def fingerprint(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def build():
    shoot.WORK=forge.HERE=BASE
    shoot.HERE=HERE
    forge.PROBE=BASE/'v3-stage.jar'
    shoot.build()
    with zipfile.ZipFile(forge.PROBE,'a') as z:
        if any('/Action.' in n or '/GunRound.' in n or '/BreakCheck.' in n for n in z.namelist()):raise RuntimeError('unexpected stage')
        cfg=json.loads((HERE/'v3.observer.json').read_text())
        cfg["client"]=["FilmPlayback","FilmPackets","V3Packets","DisplayPath","SetPause","StageActors","TrenchSeed",
                       "SingleParticleFrame","SingleParticleClock","HidePicker","SkipSpareLimbs"]
        z.writestr('v3.observer.json',json.dumps(cfg))
        z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\nMixinConfigs: v3.observer.json\r\n\r\n')
    print('stage',fingerprint(forge.PROBE),flush=True)
def main():
    forge.javas=game_processes
    parser=argparse.ArgumentParser()
    parser.add_argument('label')
    parser.add_argument('--build-only',action='store_true')
    parser.add_argument('--prepare',action='store_true')
    parser.add_argument('--ready',action='store_true')
    parser.add_argument('--pickup',choices=['jump','range','retaliate','duel','claw'])
    parser.add_argument('--release-sha256',default=SHIP,help='Pinned deployed build for a new production take')
    parser.add_argument('--target',choices=['n90m','n54','z90m','s50'],default='n90m')
    parser.add_argument('--distance',type=int,default=24)
    parser.add_argument('--side',type=int,default=7)
    parser.add_argument('--project',action='store_true',help='Reassemble resident models on the original seed for v3m')
    parser.add_argument('--refresh',action='store_true',help='Repeat selected archived shots at new camera angles')
    parser.add_argument('--inserts',action='store_true',help='Early infantry advance and uninterrupted shellrack closeups')
    parser.add_argument('--flank',action='store_true',help='Side coverage of the same advance and turret flight')
    parser.add_argument('--air',action='store_true',help='Cover the full original bombing sequence')
    parser.add_argument('--duration',type=int,default=2100)
    parser.add_argument('--x',type=int,default=22976)
    parser.add_argument('--z',type=int,default=6376)
    a=parser.parse_args()
    if not re.fullmatch('v3[a-z][a-z0-9]{0,14}',a.label):raise ValueError('new v3 session name required')
    forge.HERE=BASE
    forge.PROBE=BASE/'v3-stage.jar'
    a.java=str(shoot.JDK/'java.exe')
    host=shoot.MINE/'versions'/shoot.PACK
    a.jar=host/'mods'/forge.GAME_JAR
    a.client=host/(shoot.PACK+'.jar')
    a.assets=shoot.MINE/'assets'
    a.libraries=shoot.MINE/'libraries'
    a.template=ROOT/'build/forge-director/template/level.dat'
    a.fixture=forge.BASE
    a.run=False
    pinned=a.release_sha256.lower()
    if not re.fullmatch('[a-f0-9]{64}',pinned) or fingerprint(a.jar)!=pinned:raise RuntimeError('installed build changed, reconcile before recording')
    if not a.ready:
        build()
        if a.build_only:return
        a.prepare=True
        out=forge.configure(a)
        game=out/'game'
        (game/'v3-session').write_text('Field92'+a.label)
        if a.project:
            source=BASE/'run-promov3m/game'
            for name in ('original.bin','field.tsv'):shutil.copyfile(source/name,game/name)
            (game/'play-v3m').write_text('v3m')
            (game/'column').write_text('INF')
            target=game/'config/radaraddon/director'
            (target/'takes').mkdir(parents=True,exist_ok=True)
            for name in ('audit.json','gate.txt'):
                shutil.copyfile(source/'config/radaraddon/director'/name,target/name)
            take=json.loads((target/'audit.json').read_text('utf8'))['take']
            shutil.copyfile(source/'config/radaraddon/director/takes'/take,target/'takes'/take)
            shutil.copyfile(source/'checks.txt',game/'capture-checks.txt')
            if a.refresh:
                angle=['--air'] if a.air else (['--flank'] if a.flank else (['--inserts'] if a.inserts else []))
                angle+=['--release-sha256',pinned]
                subprocess.run([sys.executable,'-B',str(HERE/'reproject.py'),str(game),*angle],check=True)
            else:
                subprocess.run([sys.executable,'-B',str(HERE/'plan_m.py'),str(target)],check=True)
                subprocess.run([sys.executable,'-B',str(HERE/'release.py'),str(game)],check=True,stdout=subprocess.DEVNULL)
        opts=game/'options.txt'
        wide=a.pickup=='duel'
        opts.write_text(opts.read_text().replace('simulationDistance:6','simulationDistance:15' if wide else 'simulationDistance:8')
                        .replace('renderDistance:12','renderDistance:18' if wide else 'renderDistance:12')
                        .replace('soundCategory_master:0.0','soundCategory_master:1.0')
                        .replace('maxFps:40','maxFps:45')+'bobView:false\nparticles:0\nmusicVolume:0.0\nsoundCategory_music:0.0\n')
        args=out/'run.args'
        if a.pickup in ('duel','claw'):
            # Leave system RAM for the client renderer, Forge and the PNG queue.
            args.write_text(args.read_text().replace('-Xmx8200m','-Xmx4300m')
                            .replace('ActiveProcessorCount=8','ActiveProcessorCount=6'))
        args.write_text(f'"-Dradaraddon.soldier.debug=true"\n"-Dv3.release={pinned}"\n"-Dv3.duration={a.duration}"\n"-Dv3.x={a.x}"\n"-Dv3.z={a.z}"\n'+args.read_text())
        if a.pickup:
            if a.project:raise ValueError("a pickup must be a new recording")
            args.write_text(f'"-Dpickup.kind={a.pickup}"\n"-Dpickup.tank={a.target}"\n"-Dpickup.distance={a.distance}"\n"-Dpickup.side={a.side}"\n'+args.read_text())
        if '--prepare' in sys.argv:return
    else:
        out=BASE/('run-promo'+a.label)
        game=out/'game'
    if (out/'bootstrap.log').exists() or not (game/'v3-session').is_file() or fingerprint(game/'mods'/forge.GAME_JAR)!=pinned:
        raise RuntimeError('unexpected or used set')
    if fingerprint(game/'mods'/forge.PROBE.name)!=fingerprint(forge.PROBE):raise RuntimeError('stage mismatch')
    check_pool()
    raise SystemExit(forge.launch(a.java,out))
if __name__=='__main__':main()
