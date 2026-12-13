#!/usr/bin/env python3
"""Real MC 1.20.1/Forge 47.2 type checks; Create/Flywheel/VS/sibling APIs are explicit non-executable declarations."""
from pathlib import Path
import argparse,hashlib,json,os,subprocess

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def call(cmd):
    result=subprocess.run(list(map(str,cmd)),text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if result.returncode:raise RuntimeError(result.stdout)
    return result.stdout
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--reference-command',type=Path,required=True)
    parser.add_argument('--asm-runtime',type=Path,required=True);args=parser.parse_args()
    prior=json.loads(args.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    jars=[Path(p) for p in prior[prior.index('-cp')+1].split(os.pathsep) if 'signatures-only' not in p and 'interface-only' not in p]
    engine=next(p for p in jars if p.name=='client-mojmap-1.20.1.jar');forge=next(p for p in jars if p.name=='forge-universal.jar')
    asms=[args.asm_runtime/'asm.jar',args.asm_runtime/'asm-tree.jar']
    build=HERE/'build/api';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    for sub in ('classes','empty','generator','facades'):(build/sub).mkdir(parents=True,exist_ok=True)
    patch=json.loads((evidence/'forge-render-patch.json').read_text());content=patch['content'].encode()
    assert hashlib.sha1(b'blob '+str(len(content)).encode()+b'\0'+content).hexdigest()==patch['sha']
    assert 'renderSingleBlock' in patch['content'] and 'ModelData modelData' in patch['content']
    call([javac,'--release','17','-proc:none','-cp',os.pathsep.join(map(str,asms)),'-d',build/'generator',HERE/'ForgeSignatures.java'])
    overlay=build/'forge-signatures-only.jar'
    call([java,'-cp',str(build/'generator')+os.pathsep+os.pathsep.join(map(str,asms)),'ForgeSignatures',engine,overlay,forge])
    facades={
    'com/simibubi/create/content/contraptions/Contraption.java':'''package com.simibubi.create.content.contraptions;
      public class Contraption {public boolean disassembled;public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> presentBlockEntities;
      public native java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> getBlocks();}''',
    'com/simibubi/create/content/contraptions/AbstractContraptionEntity.java':'''package com.simibubi.create.content.contraptions;
      public abstract class AbstractContraptionEntity extends net.minecraft.world.entity.Entity {public AbstractContraptionEntity(net.minecraft.world.entity.EntityType<?> t,net.minecraft.world.level.Level l){super(t,l);}
      public native Contraption getContraption();public native net.minecraft.world.phys.Vec3 toGlobalVector(net.minecraft.world.phys.Vec3 p,float partial);}''',
    'com/yourname/radaraddon/contraption/weapon/ContraptionWeapons.java':'''package com.yourname.radaraddon.contraption.weapon;
      public final class ContraptionWeapons {public static native void forget(com.simibubi.create.content.contraptions.AbstractContraptionEntity e);}''',
    'com/yourname/radaraddon/contraption/weapon/TaovCompanionPose.java':'''package com.yourname.radaraddon.contraption.weapon;
      public final class TaovCompanionPose {public static native boolean companion(com.simibubi.create.content.contraptions.AbstractContraptionEntity e);
      public static native boolean prepare(com.simibubi.create.content.contraptions.AbstractContraptionEntity e)throws ReflectiveOperationException;}''',
    'com/yourname/radaraddon/world/ExistingBlockEntities.java':'''package com.yourname.radaraddon.world;
      public final class ExistingBlockEntities {public static native net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p);}''',
    'com/yourname/radaraddon/world/LoadedBlocks.java':'''package com.yourname.radaraddon.world;
      public final class LoadedBlocks {public static native net.minecraft.world.level.chunk.LevelChunk chunk(net.minecraft.world.level.Level l,int x,int z);}''',
    'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;
      public final class VsPhysics {public static native boolean isLiveLevel(net.minecraft.world.level.Level l);
      public static native Object loadedShipById(net.minecraft.world.level.Level l,long id);public static native Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p);
      public static native long shipId(Object ship);public static native net.minecraft.world.level.Level shipLevel(net.minecraft.world.level.Level l,Object ship);
      public static native net.minecraft.world.phys.Vec3 pointToWorld(Object ship,net.minecraft.world.phys.Vec3 p,boolean client);
      public static native net.minecraft.world.phys.Vec3 pointVelocity(Object ship,net.minecraft.world.phys.Vec3 p);}'''}
    generated=[]
    for name,content in facades.items():
        p=build/'facades'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);generated.append(p)
    production=sorted((BASE/'ai/ground/debris').rglob('*.java'))+[BASE/'vehicle/wheel'/name for name in ['WheelDebrisGround.java','WheelLevelProbe.java','WheelHeightProbe.java']]
    before={str(p.relative_to(ROOT)):sha(p) for p in production}
    command=list(map(str,[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',os.pathsep.join(map(str,[overlay]+jars)),'-d',build/'classes']+production+generated))
    result=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'api-command.json').write_text(json.dumps(command,indent=2)+'\n');(evidence/'api-javac.log').write_text(result.stdout)
    record={'scope':__doc__,'compileExitCode':result.returncode,'production':before,'sourceUnchanged':all(sha(ROOT/p)==h for p,h in before.items()),
      'signatureOnlyForgeOverlay':sha(overlay),'overlayGenerator':sha(HERE/'ForgeSignatures.java'),'verifiedRendererPatch':patch['sha'],
      'externalBoundaryDeclarations':{name:sha(build/'facades'/name) for name in facades},
      'notValidated':['Actual Create/CBC/TAOV/Flywheel/Copycats/VS binaries and runtime mixins','Visual rendering on a native client','Full ForgeGradle build, reobfuscation, packaged game']}
    (evidence/'api-result.json').write_text(json.dumps(record,indent=2)+'\n');print(json.dumps({k:record[k] for k in ['compileExitCode','sourceUnchanged']}));print(result.stdout)
    raise SystemExit(result.returncode)
if __name__=='__main__':main()
