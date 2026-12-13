#!/usr/bin/env python3
"""Joint compile of this change against real MC/Forge APIs; external-mod/sibling signature boundaries stay explicit."""
import hashlib,json,os,subprocess
from pathlib import Path
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
SRC=ROOT/'src/main/java'
BUILD=HERE/'build/api';OUT=HERE/'evidence'
for d in [BUILD/'classes',BUILD/'empty',BUILD/'declarations',OUT]:d.mkdir(parents=True,exist_ok=True)
reference=ROOT/'tools/ai/nz90m_20261213/aps/evidence/api-command.json'
prior=json.loads(reference.read_text());cp=prior[prior.index('-cp')+1].split(os.pathsep)
cp.insert(0,prior[prior.index('-d')+1])
extra=Path('/workspace/scratch/d9965c3b6f9a/radaraddon-ifv8-suppression-20261213/tools/ai/ifv8_suppression_20261213/evidence/api-command.json')
other=json.loads(extra.read_text());cp.append(other[other.index('-d')+1])
# These are the real Minecraft/Forge classpaths used by the previous source-verified API checks, not behavior test facades.
cp.extend(other[other.index('-cp')+1].split(os.pathsep));cp=list(dict.fromkeys(cp))
PREFIX='com/yourname/radaraddon/'
paths=[p.relative_to(SRC).as_posix() for p in sorted((SRC/PREFIX/'ai/ground/guards').glob('*.java'))]
paths += [PREFIX+p+'.java' for p in [
    'ai/ground/secondary/GroundGuardDevices','ai/ground/secondary/GroundSecondaryGuns','ai/ground/secondary/GroundSecondaryReload',
    'ai/ground/secondary/GroundTankAps','bread/hardkill/BreadApsBlockEntity','bread/hardkill/BreadApsEngage','bread/hardkill/BreadApsLauncherBlock',
    'ai/ground/core/GroundCoreBlockEntity','ai/ground/gun/GroundGunRegistry',
    'campaign/CampaignGuardAps','campaign/CampaignUnit',
    'ai/ground/body/GroundBlueprint','ai/ground/body/GroundTankBuild','ai/ground/body/GroundTankSpawner',
    'ai/ground/GroundShipReset','ai/ground/GroundTruckTest',
    'ai/ground/gun/GroundGunFrame','ai/ground/gun/GroundGunnery','ai/ground/gun/GroundGunSpec','ai/ground/gun/GroundTurretPort',
    'ai/ground/gun/GroundGunEntry','ai/ground/gun/GroundGunHold','campaign/CampaignKind']]
declfile=HERE/'api_declarations.json'
declarations=json.loads(declfile.read_text()) if declfile.exists() else {}
bodydecl=HERE/'api_body_declarations.json'
if bodydecl.exists():declarations.update(json.loads(bodydecl.read_text()))
for p in sorted((SRC/PREFIX/'firecontrol').glob('*.java')):
    paths.append(p.relative_to(SRC).as_posix())
decl=[]
for name,source in declarations.items():
    p=BUILD/'declarations'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source);decl.append(p)
prod=[SRC/p for p in paths]
before={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in prod}
cmd=[prior[0],'--release','17','-proc:none','-implicit:none','-Xmaxerrs','150','-encoding','UTF-8','-sourcepath',str(BUILD/'empty'),'-cp',os.pathsep.join(cp),'-d',str(BUILD/'classes'),*map(str,prod),*map(str,decl)]
r=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
(OUT/'api-command.json').write_text(json.dumps(cmd,indent=2)+'\n');(OUT/'api-javac.log').write_text(r.stdout)
report={'exit':r.returncode,'production_classes':len(prod),'source_sha256':before,'unchanged':all(hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==h for p,h in before.items()),'declarations':sorted(declarations),'boundary':'Actual MC1.20.1/Forge47.2 plus documented signatures for unavailable external mod and unchanged sibling implementations; no Gradle/reobf or runtime claim.'}
(OUT/'api-result.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps({k:report[k] for k in ['exit','production_classes','unchanged']}))
if r.returncode:print(r.stdout[:24000])
raise SystemExit(r.returncode)
