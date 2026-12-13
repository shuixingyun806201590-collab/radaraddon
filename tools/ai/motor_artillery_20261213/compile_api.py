#!/usr/bin/env python3
"""Focused real Minecraft/Forge API compilation, with explicit project/CBC boundaries.

This is not ForgeGradle, edited CBC implementation validation, packaging, or a game test.
The vanilla Minecraft Entity bytecode is given Forge's genuine IForgeEntity interface
for signature resolution. Projectile constructor visibility follows the real Forge access transformer. Two native-only
Explosion method declarations follow the official 1.20.1 patch. No engine method implementation is generated.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import zipfile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'


def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def method(source,declaration):
    start=source.index(declaration); begin=source.index('{',start); depth=1;end=begin+1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    return source[start:end]


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--reference-command',type=Path,required=True,
                        help='Prior actual API command JSON supplies real JDK and dependency classpath')
    parser.add_argument('--asm-runtime',type=Path,required=True,
                        help='Directory containing actual asm.jar and asm-tree.jar')
    args=parser.parse_args()
    prior=json.loads(args.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    cp=prior[prior.index('-cp')+1];jars=[Path(x) for x in cp.split(os.pathsep)]
    asms=[args.asm_runtime/'asm.jar',args.asm_runtime/'asm-tree.jar']
    if not javac.is_file() or any(not x.is_file() for x in jars+asms):
        raise SystemExit('Actual dependency unavailable; no engine API substitute compilation')
    build=HERE/'build-api'; evidence=HERE/'api-evidence';evidence.mkdir(exist_ok=True)
    if build.exists():shutil.rmtree(build)
    build.mkdir();empty=build/'empty';empty.mkdir();classes=build/'classes';classes.mkdir()
    client=next(x for x in jars if x.name=='client-mojmap-1.20.1.jar')
    forge=next(x for x in jars if x.name=='forge-universal.jar')
    with zipfile.ZipFile(forge) as archive:
        transformer=archive.read('META-INF/accesstransformer.cfg').decode()
    constructor_rule='protected net.minecraft.world.entity.projectile.Projectile <init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V'
    if constructor_rule not in transformer:
        raise SystemExit('Actual Forge Projectile access rule absent; do not invent API visibility')
    explosion_source=json.loads((evidence/'forge-explosion-source.json').read_text())
    source_bytes=explosion_source['content'].encode()
    if hashlib.sha1(('blob '+str(len(source_bytes))+'\0').encode()+source_bytes).hexdigest()!=explosion_source['sha']:
        raise SystemExit('Stored official Forge patch blob hash mismatch')
    for signature in ('public Vec3 getPosition()', 'public Entity getExploder()'):
        if signature not in explosion_source['content']:
            raise SystemExit('Official Forge Explosion signature missing: '+signature)
    patch_java=build/'ForgeEntityInterface.java'
    patch_java.write_text('''import java.nio.file.*;import java.util.jar.*;import java.io.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class ForgeEntityInterface {
 public static void main(String[] args)throws Exception {
  try(JarFile jar=new JarFile(args[0]);JarOutputStream out=new JarOutputStream(Files.newOutputStream(Path.of(args[1])))){
   String[] names={"net/minecraft/world/entity/Entity.class","net/minecraft/world/entity/projectile/Projectile.class","net/minecraft/world/level/Explosion.class"};
   for(String name:names){
    byte[] original=jar.getInputStream(jar.getJarEntry(name)).readAllBytes();
    ClassNode node=new ClassNode();new ClassReader(original).accept(node,0);
    if(name.endsWith("/Entity.class")){
     String api="net/minecraftforge/common/extensions/IForgeEntity";
     if(node.interfaces.contains(api))throw new IllegalStateException("Interface already present");
     node.interfaces.add(api);if(node.signature!=null)node.signature+="L"+api+";";
    }else if(name.endsWith("/Projectile.class")){
     for(MethodNode method:node.methods)if(method.name.equals("<init>")&&method.desc.equals("(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V"))method.access=(method.access&~(Opcodes.ACC_PRIVATE|Opcodes.ACC_PUBLIC))|Opcodes.ACC_PROTECTED;
    }else{
     node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,"getPosition","()Lnet/minecraft/world/phys/Vec3;",null,null));
     node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,"getExploder","()Lnet/minecraft/world/entity/Entity;",null,null));
    }
    ClassWriter writer=new ClassWriter(0);node.accept(writer);
    JarEntry entry=new JarEntry(name);entry.setTime(0L);out.putNextEntry(entry);out.write(writer.toByteArray());out.closeEntry();
   }
  }
 }
}\n''')
    asm_cp=os.pathsep.join(map(str,asms));patch_classes=build/'patch-classes';patch_classes.mkdir()
    subprocess.run([str(javac),'--release','17','-proc:none','-cp',asm_cp,'-d',str(patch_classes),str(patch_java)],check=True,capture_output=True,text=True)
    patch_jar=build/'forge-entity-interface-only.jar'
    subprocess.run([str(java),'-cp',os.pathsep.join([str(patch_classes),asm_cp]),'ForgeEntityInterface',str(client),str(patch_jar)],check=True,capture_output=True,text=True)
    spec=importlib.util.spec_from_file_location('api_facades',HERE/'api_facades.py');facades=importlib.util.module_from_spec(spec);spec.loader.exec_module(facades)
    fixture_root=build/'facades';fixture_root.mkdir()
    generated,extracted=facades.write(fixture_root,BASE,method)
    annotation=fixture_root/'javax/annotation/Nullable.java';annotation.parent.mkdir(parents=True,exist_ok=True)
    annotation.write_text('package javax.annotation; @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS) @java.lang.annotation.Target({java.lang.annotation.ElementType.METHOD,java.lang.annotation.ElementType.PARAMETER,java.lang.annotation.ElementType.FIELD,java.lang.annotation.ElementType.TYPE_USE}) public @interface Nullable {}\n')
    generated.append(annotation)
    paths=['campaign/soldier/MotorArtillery.java','campaign/soldier/MotorArtilleryData.java',
           'campaign/soldier/MotorArtilleryMission.java','campaign/soldier/MotorArtilleryRound.java',
           'campaign/soldier/SoldierSquad.java','campaign/soldier/SiegeGroup.java','campaign/soldier/SoldierGroup.java',
           'campaign/soldier/MotorSquad.java','campaign/soldier/SoldierKind.java',
           'radionet/MiluStrikeOps.java','radionet/MiluStrikeCannon.java','radionet/MiluStrikeJob.java',
           'radionet/MiluStrikeAmmo.java','radionet/MiluStrikeCatalog.java','radionet/MiluStrikeVolleyAudio.java',
           'radionet/RadioServerConfig.java','ai/ground/ChunkLineLoaded.java']
    production=[BASE/p for p in paths]
    before={str(p.relative_to(ROOT)):sha(p) for p in production+[BASE/'campaign/soldier/SiegeInfantry.java']}
    command=[str(javac),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-Xmaxerrs','300',
             '-sourcepath',str(empty),'-cp',os.pathsep.join([str(patch_jar),cp]),'-d',str(classes)]+list(map(str,production+generated))
    result=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    log=evidence/'api-javac.log';log.write_text(result.stdout)
    unchanged=all(sha(ROOT/p)==h for p,h in before.items())
    record={'scope':'Actual Minecraft 1.20.1 and Forge 47.2 APIs with documented signature-only Forge augmentations; project/CBC signatures are declarations, not implementations',
            'compileExitCode':result.returncode,'completeProductionFileCount':len(production),
            'completeProductionSources':{str(p.relative_to(ROOT)):before[str(p.relative_to(ROOT))] for p in production},
            'extractedProductionMethods':{d:{'source':'src/main/java/com/yourname/radaraddon/campaign/soldier/SiegeInfantry.java','sha256':hashlib.sha256(m.encode()).hexdigest()} for d,m in extracted},
            'sourceUnchangedDuringVerification':unchanged,
            'signatureFacades':{str(p.relative_to(fixture_root)):sha(p) for p in generated},
            'engineSignatureAugmentation':{'class':'net.minecraft.world.entity.Entity','addedInterface':'net.minecraftforge.common.extensions.IForgeEntity',
              'methodBodiesAdded':0,'methodDeclarationsAdded':2,'otherChanges':['Projectile constructor access protected, exact actual Forge accesstransformer.cfg entry','Explosion.getPosition/getExploder native declarations from official Forge 1.20.1 patch; no bodies'], 'explosionPatchSource':'api-evidence/forge-explosion-source.json','originalJarSha256':sha(client),'patchedJarSha256':sha(patch_jar),
              'patchScriptSha256':sha(patch_java),'purpose':'Resolve documented Forge signatures; not executable Forge packaging','projectileAccessRule':constructor_rule,'actualForgeAccessTransformerSha256':hashlib.sha256(transformer.encode()).hexdigest()},
            'dependencies':[{'name':p.name,'path':str(p),'sha256':sha(p)} for p in jars+asms],
            'jdk':str(javac.parent.parent),'logSha256':sha(log),
            'notValidated':['Full SiegeInfantry class outside the three exact changed methods','Implementation of sibling project service boundaries','edited CBC 5.8.3 runtime/API implementation','ForgeGradle reobfJar/sealCores','Native gameplay, saved-world I/O, FPS, client/server integration']}
    (evidence/'api-command.json').write_text(json.dumps(command,ensure_ascii=False,indent=2)+'\n')
    (evidence/'api-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({k:record[k] for k in ('compileExitCode','completeProductionFileCount','sourceUnchangedDuringVerification')},ensure_ascii=False))
    if result.returncode:print(result.stdout[:24000])
    raise SystemExit(0 if result.returncode==0 and unchanged else 1)

if __name__=='__main__':main()
