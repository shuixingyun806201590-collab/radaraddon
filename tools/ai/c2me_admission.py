"""Isolated C2MEF 1.20.1 scheduler probe, no game or save access.
Usage: python tools/ai/c2me_admission.py <game mods/c2meF-...jar> <.minecraft/libraries>
Requires JDK 17+ and the pack's libraries. Only the designated test build is supported.
"""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile

SHA256 = "3e115bb8e36ff300a09beb7083f84c75f9c54c85303791f727bb456357dfca57"
STUBS = {
    "ModuleEntryPoint": "package com.ishland.c2me.base; public class ModuleEntryPoint { public static long globalExecutorParallelism=9L; }",
    "ChunkLevel": "package net.minecraft.server.level; public class ChunkLevel { public static int f_286967_=44; }",
    "ChunkPos": "package net.minecraft.world.level; public class ChunkPos { public ChunkPos(long p) { throw new AssertionError(); } }",
}
TEST = r"""
import com.ishland.c2me.base.common.GlobalExecutors;
import com.ishland.c2me.base.common.scheduler.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Probe {
    static final ExecutorService scheduler = GlobalExecutors.asyncScheduler;
    static void flush() throws Exception {
        // Drain enqueue() calls and then the resulting scheduleExecution() call.
        for (int n=0; n<2; n++) scheduler.submit(() -> {}).get(10, TimeUnit.SECONDS);
    }
    static void run(int async, boolean singlePosition) throws Exception {
        int limit = 2 * GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM;
        var manager = new SchedulingManager(scheduler, limit);
        var field = SchedulingManager.class.getDeclaredField("scheduledCount");
        field.setAccessible(true);
        AtomicInteger count = (AtomicInteger) field.get(manager);
        for (int i=0; i<async; i++) {
            new NeighborLockingTask<Integer>(manager, i, new long[]{i}, () -> false,
                () -> CompletableFuture.completedFuture(1), "async", true)
                .getFuture().get(10, TimeUnit.SECONDS);
        }
        flush();
        int before = count.get();
        var gate = new CompletableFuture<Integer>();
        var started = new AtomicInteger();
        var all = new CompletableFuture<?>[128];
        scheduler.submit(() -> {
            for (int i=0; i<all.length; i++) {
                long pos = singlePosition ? 1 : i+1;
                all[i] = new NeighborLockingTask<Integer>(manager, pos, new long[]{pos}, () -> false,
                    () -> { started.incrementAndGet(); return gate; }, "ordinary", false).getFuture();
            }
        }).get(10, TimeUnit.SECONDS);
        flush();
        int admitted = started.get();
        gate.complete(1);
        CompletableFuture.allOf(all).get(10, TimeUnit.SECONDS);
        flush();
        System.out.printf("async=%d samePos=%s limit=%d before=%d admitted=%d finished=%d after=%d%n",
            async,singlePosition,limit,before,admitted,started.get(),count.get());
        if (started.get()!=128 || (singlePosition && admitted!=1) || (async==0 && admitted!=limit))
            throw new AssertionError("control failed");
    }
    static void staleWhileWaiting() throws Exception {
        var manager = new SchedulingManager(scheduler, 18);
        var gate = new CompletableFuture<Integer>();
        var obsolete = new java.util.concurrent.atomic.AtomicBoolean();
        var reads = new AtomicInteger();
        var work = new AtomicInteger();
        var first = new NeighborLockingTask<Integer>(manager, 1, new long[]{1}, () -> false,
            () -> gate, "hold", false);
        var second = new NeighborLockingTask<Integer>(manager, 1, new long[]{1}, () -> {
            reads.incrementAndGet();
            return obsolete.get();
        }, () -> {
            work.incrementAndGet();
            return CompletableFuture.completedFuture(1);
        }, "waiting", false);
        flush();
        if (work.get()!=0) throw new AssertionError("lock failed");
        obsolete.set(true);
        gate.complete(1);
        CompletableFuture.allOf(first.getFuture(), second.getFuture()).get(10, TimeUnit.SECONDS);
        System.out.printf("obsolete while waiting: predicateReads=%d started=%d%n", reads.get(), work.get());
    }
    public static void main(String[] args) throws Exception {
        for (int n : new int[]{0, 1, 32, 128}) run(n, false);
        run(32, true);
        staleWhileWaiting();
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("libraries", type=Path)
    args = parser.parse_args()
    if hashlib.sha256(args.jar.read_bytes()).hexdigest() != SHA256:
        raise SystemExit("Unrecognized C2ME build. Recheck the API and stubs before testing.")
    libs = [args.libraries.resolve() / f"{path}/{ver}/{path.split('/')[-1]}-{ver}.jar"
            for path, ver in [("it/unimi/dsi/fastutil", "8.5.9"), ("com/google/guava/guava", "31.1-jre"),
                              ("org/slf4j/slf4j-api", "2.0.1")]]
    with tempfile.TemporaryDirectory(prefix="c2me-admission-") as folder:
        root = Path(folder)
        with zipfile.ZipFile(args.jar) as z:
            base, = [n for n in z.namelist() if n.startswith("META-INF/jarjar/c2meF-base-") and n.endswith(".jar")]
            (root / "base.jar").write_bytes(z.read(base))
        sources = []
        for name, code in {**STUBS, "Probe": TEST}.items():
            source = root / (name + ".java")
            source.write_text(code, encoding="utf-8")
            sources.append(source.name)
        cp = os.pathsep.join(map(str, [root, root / "base.jar", *libs]))
        subprocess.run(["javac", "-proc:none", "-d", ".", "-cp", cp, *sources], cwd=root, check=True)
        subprocess.run(["java", "-cp", cp, "Probe"], cwd=root, check=True, timeout=60)


if __name__ == "__main__":
    main()
