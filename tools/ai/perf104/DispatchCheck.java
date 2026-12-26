package com.yourname.radaraddon.network;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.Logger;

/** See DispatchCheck.py. This probe runs with a minimal classpath, including a client-free launch. */
public final class DispatchCheck {
    private static final String OWNER = DispatchCheck.class.getName();
    private static final GhostMineSyncPacket PACKET = new GhostMineSyncPacket(List.of());
    private static final AtomicInteger RACES = new AtomicInteger();
    public static volatile int delivered;
    public static int initialized;
    public static int selected;
    private static int attempts;

    public static void select(Object o) { selected = 1; }
    public static void select(String s) { selected = s == null ? 2 : 3; }
    public static int other(String s) { return selected = 4; }
    public static void array(String... items) { selected = items.length; }
    public static void primitive(long n) { selected = (int)n; }
    public static void Aa(Object o) { selected = 8; }
    public static void BB(Object o) { selected = 9; }
    public static void race(Object o) { RACES.incrementAndGet(); }
    public static void once(Object o) {
        if (++attempts == 1) throw new IllegalStateException("target failure");
    }
    public void instance(Object o) { throw new AssertionError(); }

    private static void packet() {
        NetworkEvent.Context ctx = new NetworkEvent.Context();
        GhostMineSyncPacket.handle(PACKET, () -> ctx);
        assert ctx.handled && ctx.pending != null && delivered == 0 && initialized == 0;
        ctx.pending.run();
    }

    private static void signatures() {
        SafeClientDispatch.run(OWNER, "select", Object.class, "s");
        assert selected == 1;
        SafeClientDispatch.run(OWNER, "select", String.class, null);
        assert selected == 2;
        SafeClientDispatch.run(new String(OWNER), new String("select"), String.class, "s");
        assert selected == 3;
        SafeClientDispatch.run("select", String.class, "s");
        assert selected == 10;
        SafeClientDispatch.run(OWNER, "other", String.class, "s");
        assert selected == 4;
        SafeClientDispatch.run(OWNER, "array", String[].class, new String[5]);
        assert selected == 5;
        SafeClientDispatch.run(OWNER, "primitive", long.class, 6);
        assert selected == 6;
        assert "Aa".hashCode() == "BB".hashCode();
        for (int i=0; i<100; i++) {
            SafeClientDispatch.run(OWNER, "Aa", Object.class, null);
            assert selected == 8;
            SafeClientDispatch.run(OWNER, "BB", Object.class, null);
            assert selected == 9;
        }
        assert Logger.errors == 0;
        SafeClientDispatch.run("missing.Owner", "absent", Object.class, null);
        SafeClientDispatch.run(OWNER, "absent", Object.class, null);
        SafeClientDispatch.run(OWNER, "instance", Object.class, null);
        SafeClientDispatch.run(OWNER, "select", String.class, 42);
        SafeClientDispatch.run(OWNER, "once", Object.class, null);
        SafeClientDispatch.run(OWNER, "once", Object.class, null);
        assert Logger.errors == 5 && attempts == 2;
        SafeClientDispatch.run(OWNER, "select", Object.class, null);
        assert selected == 1;
    }

    private static void concurrentCalls() throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(1);
        Thread[] threads = new Thread[4];
        for (int i=0; i<threads.length; i++) {
            threads[i] = new Thread(() -> {
                try { ready.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
                for (int j=0; j<5000; j++) SafeClientDispatch.run(OWNER, "race", Object.class, null);
            });
            threads[i].start();
        }
        ready.countDown();
        for (Thread thread : threads) thread.join();
        assert RACES.get() == 20000 && Logger.errors == 5;
    }

    private static void batch(int n) {
        for (int i=0; i<n; i++) SafeClientDispatch.run("ghostMines", GhostMineSyncPacket.class, PACKET);
    }

    private static void measure(String version) {
        ThreadMXBean bean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().getId();
        int n = 100000;
        long[] bytes = new long[5], nanos = new long[5];
        batch(n);
        for (int round=0; round<bytes.length; round++) {
            long previous = bean.getThreadAllocatedBytes(id);
            long start = System.nanoTime();
            batch(n);
            nanos[round] = System.nanoTime() - start;
            bytes[round] = bean.getThreadAllocatedBytes(id) - previous;
        }
        assert delivered == 1 + n * 6 && Logger.errors == 5;
        Arrays.sort(bytes);
        Arrays.sort(nanos);
        System.out.printf("%s median: %.1f ns/call, %d bytes/%d calls%n",
                version, (double)nanos[2]/n, bytes[2], n);
        if (version.equals("candidate")) assert bytes[2] == 0;
    }

    private static void bounded() throws Exception {
        var field = Class.forName(DispatchCheck.class.getPackageName()+".ClientDispatchTarget").getDeclaredField("CACHE");
        field.setAccessible(true);
        var slots = (AtomicReferenceArray<?>)field.get(null);
        assert slots.length() == 256;
        int before = count(slots);
        SafeClientDispatch.run(new String(OWNER), new String("select"), String.class, "x");
        assert count(slots) == before && selected == 3;
        for (int i=0; i<300; i++) {
            SafeClientDispatch.run("slot"+i, Object.class, null);
            assert selected == i;
        }
        assert count(slots) == slots.length();
        int previous = delivered;
        batch(2);
        assert delivered == previous+2 && Logger.errors == 5;
        System.out.println("PASS 256 bounded slots, 300 distinct hooks and overflow recovery");
    }

    private static int count(AtomicReferenceArray<?> slots) {
        int n = 0;
        for (int i=0; i<slots.length(); i++) if (slots.get(i)!=null) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        if ("server".equals(args[0])) {
            packet();
            SafeClientDispatch.run("missing.Owner", "absent", Object.class, null);
            assert initialized == 0 && delivered == 0 && Logger.errors == 0;
            System.out.println("PASS server without client classes");
            return;
        }
        FMLEnvironment.dist = Dist.CLIENT;
        packet();
        assert delivered == 1 && initialized == 1 && Logger.errors == 0;
        signatures();
        concurrentCalls();
        measure(args[0]);
        if ("candidate".equals(args[0])) bounded();
        System.out.println("PASS packet enqueue, overloads, collision, failures and 20000 concurrent calls");
    }
}
