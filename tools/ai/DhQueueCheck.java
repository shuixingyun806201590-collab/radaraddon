import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CPU-only replay of DH 2.4.5b queue + drain. No GL workload or FPS estimate. */
public class DhQueueCheck {
    static final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
    static final ThreadMXBean bean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
    static java.lang.invoke.MethodHandle hook;
    static int done;
    static final Runnable task = () -> done++;
    static void eager(Runnable r, StackTraceElement[] source) {
        try { r.run(); } catch (Exception ex) { throw new AssertionError(source[0].toString(), ex); }
    }
    static void submit(int depth, boolean lazy) throws Throwable {
        if (depth > 0) { submit(depth-1, lazy); return; }
        if (lazy) {
            CallbackInfo ci = new CallbackInfo("queueRunningOnRenderThread", true);
            hook.invokeExact(task, ci);
            if (!ci.isCancelled()) throw new AssertionError("duplicate enqueue");
        } else {
            var trace=Thread.currentThread().getStackTrace();
            Runnable r=task;
            queue.add(() -> eager(r,trace));
        }
    }
    static long[] run(int depth, boolean lazy, int count) throws Throwable {
        done=0;
        long tid=Thread.currentThread().getId();
        long startBytes=bean.getThreadAllocatedBytes(tid), start=System.nanoTime();
        for(int j=0;j<count;j+=64){
            for(int i=0;i<64;i++)submit(depth,lazy);
            for (Runnable r; (r=queue.poll())!=null;)r.run();
        }
        long elapsed=System.nanoTime()-start, bytes=bean.getThreadAllocatedBytes(tid)-startBytes;
        if(done!=count)throw new AssertionError(done);
        return new long[]{elapsed/count,bytes/count};
    }
    public static void main(String[] args) throws Throwable {
        Class<?> mix=Class.forName("com.yourname.radaraddon.mixin.dh.MixinDhLazyGlTask");
        var lookup=MethodHandles.privateLookupIn(mix,MethodHandles.lookup());
        lookup.findStaticSetter(mix,"RENDER_THREAD_RUNNABLE_QUEUE",ConcurrentLinkedQueue.class).invoke(queue);
        hook=lookup.findStatic(mix,"radaraddon$queue",MethodType.methodType(void.class,Runnable.class,CallbackInfo.class));
        for(int depth:new int[]{8,32,64}){
            long[][] ns=new long[2][7], bytes=new long[2][7];
            for(int i=-3;i<7;i++)for(int j=0;j<2;j++){
                int k=(i+j)&1;
                var result=run(depth,k==1,4096);
                if(i>=0){ns[k][i]=result[0];bytes[k][i]=result[1];}
            }
            for(int i=0;i<2;i++){Arrays.sort(ns[i]);Arrays.sort(bytes[i]);}
            System.out.printf("depth=%d eager/lazy ns %d/%d bytes %d/%d ratio %.2fx%n",depth,ns[0][3],ns[1][3],bytes[0][3],bytes[1][3],(double)ns[0][3]/ns[1][3]);
        }
    }
}
