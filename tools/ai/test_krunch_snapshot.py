"""Production redirect with a native-lifetime stand-in, plus beta.10 call-site contract.

Does not execute Krunch DLL or certify in-game physics. --vs-jar checks the actual dependency.
"""
import argparse
import json
import pathlib
import shutil
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/yourname/radaraddon/mixin/vs/MixinKrunchQueuedSnapshot.java'
HARNESS = r'''
import com.yourname.radaraddon.mixin.vs.MixinKrunchQueuedSnapshot;
import org.valkyrienskies.physics_api.*;
import org.valkyrienskies.physics_api.voxel.*;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class SnapshotProbe extends MixinKrunchQueuedSnapshot {
 static int passes;
 static void check(boolean b, String m) { if(!b) throw new AssertionError(m); passes++; System.out.println("PASS "+m); }
 static class Chunk implements VoxelChunk16 { int solid=7, liquid=3; }
 static class Shape implements VoxelShapeReference {
  Chunk source = new Chunk(); int copies; boolean deleted;
  public VoxelChunk16 copyVoxel16Chunk(int x,int y,int z) {
   if(deleted) throw new AssertionError("COPY AFTER NATIVE OWNER DELETE");
   if(x==99) return null;
   if(x!=1||y!=2||z!=3) throw new AssertionError("coordinate mismatch");
   copies++; Chunk result=new Chunk(); result.solid=source.solid; result.liquid=source.liquid; return result;
  }
  public UnsafeVoxelChunk16Reference getUnsafeVoxelChunk16Reference(int x,int y,int z) {
   return () -> copyVoxel16Chunk(x,y,z);
  }
 }
 static UnsafeVoxelChunk16Reference capture(Shape s,int x) throws Exception {
  Method m=MixinKrunchQueuedSnapshot.class.getDeclaredMethod("radar$captureBeforeQueue",VoxelShapeReference.class,int.class,int.class,int.class);
  m.setAccessible(true);return (UnsafeVoxelChunk16Reference)m.invoke(new SnapshotProbe(),s,x,2,3);
 }
 public static void main(String[] args) throws Exception {
  Shape s=new Shape(); UnsafeVoxelChunk16Reference ref=capture(s,1);
  s.deleted=true; s.source.solid=999; s.source.liquid=888;
  Chunk result=(Chunk)ref.copyVoxel16Chunk();
  check(result.solid==7&&result.liquid==3,"queued worker preserves solids/liquids after native shape delete and address reuse");
  check(s.copies==1,"one copy before enqueue, no second allocation on worker");
  boolean twice=false;try{ref.copyVoxel16Chunk();}catch(IllegalStateException e){twice=true;}
  check(twice,"duplicate consumption cannot share mutable chunk or invent empty geometry");
  Shape empty=new Shape();check(capture(empty,99)==null&&empty.copies==0,"missing chunk retains original null branch without snapshot allocation");
  Shape race=new Shape(); UnsafeVoxelChunk16Reference r=capture(race,1);
  AtomicInteger wins=new AtomicInteger(), rejects=new AtomicInteger();CountDownLatch start=new CountDownLatch(1);
  ExecutorService pool=Executors.newFixedThreadPool(8);
  for(int i=0;i<8;i++)pool.submit(()->{try{start.await();r.copyVoxel16Chunk();wins.incrementAndGet();}catch(IllegalStateException e){rejects.incrementAndGet();}catch(Exception e){throw new RuntimeException(e);}});
  start.countDown();pool.shutdown();check(pool.awaitTermination(3,TimeUnit.SECONDS)&&wins.get()==1&&rejects.get()==7,"concurrent attempts transfer ownership exactly once");
  check(race.copies==1,"rejected attempts do not allocate native chunks");
  System.out.println("snapshot assertions="+passes);
 }
}
'''

def run(source):
    files = {
        'org/spongepowered/asm/mixin/Mixin.java': 'package org.spongepowered.asm.mixin; public @interface Mixin {String[] targets();boolean remap() default true;}',
        'org/spongepowered/asm/mixin/injection/At.java': 'package org.spongepowered.asm.mixin.injection; public @interface At {String value();String target();}',
        'org/spongepowered/asm/mixin/injection/Redirect.java': 'package org.spongepowered.asm.mixin.injection; public @interface Redirect {String method();At at();int require();int allow();boolean remap();}',
        'org/valkyrienskies/physics_api/voxel/VoxelChunk16.java': 'package org.valkyrienskies.physics_api.voxel; public interface VoxelChunk16 {}',
        'org/valkyrienskies/physics_api/voxel/UnsafeVoxelChunk16Reference.java': 'package org.valkyrienskies.physics_api.voxel; public interface UnsafeVoxelChunk16Reference {VoxelChunk16 copyVoxel16Chunk();}',
        'org/valkyrienskies/physics_api/VoxelShapeReference.java': 'package org.valkyrienskies.physics_api; import org.valkyrienskies.physics_api.voxel.*; public interface VoxelShapeReference {VoxelChunk16 copyVoxel16Chunk(int x,int y,int z);UnsafeVoxelChunk16Reference getUnsafeVoxelChunk16Reference(int x,int y,int z);}',
        'com/yourname/radaraddon/mixin/vs/MixinKrunchQueuedSnapshot.java': source,
        'SnapshotProbe.java': HARNESS,
    }
    with tempfile.TemporaryDirectory() as d:
        paths = []
        for name, text in files.items():
            p = pathlib.Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
            paths.append(str(p))
        subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-d', d, *paths], check=True, capture_output=True)
        return subprocess.run([shutil.which('java'), '-cp', d, 'SnapshotProbe'], capture_output=True, text=True, timeout=10)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--vs-jar', type=pathlib.Path)
    args = parser.parse_args()
    source = SOURCE.read_text(encoding='utf-8')
    result = run(source)
    print(result.stdout, end='')
    assert result.returncode == 0, result.stderr
    # Restore the old delayed borrowed-pointer path in the actual handler, not in the fixture.
    start = source.index('        VoxelChunk16 snapshot =')
    mutant = source[:start] + '        return shape.getUnsafeVoxelChunk16Reference(x, y, z);\n    }\n}\n'
    failed = run(mutant)
    assert failed.returncode != 0 and 'COPY AFTER NATIVE OWNER DELETE' in failed.stderr, failed.stderr
    print('PASS old delayed-copy path fails: COPY AFTER NATIVE OWNER DELETE')
    mixins = json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))
    assert 'vs.MixinKrunchQueuedSnapshot' in mixins['mixins']
    if args.vs_jar:
        text = subprocess.run([shutil.which('javap'), '-p', '-c', '-classpath', str(args.vs_jar),
            'org.valkyrienskies.core.impl.shadow.Aq'], capture_output=True, text=True, check=True).stdout
        body = text.split('private final void b(org.valkyrienskies.core.impl.shadow.Aj);', 1)[1].split('\n  private ', 1)[0]
        assert body.count('InterfaceMethod org/valkyrienskies/physics_api/VoxelShapeReference.getUnsafeVoxelChunk16Reference:') == 4
        assert text.count('InterfaceMethod org/valkyrienskies/physics_api/voxel/UnsafeVoxelChunk16Reference.copyVoxel16Chunk:') == 2
        assert 'require = 4, allow = 4' in source
        print('PASS installed VS beta.10: four enqueue capture sites, two single-consumption worker functions')

if __name__ == '__main__':
    main()
