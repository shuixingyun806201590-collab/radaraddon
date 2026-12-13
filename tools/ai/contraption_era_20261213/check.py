#!/usr/bin/env python3
"""Execute production moving-ERA, CBC entry, RPG collision/terminal and native MC shape arithmetic."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import facades

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
JAVA=ROOT/'src/main/java/com/yourname/radaraddon'
BRIDGE=ROOT/'tools/ai/turret_weapons_20261213/bridge'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime',type=Path,required=True)
    parser.add_argument('--baseline-entry',choices=('cbc','rpg'))
    args=parser.parse_args()
    mode=args.baseline_entry or 'current'
    jdk=Path((args.runtime/'jdk-home.txt').read_text().strip())
    classpath=(args.runtime/'classpath.txt').read_text().strip()
    stage=HERE/'build'/mode
    if stage.exists():shutil.rmtree(stage)
    fixtures=stage/'fixtures';classes=stage/'classes'
    fixtures.mkdir(parents=True);classes.mkdir()
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    shared=runpy.run_path(str(BRIDGE/'check.py'))
    data=facades.build(ROOT,shared['method'],shared['reference'])
    generated=[]
    for name,body in data.items():
        path=fixtures/(name+'.java');path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body+'\n')
        generated.append(path)
    names=['ContraptionWeapons','WeaponMount','WeaponAddress','WeaponDevice','WeaponBinding','WeaponCell','WeaponLayout',
           'WeaponStorage','TaovCompanionPose','TaovCompanionFields','TaovCompanionFieldCache','ContraptionPanels','ContraptionPanelHit']
    production=[JAVA/'contraption/weapon'/(name+'.java') for name in names]
    production += [JAVA/path for path in ('contraption/ContraptionBlockEntitySwap.java','bread/block/SingleUsePanel.java',
                   'turret/TurretRay.java','ai/ground/gun/GroundTurretArmor.java','ai/ground/gun/GroundTurretArmorShape.java',
                   'bread/rpg/BreadRpgCollision.java','bread/rpg/BreadRpgTerminal.java')]
    sources={str(path.relative_to(ROOT)):sha(path) for path in production}
    baseline=None
    if args.baseline_entry:
        name='GroundTurretArmor.java' if args.baseline_entry=='cbc' else 'BreadRpgTerminal.java'
        baseline=json.loads((HERE/'reference'/(name+'.json')).read_text())
        raw=baseline['content'].encode()
        assert hashlib.sha1(b'blob '+str(len(raw)).encode()+b'\0'+raw).hexdigest()==baseline['sha']
        old=stage/'baseline'/name;old.parent.mkdir();old.write_bytes(raw)
        production=[old if path.name==name else path for path in production]
    cmd=[str(jdk/'bin/javac'),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-sourcepath',str(stage/'empty'),
         '-cp',classpath,'-d',str(classes)]+list(map(str,production+generated+[HERE/'PanelChecks.java']))
    (evidence/(mode+'-command.json')).write_text(json.dumps(cmd,indent=2)+'\n')
    compiled=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/(mode+'-javac.log')).write_text(compiled.stdout)
    result={'mode':mode,'compile_exit':compiled.returncode,'production_sources':sources,
            'scope':'Actual production class bodies; MC 1.20.1 vector/AABB/voxel shape/BlockHitResult/NBT binaries and exact Create 0.5.1.j forward/inverse transforms.',
            'boundaries':'World/BE/residency, Forge event dispatch, network transport, effects, terminal own-ship policy and legacy damage sink are deterministic explicit facades. Not a modded server, Mixin application or actual save/load run.',
            'baseline':None if baseline is None else {key:baseline[key] for key in ('repository','ref','path','sha')}}
    if compiled.returncode:
        result['status']='COMPILE_FAILURE'
        print(compiled.stdout)
    else:
        run=subprocess.run([str(jdk/'bin/java'),'-ea','-cp',str(classes)+os.pathsep+classpath,
                            'com.yourname.radaraddon.contraption.weapon.PanelChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (evidence/(mode+'-behavior.log')).write_text(run.stdout)
        result.update(run_exit=run.returncode,status='PASS' if run.returncode==0 else 'BEHAVIOR_FAILURE',behavior_sha256=sha(evidence/(mode+'-behavior.log')))
        print(run.stdout)
    result['unchanged_during_run']=all(sha(ROOT/path)==digest for path,digest in sources.items())
    result['harness_sha256']={path.name:sha(path) for path in (Path(__file__),HERE/'facades.py',HERE/'PanelChecks.java')}
    (evidence/(mode+'-result.json')).write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps({key:result.get(key) for key in ('mode','status','compile_exit','run_exit','unchanged_during_run')}))
    return 0 if result['status']=='PASS' and result['unchanged_during_run'] else 1


if __name__=='__main__':
    raise SystemExit(main())
