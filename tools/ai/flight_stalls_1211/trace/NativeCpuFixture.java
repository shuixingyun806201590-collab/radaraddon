import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;

/** Standalone collector fixture, never a game workload or performance acceptance test. */
public final class NativeCpuFixture {
    static volatile long sink;static volatile Object memory;
    public static void main(String[] args)throws Exception {
        int duration=Integer.parseInt(args[1]);CountDownLatch stop=new CountDownLatch(1),ready=new CountDownLatch(256);
        for(int i=0;i<256;i++) {
            Thread t=new Thread(()->{ready.countDown();try{stop.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}},"native-probe-parked-"+i);
            t.setDaemon(true);t.start();
        }
        ready.await();
        Thread busy=new Thread(()->{long x=1;while(stop.getCount()>0){for(int i=0;i<100000;i++)x=x*1664525+1013904223;sink=x;}},"native-probe-busy");busy.setDaemon(true);busy.start();
        Files.writeString(Path.of(args[0]),Long.toString(ProcessHandle.current().pid()));
        Thread.sleep(duration*1000L);stop.countDown();busy.join();
        System.out.println("fixture_exit sink="+sink);
    }
}
