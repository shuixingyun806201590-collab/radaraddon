#!/usr/bin/env python3
"""Road journal save, retry, coalescing and page isolation. JDK + VILLAGE_TEST_CLASSPATH (fastutil)."""
import sys
import test_campaign_state_names as names


JAVA = r'''package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.concurrent.*;

public class StateNamesCheck {
    static final BlockState dirt = Blocks.DIRT.defaultBlockState(), gravel = Blocks.GRAVEL.defaultBlockState(),
            log = Blocks.OAK_LOG.defaultBlockState();
    static final int D = Block.getId(dirt), G = Block.getId(gravel), L = Block.getId(log);
    static BlockPos pos(int i) { return new BlockPos(i, i % 180, -i * 13); }
    static long key(int i) { return pos(i).asLong(); }
    static void check(boolean ok, String s) { if (!ok) throw new AssertionError(s); }

    // Hold the real worker until the server has changed the live journal.
    static CountDownLatch gate(Path root) throws Exception {
        var reached = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        CampaignFileWriter.write(root.resolve("gate"), raw -> {
            reached.countDown();
            try {
                if (!release.await(30, TimeUnit.SECONDS)) throw new IOException("worker timeout");
            } catch (InterruptedException e) { throw new IOException(e); }
        }, null);
        check(reached.await(5, TimeUnit.SECONDS), "worker did not start");
        return release;
    }
    static CampaignRoadJournal reload(ServerLevel l) {
        check(CampaignFileWriter.flush(), "flush");
        var copy = new CampaignRoadJournal(22);
        copy.read(copy.file(l.getServer()), true);
        int count = 0;
        for (var e : copy.placed.long2IntEntrySet()) {
            check(copy.placed.get(e.getLongKey()) == e.getIntValue(), "cursor");
            count++;
        }
        check(count == copy.size() && count == copy.prior.keySet().size(), "row count");
        return copy;
    }
    static void checkRow(CampaignRoadJournal j, int i, int from, int to) {
        check(j.prior.get(key(i)) == from && j.placed.get(key(i)) == to, "state at " + i);
    }
    static void verify(ServerLevel l, Path root) throws Exception {
        var j = new CampaignRoadJournal(22);
        for (int i = 0; i <= 4096; i++) j.note(pos(i), dirt, gravel);
        var release = gate(root);
        try {
            j.save(l.getServer());
            j.note(pos(0), gravel, log);
            j.placed.put(key(2048), L);
            j.restore(l, key(2));       // swap the last row, drop its old page
            j.restore(l, key(4094));    // swap within a page
            check(j.size() == 4095, "restore");
            j.note(pos(-2), log, dirt);
            j.note(pos(-1), gravel, dirt);
        } finally { release.countDown(); }
        var old = reload(l);
        check(old.size() == 4097, "frozen size");
        for (int i = 0; i <= 4096; i++) checkRow(old, i, D, G);
        check(j.dirty, "next save remains due");
        release = gate(root);
        try {
            j.save(l.getServer());
            j.note(pos(2), log, dirt);
            j.save(l.getServer());
            j.note(pos(2), dirt, gravel);
        } finally { release.countDown(); }
        var newer = reload(l);
        check(newer.size() == 4098 && !newer.placed.containsKey(key(4094)), "newer snapshot");
        for (int i = 0; i <= 4096; i++) {
            if (i != 2 && i != 4094) checkRow(newer, i, D, i == 0 || i == 2048 ? L : G);
        }
        checkRow(newer, 2, L, D);
        checkRow(newer, -2, L, D);
        checkRow(newer, -1, G, D);
        System.out.println("PASS frozen pages, overwrite, swap-delete, regrow, coalescing and cursor");
        // Force a write failure at the same path without touching the previous journal.
        Path file = j.file(l.getServer());
        Path temp = Files.createDirectory(file.resolveSibling(file.getFileName() + ".tmp"));
        Files.createFile(temp.resolve("occupied"));
        j.save(l.getServer());
        check(CampaignFileWriter.flush() && !j.persisted(), "failed write must be retried");
        checkRow(reload(l), 2, L, D);
        Files.delete(temp.resolve("occupied"));
        Files.delete(temp);
        j.save(l.getServer());
        checkRow(reload(l), 2, L, G);
        check(j.persisted(), "retry");
        while (j.size() > 0) check(j.undo(l, 4096) > 0, "undo");
        j.save(l.getServer());
        check(CampaignFileWriter.flush() && !Files.exists(file) && j.persisted(), "delete");
        System.out.println("PASS failed write preserves old file, retry, undo and delete");
    }

    // Time only the server-thread snapshot, not compression or disk I/O.
    static volatile Object keep;
    static void baseline(Long2IntOpenHashMap prior, Long2IntOpenHashMap placed) {
        int n = placed.size(), i = 0;
        long[] keys = new long[n];
        int[] before = new int[n], after = new int[n];
        var it = placed.long2IntEntrySet().fastIterator();
        while (it.hasNext()) {
            var e = it.next();
            keys[i] = e.getLongKey();
            before[i] = prior.get(keys[i]);
            after[i++] = e.getIntValue();
        }
        keep = new Object[]{keys, before, after};
    }
    static void bench() throws Exception {
        final int n = 1_000_000;
        var j = new CampaignRoadJournal(23);
        var prior = new Long2IntOpenHashMap(n);
        var placed = new Long2IntOpenHashMap(n);
        for (int i = 0; i < n; i++) {
            j.note(pos(i), dirt, gravel);
            prior.put(key(i), D);
            placed.put(key(i), G);
        }
        check(j.size() == n && placed.size() == n, "unique keys");
        var snap = CampaignRoadJournal.class.getDeclaredMethod("snapshot", int.class);
        snap.setAccessible(true);
        long[] old = new long[7], cur = new long[7];
        int pages = 0;
        for (int round = -3; round < old.length; round++) {
            long begin = System.nanoTime();
            baseline(prior, placed);
            long mid = System.nanoTime();
            long[][] refs = (long[][])snap.invoke(j, n);
            long end = System.nanoTime();
            pages = refs.length;
            keep = refs;
            if (round >= 0) { old[round] = mid - begin; cur[round] = end - mid; }
        }
        Arrays.sort(old);
        Arrays.sort(cur);
        check(pages == 489, "page count");
        System.out.printf("PASS snapshot only, rows=%d, baselineBytes=%d, pageReferences=%d, medianNs=%d -> %d%n",
                n, n * 16, pages, old[3], cur[3]);
    }
    public static void main(String[] args) throws Exception {
        MinecraftServer.root = Files.createTempDirectory("road-snapshot");
        verify(new ServerLevel(), MinecraftServer.root);
        bench();
    }
}
'''


if __name__ == '__main__':
    result = names.run(harness=JAVA)
    if result is not None:
        print(result.stdout, end='')
        print(result.stderr, file=sys.stderr, end='')
        sys.exit(result.returncode)
