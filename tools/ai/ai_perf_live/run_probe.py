"""Stage and run an isolated native Forge client; never edits production mods or saves.
The only game world input is the existing disposable seed fixture, not a user save.
"""
from pathlib import Path
import argparse,json,shutil,subprocess,hashlib,os,time,zipfile
ROOT=Path(__file__).resolve().parents[3]
PACK=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
OLD=Path('D:/CodexBuilds/radar-bench-1129')
BASE=ROOT/'build/ai-perf-live';GAME=BASE/'game';OUT=BASE/'run'
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def stage(candidate=None):
 if GAME.exists():raise RuntimeError('Isolated game already exists; inspect it rather than overwriting')
 if candidate is not None:
  if not candidate.is_file():raise RuntimeError('Candidate jar does not exist: '+str(candidate))
  with zipfile.ZipFile(candidate) as archive:
   identity=dict(row.split('=',1) for row in archive.read('radaraddon/build.properties').decode('utf-8').splitlines() if '=' in row)
   if identity.get('commit') in (None,'','unknown'):raise RuntimeError('Candidate has no traceable source commit')
   if identity.get('dirty')!='false':raise RuntimeError('Candidate source must be committed before native acceptance')
   if not all('assets/radaraddon/seal/'+name+'.dat' in archive.namelist() for name in 'frp'):raise RuntimeError('Candidate lacks sealed cores')
 BASE.mkdir(parents=True,exist_ok=True)
 jars=[p for p in (PACK/'mods').glob('*.jar') if 'simplelogin' not in p.name.lower()]
 size=sum(p.stat().st_size for p in jars)
 if shutil.disk_usage(BASE).free<size+3*1024**3:raise RuntimeError('Insufficient free space for isolated client')
 (GAME/'mods').mkdir(parents=True);OUT.mkdir(exist_ok=False)
 for p in jars:shutil.copy2(p,GAME/'mods'/p.name)
 if candidate is not None:shutil.copy2(candidate,GAME/'mods/early-warning-0.1.7.0.jar')
 shutil.copy2(BASE/'probe.jar',GAME/'mods/aiperfprobe.jar')
 for folder in ['config','defaultconfigs','kubejs','ai_config']:
  if (PACK/folder).is_dir():shutil.copytree(PACK/folder,GAME/folder)
 (GAME/'ai_schematics').mkdir()
 for name in ['default-noxes-FOX3.nbt','noxes-FOX3_ai_vehicle.json']:shutil.copy2(PACK/'ai_schematics'/name,GAME/'ai_schematics'/name)
 shutil.copy2(PACK/'options.txt',GAME/'options.txt')
 taov=GAME/'config/taov_core-common.toml'
 cfg=taov.read_text(encoding='utf-8');assert 'shouldGenerateAI = true' in cfg or 'shouldGenerateAI = false' in cfg
 taov.write_text(cfg.replace('shouldGenerateAI = true','shouldGenerateAI = false'),encoding='utf-8')
 shutil.copytree(PACK/(PACK.name+'-natives'),GAME/'forge-natives')
 save=GAME/'saves/ai-perf-disposable';save.mkdir(parents=True)
 shutil.copy2(OLD/'seed-742011.dat',save/'level.dat')
 (GAME/'tmp').mkdir()
 (OUT/'manifest.json').write_text(json.dumps({'baseline':sha(PACK/'mods/early-warning-0.1.7.0.jar'),'candidate':sha(GAME/'mods/early-warning-0.1.7.0.jar'),'probe':sha(BASE/'probe.jar'),'modCount':len(jars),'seedFixture':sha(save/'level.dat'),'window':[1280,720],'settings':'copied unchanged; isolated spectator viewpoint; native graphics','mode':'selected at launch; no acceptance implied by staging'},indent=2),encoding='utf-8')
 print('STAGED',len(jars),'mods in separate game; production files unchanged',flush=True)
