#!/usr/bin/env python3
"""Real Minecraft 1.20.1/Forge API compile; sibling project boundaries are declarations.

No gameplay is claimed by this check. Forge's real IForgeEntity interface and the
patched Entity's abstract-interface implementations are represented by native method
declarations, checked against Forge's Entity patch and genuine CapabilityProvider.
"""
from pathlib import Path
import hashlib, json, os, shutil, subprocess, zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
REF_COMMAND = ROOT / 'tools/ai/motor_artillery_20261213/api-evidence/api-command.json'
ASM = Path('/workspace/scratch/20230d39fc63/surface-mixin-deps')

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    prior = json.loads(REF_COMMAND.read_text())
    javac = Path(prior[0]); java = javac.with_name('java')
    deps = [Path(x) for x in prior[prior.index('-cp') + 1].split(os.pathsep)
            if not x.endswith('forge-entity-interface-only.jar')]
    client = next(x for x in deps if x.name == 'client-mojmap-1.20.1.jar')
    forge = next(x for x in deps if x.name == 'forge-universal.jar')
    entity_patch = json.loads((HERE/'reference/forge-entity-patch.json').read_text())
    raw_patch = entity_patch['content'].encode()
    if hashlib.sha1(('blob '+str(len(raw_patch))+'\0').encode()+raw_patch).hexdigest() != entity_patch['sha']:
        raise SystemExit('Official Forge Entity patch blob mismatch')
    asms = [ASM/'asm.jar', ASM/'asm-tree.jar']
    missing = [str(x) for x in [javac, java] + deps + asms if not x.is_file()]
    if missing:
        raise SystemExit('Real dependency unavailable: ' + ', '.join(missing))
    build = HERE/'build-api'
    if build.exists(): shutil.rmtree(build)
    build.mkdir(); (build/'classes').mkdir(); (build/'empty').mkdir()
    patch = build/'AddForgeEntityInterface.java'
    patch.write_text('''import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class AddForgeEntityInterface {
 public static void main(String[] a)throws Exception {
  try(JarFile in=new JarFile(a[0]); JarFile forge=new JarFile(a[2]); JarOutputStream out=new JarOutputStream(Files.newOutputStream(Path.of(a[1])))) {
   String name="net/minecraft/world/entity/Entity.class";
   ClassNode n=new ClassNode();new ClassReader(in.getInputStream(in.getJarEntry(name)).readAllBytes()).accept(n,0);
   String api="net/minecraftforge/common/extensions/IForgeEntity";
   if(n.interfaces.contains(api))throw new IllegalStateException("Already augmented");
   n.interfaces.add(api);if(n.signature!=null)n.signature+="L"+api+";";
   String patch=Files.readString(Path.of(a[3]));int count=0;
   ClassNode contract=new ClassNode();new ClassReader(forge.getInputStream(forge.getJarEntry(api+".class")).readAllBytes()).accept(contract,0);
   for(MethodNode m:contract.methods)if((m.access&Opcodes.ACC_ABSTRACT)!=0) {
    if(!patch.contains(m.name+"("))throw new IllegalStateException("Not present in official Entity patch: "+m.name);
    n.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,m.name,m.desc,m.signature,m.exceptions.toArray(new String[0])));count++;
   }
   ClassNode caps=new ClassNode();new ClassReader(forge.getInputStream(forge.getJarEntry("net/minecraftforge/common/capabilities/CapabilityProvider.class")).readAllBytes()).accept(caps,0);
   for(MethodNode m:caps.methods)if(m.name.equals("getCapability")) {
    n.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,m.name,m.desc,m.signature,m.exceptions.toArray(new String[0])));count++;
   }
   ClassWriter w=new ClassWriter(0);n.accept(w);
   JarEntry e=new JarEntry(name);e.setTime(0);out.putNextEntry(e);out.write(w.toByteArray());out.closeEntry();
   System.out.println(count);
  }
 }
}
''')
    asm_cp = os.pathsep.join(map(str,asms))
    subprocess.run([str(javac),'--release','17','-cp',asm_cp,'-d',str(build),str(patch)],check=True)
    patch_jar=build/'forge-entity-interface.jar'
    declarations_patch=build/'Entity.java.patch';declarations_patch.write_text(entity_patch['content'])
    patch_result=subprocess.run([str(java),'-cp',str(build)+os.pathsep+asm_cp,'AddForgeEntityInterface',str(client),str(patch_jar),str(forge),str(declarations_patch)],check=True,text=True,capture_output=True)
    method_declarations=int(patch_result.stdout.strip())
    declarations = {
      'RadarAddonMod': 'public final class RadarAddonMod { public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("grenade-api"); }',
      'campaign.soldier.SoldierBody': 'public interface SoldierBody { int side(); }',
      'campaign.soldier.SoldierMob': '''public abstract class SoldierMob extends net.minecraft.world.entity.PathfinderMob implements SoldierBody {
        public static final boolean DEBUG=false;
        protected SoldierMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> t, net.minecraft.world.level.Level l){super(t,l);}
        public abstract long stamp(); }''',
      'campaign.soldier.SoldierContent': '''public final class SoldierContent {
        public static net.minecraft.world.entity.EntityType<SoldierGrenadeEntity> GRENADE;
        public static net.minecraft.world.item.Item KIT_PROP; }''',
      'vs2.VS2ReflectionHelper': 'public final class VS2ReflectionHelper { public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return true;} }',
      'vs2.WorldShipRayClip': '''public final class WorldShipRayClip {
        public static WorldShipRayHit clip(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long s){return null;}
        public static WorldShipRayHit clipShips(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long s){return null;} }''',
    }
    generated=[]
    for name,body in declarations.items():
        package,simple=('com.yourname.radaraddon.'+name).rsplit('.',1)
        p=build/'boundaries'/Path(package.replace('.','/'))/(simple+'.java')
        p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+package+';\n'+body+'\n');generated.append(p)
    ann=build/'boundaries/javax/annotation/Nullable.java';ann.parent.mkdir(parents=True,exist_ok=True)
    ann.write_text('package javax.annotation; public @interface Nullable {}\n');generated.append(ann)
    references=[]
    for name in ['WorldShipRayHit.java','WorldShipRayKind.java']:
        value=json.loads((HERE/'reference'/(name+'.json')).read_text())
        raw=value['content'].encode(); blob=hashlib.sha1(('blob '+str(len(raw))+'\0').encode()+raw).hexdigest()
        if blob != value['sha']: raise SystemExit('Reference blob mismatch: '+name)
        p=build/'reference'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(raw);references.append(p)
    names=['SoldierGrenadeBallistics','SoldierGrenadeWorld','SoldierGrenadeEntity','SoldierGrenadeBlast','SoldierSide','SoldierWhere']
    sources=[BASE/'campaign/soldier'/(name+'.java') for name in names]
    before={str(p.relative_to(ROOT)):digest(p) for p in sources}
    cp=os.pathsep.join(map(str,[patch_jar]+deps))
    cmd=[str(javac),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-Xmaxerrs','200',
         '-sourcepath',str(build/'empty'),'-cp',cp,'-d',str(build/'classes')]+list(map(str,sources+references+generated))
    result=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    (evidence/'projectile-api.log').write_text(result.stdout)
    record={'scope':'Complete grenade production files against actual Minecraft 1.20.1 and Forge 47.2 API; project service declarations are non-executable boundaries.',
      'exitCode':result.returncode,'sources':before,'sourceUnchanged':all(digest(ROOT/p)==h for p,h in before.items()),
      'references':{p.name:digest(p) for p in references},
      'engineAugmentation':{'class':'net.minecraft.world.entity.Entity','addedInterface':'net.minecraftforge.common.extensions.IForgeEntity','methodBodiesAdded':0,'methodDeclarationsAdded':method_declarations,'declarationEvidence':'reference/forge-entity-patch.json plus actual CapabilityProvider.getCapability bytecode signature','originalJarSha256':digest(client),'patchJarSha256':digest(patch_jar)},
      'declarationBoundaries':list(declarations),
      'dependencies':[{'name':p.name,'path':str(p),'sha256':digest(p)} for p in deps+asms],
      'notValidated':['Live Level/entity simulation','VS helper implementation','Whole ForgeGradle compile/reobfJar/sealCores','Multiplayer, renderer visuals, game performance'],
      'jdk':str(javac.parent.parent)}
    (evidence/'projectile-api-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    (evidence/'projectile-api-command.json').write_text(json.dumps(cmd,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({'exitCode':result.returncode,'completeProductionFiles':len(sources),'sourceUnchanged':record['sourceUnchanged']}))
    if result.returncode:print(result.stdout)
    return result.returncode

if __name__=='__main__': raise SystemExit(main())
