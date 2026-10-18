"""Execute actual close/bake mixin handlers; only annotation/native dependencies are stand-ins."""
import pathlib,tempfile,subprocess,shutil
ROOT=pathlib.Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
def main():
 files={
 'org/spongepowered/asm/mixin/Mixin.java':'package org.spongepowered.asm.mixin; public @interface Mixin { String[] targets(); boolean remap() default true; }',
 'org/spongepowered/asm/mixin/Shadow.java':'package org.spongepowered.asm.mixin; public @interface Shadow { boolean remap() default true; }',
 'org/spongepowered/asm/mixin/injection/At.java':'package org.spongepowered.asm.mixin.injection; public @interface At { String value(); String target() default ""; }',
 'org/spongepowered/asm/mixin/injection/Inject.java':'package org.spongepowered.asm.mixin.injection; public @interface Inject { String method(); At at(); boolean cancellable() default false; boolean remap() default true; }',
 'org/spongepowered/asm/mixin/injection/Redirect.java':'package org.spongepowered.asm.mixin.injection; public @interface Redirect { String method(); At at(); boolean remap() default true; }',
 'org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java':'package org.spongepowered.asm.mixin.injection.callback; public class CallbackInfo { public boolean cancelled; public void cancel(){cancelled=true;} }',
 'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java':'package org.spongepowered.asm.mixin.injection.callback; public class CallbackInfoReturnable<T> extends CallbackInfo { public T value; public void setReturnValue(T v){value=v;cancel();} }',
 'org/valkyrienskies/physics_api/VSByteBuffer.java':'package org.valkyrienskies.physics_api; public interface VSByteBuffer {}',
 'org/valkyrienskies/physics_api_krunch/voxel/KrunchLod1BlockRegistry.java':'package org.valkyrienskies.physics_api_krunch.voxel; public class KrunchLod1BlockRegistry {}',
 }
 files['com/yourname/radaraddon/vs2/KrunchVoxelLifetime.java']=(SRC/'vs2/KrunchVoxelLifetime.java').read_text(encoding='utf-8')
 mix=(SRC/'mixin/vs/MixinKrunchVoxelChunkCloseSafe.java').read_text(encoding='utf-8')
 mix=mix.replace('private static native void deleteChunk(long addr);','private static void deleteChunk(long addr) { ProbeNative.deletes.incrementAndGet(); }')
 mix=mix.replace('private void ensureNotDeleted() { throw new AssertionError(); }','private void ensureNotDeleted() { if (chunkAddress == 0) throw new IllegalStateException("deleted"); }')
 for name,args in [('applyDenseVoxelChunkUpdate','long a, long r, long b, int n'),('applySparseVoxelChunkUpdate','long a, long r, long b, int n'),('bakeVoxel16Chunk','long a, long r')]:
  mix=mix.replace('private static native void '+name+'('+args+');','private static void '+name+'('+args+') { if (ProbeNative.fail) throw new IllegalStateException("native fixture"); }')
 files['com/yourname/radaraddon/mixin/vs/MixinKrunchVoxelChunkCloseSafe.java']=mix
 files['com/yourname/radaraddon/mixin/vs/ProbeNative.java']='package com.yourname.radaraddon.mixin.vs; public class ProbeNative { public static final java.util.concurrent.atomic.AtomicInteger deletes=new java.util.concurrent.atomic.AtomicInteger(); public static boolean fail; }'
 files['CloseProbe.java']=r"""
import com.yourname.radaraddon.mixin.vs.*;
import com.yourname.radaraddon.vs2.KrunchVoxelLifetime;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.lang.reflect.*;
public class CloseProbe extends MixinKrunchVoxelChunkCloseSafe {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);System.out.println("PASS "+m);}
 static Method method(String n,Class<?>... types)throws Exception {Method m=MixinKrunchVoxelChunkCloseSafe.class.getDeclaredMethod(n,types);m.setAccessible(true);return m;}
 public static void main(String[] args)throws Exception {
  CloseProbe obj=new CloseProbe(); Field a=MixinKrunchVoxelChunkCloseSafe.class.getDeclaredField("chunkAddress");a.setAccessible(true);a.setLong(obj,77L);KrunchVoxelLifetime.claim(77);
  ProbeNative.fail=true;
  for(String name:new String[]{"radar$dense","radar$sparse","radar$bake"}) {
   Method m=name.equals("radar$bake")?method(name,long.class,long.class):method(name,long.class,long.class,long.class,int.class);
   boolean thrown=false;try {if(name.equals("radar$bake"))m.invoke(obj,77L,1L);else m.invoke(obj,77L,1L,1L,1);}catch(InvocationTargetException e){thrown=e.getCause() instanceof IllegalStateException;}
   check(thrown&&KrunchVoxelLifetime.inFlight(77)==0,name+" finally releases native exception");
  }
  KrunchVoxelLifetime.beginUse(77);Method close=method("radar$closeAfterUsers",CallbackInfo.class);
  CallbackInfo ci=new CallbackInfo();Thread t=new Thread(()->{try{close.invoke(obj,ci);}catch(Exception e){throw new RuntimeException(e);}});t.start();
  long deadline=System.nanoTime()+2_000_000_000L;while(!KrunchVoxelLifetime.isClosed(77)&&System.nanoTime()<deadline)Thread.yield();
  CallbackInfo duplicate=new CallbackInfo();close.invoke(obj,duplicate);
  Thread.sleep(1200);check(ProbeNative.deletes.get()==0&&duplicate.cancelled,"duplicate close cancels; held native user prevents delete past 1 second");
  KrunchVoxelLifetime.endUse(77);t.join(2000);
  check(!t.isAlive()&&ci.cancelled&&ProbeNative.deletes.get()==1&&a.getLong(obj)==0,"exactly one delete after drain and original close cancelled");
  CloseProbe moved=new CloseProbe();a.setLong(moved,88L);KrunchVoxelLifetime.claim(88);
  KrunchVoxelLifetime.beginUse(88);
  CallbackInfoReturnable<Long> transfer=new CallbackInfoReturnable<>();
  Method move=method("radar$transferOwnership",CallbackInfoReturnable.class);
  java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
  Thread mover=new Thread(()->{try{move.invoke(moved,transfer);}catch(Throwable e){failure.set(e);}});mover.start();
  deadline=System.nanoTime()+2_000_000_000L;while(!KrunchVoxelLifetime.isClosed(88)&&System.nanoTime()<deadline)Thread.yield();
  check(KrunchVoxelLifetime.isClosed(88)&&transfer.value==null,"ownership transfer blocks while native reader is active");
  close.invoke(moved,new CallbackInfo());
  check(ProbeNative.deletes.get()==1,"close cannot delete an address detached by transfer");
  KrunchVoxelLifetime.endUse(88);mover.join(2000);
  check(!mover.isAlive()&&failure.get()==null&&transfer.cancelled&&transfer.value==88L,"transfer returns original address after draining, without deleting it");
  check(!KrunchVoxelLifetime.beginUse(88),"native-owned page no longer has stale Java ownership claim");
  boolean repeat=false;try{move.invoke(moved,new CallbackInfoReturnable<Long>());}catch(InvocationTargetException e){repeat=e.getCause() instanceof IllegalStateException;}
  check(repeat,"second ownership transfer retains VS deleted-reference failure");
  KrunchVoxelLifetime.claim(88);check(KrunchVoxelLifetime.beginUse(88),"new allocation at same address is immediately usable");
  KrunchVoxelLifetime.endUse(88);KrunchVoxelLifetime.markClosingAndWait(88);KrunchVoxelLifetime.released(88);
 }
}
"""
 with tempfile.TemporaryDirectory() as d:
  paths=[]
  for name,text in files.items():
   p=pathlib.Path(d)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');paths.append(str(p))
  subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',d,*paths],check=True)
  subprocess.run([shutil.which('java'),'-cp',d,'CloseProbe'],check=True,timeout=15)
if __name__=='__main__':main()