def run(mode='count-baseline',hull_ids='',heap_mib=15360,native_count=1):
 if not 1<=native_count<=8:raise ValueError('native_count must be 1..8')
 if not 4096<=heap_mib<=24576:raise ValueError('heap_mib outside isolated test safety bounds')
 if mode in ('flight-check','residency-check','highspeed-native') and hull_ids:raise ValueError(mode+' requires a fresh empty fixture; no reused hull ids')
 if mode=='cull-ab' and hull_ids:
  ids=[int(x) for x in hull_ids.split(',') if x]
  if len(ids)!=8 or len(set(ids))!=8 or min(ids)<=0:raise ValueError('cull-ab requires eight distinct fixture hull ids')
 if (OUT/"probe.log").exists():raise RuntimeError("Existing measurement: archive the run explicitly; never append or overwrite evidence")
 # Native 15GB run exhausted OS commit despite the old heap+2GB physical check.
 # Check both physical headroom and commit capacity; never shrink the gate to force a launch.
 gate="$g=Get-CimInstance Win32_Process -Filter \"Name='javaw.exe' or Name='java.exe'\" | Where-Object {$_.CommandLine -match 'BootstrapLauncher|cpw.mods.modlauncher.Launcher'};if($g){exit 9};$m=Get-CimInstance Win32_PerfFormattedData_PerfOS_Memory;if(!$m){exit 8};$freeCommit=[math]::Floor(($m.CommitLimit-$m.CommittedBytes)/1MB);@{availableMiB=[int]$m.AvailableMBytes;commitFreeMiB=$freeCommit;requiredPhysicalMiB=__PHYSICAL__;requiredCommitMiB=__COMMIT__}|ConvertTo-Json -Compress;if($m.AvailableMBytes -lt __PHYSICAL__ -or $freeCommit -lt __COMMIT__){exit 8}"
 gate=gate.replace('__PHYSICAL__',str(heap_mib+5120)).replace('__COMMIT__',str(heap_mib+8192))
 check=subprocess.run(['powershell.exe','-NoProfile','-Command',gate],capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW)
 if check.stdout:print('MEMORY_GATE',check.stdout.decode('utf-8',errors='replace').strip(),flush=True)
 if check.returncode:raise RuntimeError('Existing game or insufficient physical/commit headroom; no new client launched')
 cfg=json.loads((OLD/'isolated-launch.json').read_text(encoding='utf8'))
 native=GAME/'forge-natives';tmp=GAME/'tmp';redirect={'-Djava.library.path':native,'-Djna.tmpdir':tmp,'-Dorg.lwjgl.system.SharedLibraryExtractPath':native,'-Dio.netty.native.workdir':tmp}
 jvm=[opt.split('=',1)[0]+'='+str(redirect[opt.split('=',1)[0]]) if opt.split('=',1)[0] in redirect else opt for opt in cfg['jvm']]
 cmd=[cfg['java'],'-Xmx'+str(heap_mib)+'m','-Daiperf.mode='+mode,'-Daiperf.hullIds='+hull_ids,*jvm,'-Djava.io.tmpdir='+str(tmp),'-Daiperf.output='+str(OUT),'-Xlog:gc:file=bench-gc.log','-cp',';'.join(cfg['classpath']),'cpw.mods.bootstraplauncher.BootstrapLauncher','--username','AiPerfBench','--version',PACK.name,'--gameDir',str(GAME),'--assetsDir',str(PACK.parents[1]/'assets'),'--assetIndex','5','--uuid','00000000000000000000000000000002','--accessToken','0','--clientId','0','--xuid','0','--userType','legacy','--versionType','release','--launchTarget','forgeclient','--fml.forgeVersion','47.3.32','--fml.mcVersion','1.20.1','--fml.forgeGroup','net.minecraftforge','--fml.mcpVersion','20230612.114412','--width','1280','--height','720','--quickPlaySingleplayer','ai-perf-disposable']
 cmd.insert(1,'-Daiperf.nativeCount='+str(native_count))
 startup=subprocess.STARTUPINFO();startup.dwFlags|=subprocess.STARTF_USESHOWWINDOW;startup.wShowWindow=subprocess.SW_HIDE
 with (OUT/'console.log').open('wb') as log:
  proc=subprocess.Popen(cmd,cwd=GAME,stdout=log,stderr=subprocess.STDOUT,startupinfo=startup)
  (OUT/'process.json').write_text(json.dumps({'pid':proc.pid,'started':time.time()}),encoding='utf-8')
  print('STARTED isolated game PID',proc.pid,flush=True)
  rc=proc.wait()
 print('CLIENT EXIT',rc,flush=True)
 trace=OUT/'probe.log'
 marker='END '+mode if mode in ('highspeed-native','flight-check','residency-check') else ('END stages=2' if mode=='pilot-functional' else 'END stages=8')
 complete=trace.is_file() and marker in trace.read_text(encoding='utf-8') and 'FAIL ' not in trace.read_text(encoding='utf-8')
 if complete and mode=='flight-check':
  summary=OUT/'flight-summary.json'
  data=json.loads(summary.read_text(encoding='utf-8')) if summary.is_file() else {}
  complete=data.get('complete') is True and data.get('purged')==8 and data.get('fastSamples',0)>=20 and data.get('slowSamples',0)>=5 and data.get('warmTickets',0)>0 and data.get('maxDisplacement',0)>=1500
 if complete and mode=='highspeed-native':
  data=json.loads((OUT/'native-flight-summary.json').read_text(encoding='utf-8'))
  complete=data.get('complete') is True and data.get('speedGatePassed') is True and data.get('hulls')==native_count
 if complete and mode=='residency-check':
  data=json.loads((OUT/'residency-summary.json').read_text(encoding='utf-8'))
  complete=(data.get('complete') is True and data.get('hulls')==native_count and data.get('purged')==native_count
   and data.get('fastSamples',0)>=20 and data.get('farSamples',0)>=10
   and 20000<=data.get('allHullRange',0)<=20500 and data.get('distanceRelease') is True)
 if not complete:raise RuntimeError('Client exited without the complete requested measurement; inspect probe.log')
 raise SystemExit(rc)
if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('--stage',action='store_true');parser.add_argument('--run',action='store_true');parser.add_argument('--mode',choices=['count-baseline','cull-ab','flight-check','residency-check','pilot-functional','highspeed-native'],default='count-baseline');parser.add_argument('--hull-ids',default='');parser.add_argument('--heap-mib',type=int,default=15360);parser.add_argument('--native-count',type=int,default=1);parser.add_argument('--base',type=Path);parser.add_argument('--candidate',type=Path);a=parser.parse_args()
 if a.base:BASE=a.base.resolve();GAME=BASE/'game';OUT=BASE/'run'
 if a.stage:stage(a.candidate)
 if a.run:run(a.mode,a.hull_ids,a.heap_mib,a.native_count)
