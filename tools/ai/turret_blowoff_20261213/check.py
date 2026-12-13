#!/usr/bin/env python3
"""Production solver; real MC NBT/poses; actual handover helper with declared world/Create/VS/spawn boundaries."""
from pathlib import Path
import argparse,copy,hashlib,importlib.util,json,os,re,struct,subprocess,sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def module(name,path):
    spec=importlib.util.spec_from_file_location(name,path);result=importlib.util.module_from_spec(spec);spec.loader.exec_module(result);return result
def native_fixture():
    sys.path.insert(0,str(ROOT/'tools/ai'))
    from jar_ai_blueprint import read_nbt,write_nbt
    assembly=module('turret_assembly_fixture',ROOT/'tools/ai/creative_turret_fix_20261213/check.py')
    resource=ROOT/'src/main/resources/data/radaraddon/ground_blueprints/n90m.nbt'
    _,tag=read_nbt(resource.read_bytes());cells,boxes=assembly.ground(tag);shell,gun,_=assembly.capture(cells,boxes)
    keys={'id','Material','material_data','EnableCT','Connections','Welds','Facing','OpenProgress','OpenDirection','HmgYaw','HmgPitch','aps_yaw','aps_yaw_t'}
    def vector(x,y,z):return 9,(6,[struct.pack('>d',v) for v in (x,y,z)])
    parts=[]
    for group in (gun,shell):
        output=[]
        for pos in sorted(group):
            state,tag=cells[pos];visual={k:copy.deepcopy(v) for k,v in tag.items() if k in keys}
            if 'material_data' in visual:
                for _,value in visual['material_data'][1].values():value.pop('consumedItem',None)
            x,y,z=pos;packed=((x&0x3ffffff)<<38)|((z&0x3ffffff)<<12)|(y&0xfff)
            output.append({'Pos':(4,packed),'State':(10,state),'Visual':(10,visual)})
        parts.append({'Origin':vector(0,0,0),'X':vector(1,0,0),'Y':vector(0,1,0),'Z':vector(0,0,1),'Cells':(9,(10,output))})
    path=HERE/'build/n90m_snapshot.nbt';path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(write_nbt('',{'Version':(3,1),'Parts':(9,(10,parts))}))
    return path,{'resource':str(resource.relative_to(ROOT)),'sha256':sha(resource),'assemblyOracleSha256':sha(ROOT/'tools/ai/creative_turret_fix_20261213/check.py'),
                 'cbcBlocks':len(gun),'shellBlocks':len(shell),'note':'Bundled palette/material NBT is used for native size accounting, not an assembled-game render.'}
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--reference-command',type=Path,required=True);args=parser.parse_args()
    prior=json.loads(args.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    jars=[Path(p) for p in prior[prior.index('-cp')+1].split(os.pathsep) if 'interface-only' not in p and 'signatures-only' not in p]
    cp=os.pathsep.join(map(str,jars));evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    fixture,fixture_record=native_fixture()
    sources=sorted((BASE/'ai/ground/debris').rglob('*.java'))
    before={str(p.relative_to(ROOT)):sha(p) for p in sources}
    def run(name,selected,main,extra=(),boundaries=None):
        build=HERE/'build'/name;(build/'classes').mkdir(parents=True,exist_ok=True);(build/'empty').mkdir(exist_ok=True)
        additional=[]
        for path,code in (boundaries or {}).items():
            p=build/'boundaries'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code);additional.append(p)
        command=list(map(str,[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes']+selected+additional))
        compiled=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (evidence/(name+'-compile.log')).write_text(compiled.stdout)
        if compiled.returncode:print(compiled.stdout);raise SystemExit(compiled.returncode)
        command=list(map(str,[java,'-XX:-UsePerfData','-cp',str(build/'classes')+os.pathsep+cp,main]+list(extra)))
        result=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (evidence/(name+'.log')).write_text(result.stdout)
        if result.returncode:print(result.stdout);raise SystemExit(result.returncode)
        match=re.search(r'(\d+) assertions passed',result.stdout);assert match,result.stdout
        scenario=re.search(r'(\d+) scenarios',result.stdout)
        record={'assertions':int(match.group(1)),'completeProductionSources':{str(p.relative_to(ROOT)):sha(p) for p in selected if BASE in p.parents},
                'boundaryDeclarations':{p:hashlib.sha256(c.encode()).hexdigest() for p,c in (boundaries or {}).items()},'logSha256':sha(evidence/(name+'.log'))}
        if scenario:record['scenarios']=int(scenario.group(1))
        print(name+': '+str(record['assertions'])+' assertions passed');return record
    debris=BASE/'ai/ground/debris'
    result={}
    result['body']=run('body',[debris/'TurretDebrisBody.java',BASE/'vehicle/wheel/WheelHeightProbe.java',HERE/'TurretBodyChecks.java'],'TurretBodyChecks')
    result['snapshot']=run('snapshot',[debris/n for n in ('TurretDebrisSnapshot.java','TurretDebrisCell.java','TurretDebrisPart.java')]+[HERE/'TurretSnapshotChecks.java'],'TurretSnapshotChecks',[fixture])
    boundaries=module('handover_boundaries',HERE/'handover_boundaries.py').SOURCES
    result['handover']=run('handover',[debris/n for n in ('GroundTurretBlowoff.java','TurretNativeDetach.java','TurretDebrisSnapshot.java','TurretDebrisCell.java','TurretDebrisPart.java','TurretDebrisBudget.java')]+[HERE/'TurretHandoverChecks.java'],
        'com.yourname.radaraddon.ai.ground.debris.TurretHandoverChecks',boundaries=boundaries)
    record={'scope':__doc__,'result':'PASS','assertions':sum(v['assertions'] for v in result.values()),'checks':result,'bundledN90M':fixture_record,
            'production':before,'sourceUnchanged':all(sha(ROOT/p)==h for p,h in before.items()),'runnerSha256':sha(Path(__file__)),
            'notValidated':['Actual mod binary/Mixin loading','Client Copycats/BER rendering or multiplayer display','Full native entity world save/unload and Forge tick pipeline','Full Gradle release/reobfuscation']}
    (evidence/'result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({'result':record['result'],'assertions':record['assertions'],'sourceUnchanged':record['sourceUnchanged']}))
    assert record['sourceUnchanged']
if __name__=='__main__':main()
