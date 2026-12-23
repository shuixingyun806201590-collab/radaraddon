package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.DataOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

public class StateNamesCheck {
    static final Method REMOVE, FREEZE;
    static final Field INDEX, TABLE;
    static {
        try {
            Class<?> journal = CampaignRoadJournal.class;
            REMOVE = journal.getDeclaredMethod("removeRow", long.class);
            FREEZE = journal.getDeclaredMethod("snapshot", int.class);
            INDEX = journal.getDeclaredField("index");
            TABLE = INDEX.getType().getDeclaredField("table");
            REMOVE.setAccessible(true);
            FREEZE.setAccessible(true);
            INDEX.setAccessible(true);
            TABLE.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    private static long slots(CampaignRoadJournal j) throws Exception {
        long n = 0;
        for (int[] page : (int[][]) TABLE.get(INDEX.get(j))) {
            check(page.length <= 8192, "oversized slot page");
            n += page.length;
        }
        return n;
    }

    private final CampaignRoadJournal journal = new CampaignRoadJournal(1);
    private final Long2IntOpenHashMap map = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap prior = new Long2IntOpenHashMap();

    private void put(long key, int before, int after) {
        journal.prior.put(key, before);
        journal.placed.put(key, after);
        prior.put(key, before);
        map.put(key, after);
    }

    private void delete(long key) throws Exception {
        REMOVE.invoke(journal, key);
        prior.remove(key);
        map.remove(key);
        check(!journal.placed.containsKey(key) && journal.prior.get(key) == -1, "delete");
    }

    private void compare() {
        check(journal.size() == map.size(), "size");
        var rows = journal.placed.long2IntEntrySet().fastIterator();
        var keys = journal.prior.keySet().iterator();
        for (var e : map.long2IntEntrySet()) {
            long key = e.getLongKey();
            var actual = rows.next();
            check(keys.nextLong() == key && actual.getLongKey() == key, "fastutil iteration order");
            check(actual.getIntValue() == e.getIntValue(), "iterator value");
            check(journal.placed.get(key) == e.getIntValue() && journal.placed.containsKey(key), "placed");
            check(journal.prior.get(key) == prior.get(key), "prior");
        }
        check(!keys.hasNext() && !rows.hasNext(), "iterator exhaustion");
        check(Arrays.equals(journal.placed.keySet().toLongArray(), map.keySet().toLongArray()), "key array");
    }

    private void differential() throws Exception {
        // An intentional cluster straddles the last slot and slot zero.
        for (long k = 1; map.size() < 20; k++) {
            if (((int)HashCommon.mix(k) & 31) == 31) put(k, -7, (int)k);
        }
        for (long k : new long[]{Long.MIN_VALUE, -1, Long.MAX_VALUE, 0}) put(k, 987, -44);
        compare();
        try {
            journal.placed.keySet().remove(0L);
            throw new AssertionError("writable key view");
        } catch (UnsupportedOperationException expected) {}
        for (long k : map.keySet().toLongArray()) {
            delete(k);
            compare();
        }
        Random random = new Random(87);
        List<Long> keys = new ArrayList<>();
        for (int i = 0; i < 31111; i++) {
            long k = i == 2048 ? 0 : random.nextLong();
            keys.add(k);
            put(k, i - 1, i * 99);
            if (i % 911 == 0) compare();
        }
        long[][] frozen = (long[][])FREEZE.invoke(journal, journal.size());
        long[][] before = Arrays.stream(frozen).map(page -> page.clone()).toArray(long[][]::new);
        Collections.shuffle(keys, random);
        int done = 0;
        for (long k : keys) {
            put(k, -79, 153);
            delete(k);
            if (++done % 523 == 0) compare();
        }
        compare();
        check(slots(journal) == 32, "fastutil minimum after resize");
        check(Arrays.deepEquals(before, frozen), "pending writer sees immutable snapshot");
        System.out.println("PASS fastutil order, wraparound, dense swaps, zero, signed keys, resize and frozen pages");
    }

    static void persistence() throws Exception {
        Path f = Files.createTempFile("journal88", ".gz");
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(f)))) {
            out.writeInt(0x52445231);
            out.writeInt(1);
            out.writeInt(8201);
            for (int i = 0; i < 8201; i++) {
                out.writeLong(i % 4096 - 2L);
                out.writeInt(i);
                out.writeInt(i + 1);
            }
        }
        CampaignRoadJournal j = new CampaignRoadJournal(112);
        List<Integer> steps = new ArrayList<>();
        var loaded = j;
        j.read(f, true, batch -> {
            if (batch == 0) check(loaded.size() == 0, "before allocation");
            else check(loaded.size() == 4096, "after batch");
            steps.add(batch);
        });
        check(j.loaded && j.dirty && j.size() == 4096, "upgrade");
        check(steps.equals(List.of(0,4096,4096,9)), "checkpoint counts");
        check(j.prior.get(0) == 8194 && j.placed.get(0) == 8195, "last duplicate wins");
        check(slots(j) == HashCommon.arraySize(8201,.75f), "reservation");
        Files.delete(f);
        ServerLevel l = new ServerLevel();
        var dirt = Blocks.DIRT.defaultBlockState();
        var gravel = Blocks.GRAVEL.defaultBlockState();
        var log = Blocks.OAK_LOG.defaultBlockState();
        j = new CampaignRoadJournal(128);
        BlockPos a = new BlockPos(-1,55,-12), b = new BlockPos(2,64,3);
        j.note(a,dirt,log);
        j.note(a,log,gravel);
        j.note(b,dirt,gravel);
        l.world.put(a,gravel);
        l.world.put(b,log);
        l.loaded = false;
        check(j.undo(l,2)==0 && j.size()==2, "no force load during undo");
        l.loaded = true;
        check(j.undo(l,2)==2 && j.size()==0, "undo rows");
        check(l.getBlockState(a)==dirt && l.getBlockState(b)==log, "first state wins, preserve player edit");
        System.out.println("PASS V1 duplicate keys, phase callbacks, dirty flag and loaded-only undo");
    }

    static void capacities() throws Exception {
        long savings = 0;
        for (int n : new int[]{1_873_194,3_039_271}) {
            int capacity = HashCommon.arraySize(n,.75f);
            if ("1".equals(System.getenv("COMBAT88_LARGE"))) {
                CampaignRoadJournal j = new CampaignRoadJournal(1);
                for (int i = 0; i < n; i++) j.placed.put((long)i*0x9e3779b97f4a7c15L,i);
                check(j.size()==n && slots(j)==capacity, "large capacity");
                for (int i = 0; i < n; i++)
                    check(j.placed.get((long)i*0x9e3779b97f4a7c15L)==i, "large lookup");
            }
            savings += capacity * 8L;
            System.out.printf("rows=%d slots=%d former payload=%d MiB now=%d MiB%n", n, capacity,
                    (capacity*12L)>>20, (capacity*4L)>>20);
        }
        check(savings == (64L << 20), "index array savings");
    }

    public static void main(String[] args) throws Exception {
        new StateNamesCheck().differential();
        persistence();
        capacities();
    }
}
