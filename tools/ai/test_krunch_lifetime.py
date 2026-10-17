"""Actual ownership class, deterministic old timeout counterexample and concurrent lease accounting."""
import pathlib, tempfile, subprocess, sys, shutil
ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/yourname/radaraddon/vs2/KrunchVoxelLifetime.java'
HARNESS = r"""
import com.yourname.radaraddon.vs2.KrunchVoxelLifetime;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class KrunchLifetimeHarness {
 static void check(boolean b, String m) { if (!b) throw new AssertionError(m); System.out.println("PASS " + m); }
 public static void main(String[] args) throws Exception {
  long a=123;
  check(!KrunchVoxelLifetime.beginUse(0) && !KrunchVoxelLifetime.beginUse(a), "unowned and zero rejected");
  KrunchVoxelLifetime.claim(a);
  check(KrunchVoxelLifetime.beginUse(a), "claimed address accepted");
  AtomicBoolean closed=new AtomicBoolean(), interrupted=new AtomicBoolean();
  Thread closer = new Thread(() -> { KrunchVoxelLifetime.markClosingAndWait(a); interrupted.set(Thread.currentThread().isInterrupted()); closed.set(true); });
  closer.setDaemon(true); closer.start();
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
  while (!KrunchVoxelLifetime.isClosed(a) && System.nanoTime()<deadline) Thread.yield();
  check(KrunchVoxelLifetime.isClosed(a), "close entered");
  closer.interrupt(); Thread.sleep(1250);
  check(!closed.get() && KrunchVoxelLifetime.inFlight(a)==1, "native page NOT freed after one second or interruption with live reader");
  check(!KrunchVoxelLifetime.beginUse(a), "closing rejects new readers");
  KrunchVoxelLifetime.endUse(a); closer.join(2000);
  check(closed.get() && interrupted.get(), "drain wakes close and restores interrupt");
  KrunchVoxelLifetime.released(a); KrunchVoxelLifetime.claim(a);
  check(KrunchVoxelLifetime.beginUse(a), "allocator reuse immediately accepted");
  KrunchVoxelLifetime.endUse(a);
  ExecutorService pool=Executors.newFixedThreadPool(8);
  AtomicInteger failures=new AtomicInteger(); CountDownLatch start=new CountDownLatch(1);
  for(int t=0;t<8;t++) pool.submit(() -> { try { start.await(); for(int j=0;j<10000;j++) {
   if(!KrunchVoxelLifetime.beginUse(a)) failures.incrementAndGet();
   if(KrunchVoxelLifetime.inFlight(a)<1) failures.incrementAndGet();
   KrunchVoxelLifetime.endUse(a);
  }} catch(Exception e) { failures.incrementAndGet(); } });
  start.countDown(); pool.shutdown(); check(pool.awaitTermination(10,TimeUnit.SECONDS), "concurrent workers finish");
  check(failures.get()==0 && KrunchVoxelLifetime.inFlight()==0, "80000 overlapping leases never lose active counter");
  KrunchVoxelLifetime.markClosingAndWait(a); KrunchVoxelLifetime.released(a);
  check(!KrunchVoxelLifetime.beginUse(a), "released ownership stays unavailable until new constructor");
 }
}
"""
def run(source):
 with tempfile.TemporaryDirectory() as d:
  p=pathlib.Path(d); s=p/'KrunchVoxelLifetime.java'; s.write_text(source,encoding='utf-8')
  h=p/'KrunchLifetimeHarness.java'; h.write_text(HARNESS,encoding='utf-8')
  subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',d,str(s),str(h)],check=True,capture_output=True)
  return subprocess.run([shutil.which('java'),'-cp',d,'KrunchLifetimeHarness'],capture_output=True,text=True,timeout=20)
if __name__=='__main__':
 r=run(SOURCE.read_text(encoding='utf-8')); print(r.stdout); print(r.stderr); assert r.returncode==0
 old=subprocess.run(['git','show','33cfd845:src/main/java/com/yourname/radaraddon/vs2/KrunchVoxelLifetime.java'],cwd=ROOT,capture_output=True,text=True,encoding='utf-8',check=True).stdout
 r=run(old); assert r.returncode!=0 and 'NOT freed after one second' in r.stderr
 print('PASS old code fails the held-reader timeout regression')
