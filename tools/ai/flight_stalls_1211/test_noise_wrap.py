#!/usr/bin/env python3
"""Real NoiseChunk/production detached columns, with an explicit accessor-only ASM bridge."""
from pathlib import Path
import hashlib,json,os,re,tempfile,zipfile
from test_inside_reads import ROOT,SRC,PACK,run

BRIDGE=r'''
import java.nio.file.*;import java.util.*;import org.objectweb.asm.*;
public class NoiseAccessorBridge {
 public static void main(String[] a)throws Exception{
  byte[] original=Files.readAllBytes(Path.of(a[0]));ClassWriter out=new ClassWriter(0);
  new ClassReader(original).accept(new ClassVisitor(Opcodes.ASM9,out){
   public void visit(int v,int access,String name,String signature,String parent,String[] interfaces){var all=new ArrayList<>(Arrays.asList(interfaces));all.add("com/yourname/radaraddon/worldgen/continent/NoiseChunkWrappedAccess");super.visit(v,access,name,signature,parent,all.toArray(String[]::new));}
   public void visitEnd(){MethodVisitor m=super.visitMethod(Opcodes.ACC_PUBLIC,"radaraddon$wrapped","()Ljava/util/Map;",null,null);m.visitCode();m.visitVarInsn(Opcodes.ALOAD,0);m.visitFieldInsn(Opcodes.GETFIELD,"net/minecraft/world/level/levelgen/NoiseChunk","wrapped","Ljava/util/Map;");m.visitInsn(Opcodes.ARETURN);m.visitMaxs(1,1);m.visitEnd();super.visitEnd();}
  },0);
  Files.write(Path.of(a[1]),out.toByteArray());
 }
}
'''
ENTRY=r'''
package com.yourname.radaraddon.worldgen.continent;
import net.minecraft.world.level.levelgen.*;import net.minecraft.world.level.block.Blocks;
public class NoiseWrapEntry {
 public static NoiseChunk make(NoiseGeneratorSettings s,RandomState r,boolean after){var n=s.noiseSettings();Aquifer.FluidPicker f=(x,y,z)->new Aquifer.FluidStatus(s.seaLevel(),Blocks.WATER.defaultBlockState());return after?new ContinentNoiseChunk(16/n.getCellWidth(),r,0,0,n,s,f):new ContinentNoiseChunkBefore(16/n.getCellWidth(),r,0,0,n,s,f);}
 public static DensityFunction wrap(NoiseChunk n,DensityFunction f,boolean after){return after?((ContinentNoiseChunk)n).wrap(f):((ContinentNoiseChunkBefore)n).beforeWrap(f);}
}
'''
def method(text,start):return re.split(r'\n  (?=\S)',text[text.index(start):])[0]
def main():
    products=[SRC/'worldgen/continent/ContinentNoiseChunk.java',SRC/'worldgen/continent/NoiseChunkWrappedAccess.java',SRC/'worldgen/continent/ContinentNativeColumns.java',SRC/'mixin/MixinNoiseChunkWrapped.java']
    original=[p.read_text(encoding='utf-8') for p in products];hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    assert '@Accessor' not in original[1] and '@Mixin' not in original[1]
    access_name='com.yourname.radaraddon.worldgen.continent.NoiseChunkWrappedAccess'
    assert 'package com.yourname.radaraddon.worldgen.continent;' in original[1]
    assert 'import '+access_name+';' in original[3]
    assert not (SRC/'mixin/NoiseChunkWrappedAccess.java').exists()
    configs=[json.loads(p.read_text(encoding='utf-8')) for p in (ROOT/'src/main/resources').rglob('*mixin*.json')]
    packages=[c['package'] for c in configs if 'package' in c]
    assert packages,'No Mixin configurations checked'
    in_mixin_package=lambda name:any(name==p or name.startswith(p+'.') for p in packages)
    assert not in_mixin_package(access_name),'Ordinary accessor interface cannot live in any reserved Mixin package'
    assert in_mixin_package('com.yourname.radaraddon.mixin.NoiseChunkWrappedAccess'),'Old crashing placement must fail the boundary regression'
    print('PASS ordinary interface outside all '+str(len(packages))+' project Mixin packages; original crashing package rejected',flush=True)
    assert '@Shadow(aliases = "f_209161_", remap = false) @Final' in original[3] and 'private Map<DensityFunction, DensityFunction> wrapped;' in original[3]
    assert 'public Map<DensityFunction, DensityFunction> radaraddon$wrapped() { return wrapped; }' in original[3]
    mixins=json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins']
    assert mixins.count('MixinNoiseChunkWrapped')==1 and 'NoiseChunkWrappedAccess' not in mixins
    # Forge47.3's patch jar does not duplicate unchanged NoiseChunk; its installed SRG client supplies it.
    installed=str(PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar')+os.pathsep+str(PACK.parents[1]/'libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar')
    for jar in [installed,Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        bytecode=run(['javap','-p','-c','-v','-classpath',str(jar),'net.minecraft.world.level.levelgen.NoiseChunk']).stdout
        body=method(bytecode,'protected net.minecraft.world.level.levelgen.DensityFunction m_209213_(')
        assert body.count('Field f_209161_:Ljava/util/Map;')==1 and body.count('Map.computeIfAbsent:')==1
        assert body.index('invokedynamic')<body.index('Map.computeIfAbsent:')
        constructor=method(bytecode,'public net.minecraft.world.level.levelgen.NoiseChunk(int,')
        assert constructor.index('Field f_209161_:Ljava/util/Map;')<constructor.index('NoiseRouter.')
        assert 'REF_invokeVirtual net/minecraft/world/level/levelgen/NoiseChunk.m_209213_' in bytecode
    print('PASS two real Forge versions: private instance Map, wrap lambda before computeIfAbsent, initialized before constructor virtual wrap traversal',flush=True)
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='noise-wrap-review-') as td:
        folder=Path(td);classes=folder/'classes';classes.mkdir()
        bridge=folder/'NoiseAccessorBridge.java';bridge.write_text(BRIDGE,encoding='utf-8')
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(bridge)])
        mapped=next(Path(p) for p in cp.split(os.pathsep) if p.endswith('_mapped_official_1.20.1.jar') and 'forge-' in p)
        with zipfile.ZipFile(mapped) as z:data=z.read('net/minecraft/world/level/levelgen/NoiseChunk.class')
        source=folder/'NoiseChunk.original.class';source.write_bytes(data);target=classes/'net/minecraft/world/level/levelgen/NoiseChunk.class';target.parent.mkdir(parents=True)
        run(['java','-cp',str(classes)+os.pathsep+cp,'NoiseAccessorBridge',str(source),str(target)])
        old=original[0][:original[0].index('\t@Override')].replace('ContinentNoiseChunk','ContinentNoiseChunkBefore')+'\n public DensityFunction beforeWrap(DensityFunction f){return super.wrap(f);}\n}\n'
        before=folder/'ContinentNoiseChunkBefore.java';before.write_text(old,encoding='utf-8')
        oldcolumns=folder/'ContinentNativeColumnsBefore.java';oldcolumns.write_text(original[2].replace('ContinentNativeColumns','ContinentNativeColumnsBefore').replace('ContinentNoiseChunk','ContinentNoiseChunkBefore'),encoding='utf-8')
        entry=folder/'NoiseWrapEntry.java';entry.write_text(ENTRY,encoding='utf-8')
        sources=[*products,SRC/'worldgen/continent/ContinentNoStructures.java',before,oldcolumns,entry,Path(__file__).with_name('NoiseWrapReview.java'),ROOT/'tools/ai/islands_transition_review/PrivateTerrainFixture.java']
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(classes)+os.pathsep+cp,'-d',str(classes),*map(str,sources)])
        print(run(['java','-ea','-Xverify:all','-Xmx2g','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'NoiseWrapReview',str(ROOT/'src/main/resources/radaraddon_packs/continent_terrain')]).stdout,flush=True)
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products},'production changed during review'
    print('PASS complete production classes compiled; original production source hashes unchanged; standalone accessor bridge is not a live Mixin launch',flush=True)

if __name__=='__main__':main()
