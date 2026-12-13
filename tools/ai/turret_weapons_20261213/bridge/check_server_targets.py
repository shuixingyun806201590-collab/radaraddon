#!/usr/bin/env python3
"""Actual source/annotation target contract, not native Mixin application or dedicated-server boot.

JDK parser reads the fixed Create declarations and the unmodified current/old mixins.
The actual Forge RuntimeDistCleaner bytecode is inspected to corroborate method stripping.
"""
from pathlib import Path
import argparse,hashlib,json,os,subprocess,tempfile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
CONFIG='src/main/resources/mixins.radaraddon.json'
COMMON='create.MixinContraptionWeapons'
CLIENT='create.MixinContraptionWeaponClientState'
PREFIX='src/main/java/com/yourname/radaraddon/mixin/'

def digest(data):return hashlib.sha256(data).hexdigest()
def blob(data):return hashlib.sha1(('blob '+str(len(data))+'\0').encode()+data).hexdigest()
def invoke(command):
    result=subprocess.run(list(map(str,command)),text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if result.returncode:raise RuntimeError(result.stdout)
    return result.stdout
def fixed_reference(path):
    entry=json.loads(path.read_text())
    assert blob(entry['content'].encode())==entry['sha'],str(path)+' differs from its immutable Git blob'
    return entry

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--jdk',type=Path,required=True)
    ap.add_argument('--fml-loader',type=Path,required=True)
    ap.add_argument('--source-root',type=Path,default=ROOT)
    args=ap.parse_args()
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    reference=fixed_reference(HERE/'reference/ace.json')
    old=json.loads((HERE/'reference/server-target-baseline.json').read_text())
    assert old['commit']=='9cbde1855dd2cdbb6f7dd955442f375d5f6edfae'
    for entry in old['files']:
        assert blob(entry['content'].encode())==entry['sha'],entry['path']+' old source mismatch'
    with tempfile.TemporaryDirectory(prefix='turret-server-target-') as temp:
        work=Path(temp);classes=work/'classes';classes.mkdir()
        upstream=work/'AbstractContraptionEntity.java';upstream.write_text(reference['content'])
        invoke([args.jdk/'bin/javac','--release','17','-proc:none','-encoding','UTF-8','-d',classes,HERE/'MixinTargetContract.java'])
        def parse(mode,path):return invoke([args.jdk/'bin/java','-cp',classes,'MixinTargetContract',mode,path])
        methods={}
        for line in parse('target',upstream).splitlines():
            marker,name,side=line.split('\t');assert marker=='M'
            methods.setdefault(name,set()).add(side)
        assert methods['handleBlockChange']=={'CLIENT'},'Actual Create target must be client-only'
        assert 'COMMON' in methods['tick'] and 'COMMON' in methods['remove']
        assert 'COMMON' in methods['setBlock'] and 'COMMON' in methods['handlePlayerInteraction']
        available={side:{name for name,sides in methods.items() if 'COMMON' in sides or side in sides}
                   for side in ('CLIENT','DEDICATED_SERVER')}
        assert 'handleBlockChange' not in available['DEDICATED_SERVER']
        assert 'handleBlockChange' in available['CLIENT']

        def evaluate(root):
            config=json.loads((root/CONFIG).read_text());default=config.get('injectors',{}).get('defaultRequire',0)
            outcomes=[];failures=[];source_hashes={CONFIG:digest((root/CONFIG).read_bytes())}
            for name in (COMMON,CLIENT):
                sides=[]
                if name in config['mixins']:sides += ['CLIENT','DEDICATED_SERVER']
                if name in config['client']:sides += ['CLIENT']
                if not sides:continue
                path=PREFIX+name.replace('.','/')+'.java';source=root/path
                source_hashes[path]=digest(source.read_bytes())
                for line in parse('mixin',source).splitlines():
                    marker,callback,required,selectors=line.split('\t');assert marker=='I'
                    required=int(required);required=default if required<0 else required
                    names=[value.split('(',1)[0] for value in selectors.split('|')]
                    for side in sides:
                        matched=sorted(set(names)&available[side])
                        entry={'mixin':name,'callback':callback,'selectors':names,'side':side,'require':required,'matched':matched}
                        outcomes.append(entry)
                        if required>0 and not matched:failures.append(entry)
            return {'failures':failures,'checks':outcomes,'sourceSha256':source_hashes}

        current=evaluate(args.source_root)
        assert not current['failures'],json.dumps(current['failures'])
        config=json.loads((args.source_root/CONFIG).read_text())
        assert COMMON in config['mixins'] and CLIENT in config['client'] and CLIENT not in config['mixins']
        assert any(c['mixin']==CLIENT and c['selectors']==['handleBlockChange'] and c['matched']==['handleBlockChange']
                   and c['side']=='CLIENT' and c['require']>=1 for c in current['checks'])
        old_root=work/'old'
        for entry in old['files']:
            path=old_root/entry['path'];path.parent.mkdir(parents=True,exist_ok=True);path.write_text(entry['content'])
        rejected=evaluate(old_root)
        assert len(rejected['failures'])==1,rejected
        failure=rejected['failures'][0]
        assert failure['mixin']==COMMON and failure['selectors']==['handleBlockChange'] and failure['side']=='DEDICATED_SERVER' and failure['require']==1

        disassembly=invoke([args.jdk/'bin/javap','-p','-c','-classpath',args.fml_loader,'net.minecraftforge.fml.loading.RuntimeDistCleaner'])
        start=disassembly.index('Field org/objectweb/asm/tree/ClassNode.methods:')
        end=disassembly.index('Method java/util/Iterator.remove:()V',start)+len('Method java/util/Iterator.remove:()V')
        strip=disassembly[start:end]
        for token in ('MethodNode.visibleAnnotations','Field DIST:Ljava/lang/String;','Method remove:(Ljava/util/List;Ljava/lang/String;)Z','Iterator.remove:()V'):
            assert token in strip,'Actual Forge cleaner does not corroborate expected side stripping: '+token
        excerpt='Actual fmlloader.jar RuntimeDistCleaner.class bytecode excerpt; not a game run.\n'+strip+'\n'
        (evidence/'server-target-cleaner.txt').write_text(excerpt)
        output=('PASS current source target contract: '+str(len(current['checks']))+' side/selector checks; client-only hook excluded from dedicated server.\n'
                'EXPECTED_REJECTION unchanged 9cbde185 source: common handleBlockChange require=1 has no dedicated-server target.\n'
                'BOUNDARY: JDK AST/actual upstream annotations + real Forge cleaner bytecode, no native Mixin application or server boot.\n')
        (evidence/'server-target.log').write_text(output)
        result={'status':'PASS','candidateSource':current,'oldCandidate':old['commit'],'expectedOldFailure':failure,
                'upstream':{k:reference[k] for k in ('repository','ref','path','sha')},
                'forgeLoaderSha256':digest(args.fml_loader.read_bytes()),'forgeLoaderPath':str(args.fml_loader),
                'cleanerExcerptSha256':digest(excerpt.encode()),'scope':'Source target/side contract; not native Mixin application or server boot',
                'harnessSha256':digest((HERE/'MixinTargetContract.java').read_bytes()),'scriptSha256':digest(Path(__file__).read_bytes())}
        (evidence/'server-target-result.json').write_text(json.dumps(result,indent=2)+'\n')
        print(output,end='')
if __name__=='__main__':main()
