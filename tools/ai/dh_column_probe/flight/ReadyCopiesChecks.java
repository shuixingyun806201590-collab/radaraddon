package com.yourname.radaraddon.dhground;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Controlled owner ticks and detached completions. No live world, disk world data or forced chunks. */
public final class ReadyCopiesChecks {
    private static Field field(String name) throws Exception {
        var field = DhGroundObjectStore.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static DhGroundObjectJob completed(DhGroundObjectEntry e) {
        var job = new DhGroundObjectJob(e, null);
        job.palette = List.of();
        job.buildFuture = CompletableFuture.completedFuture(new DhGroundObjectChunk(e.x, e.z, -64, 320, 0,
                new int[257], new short[0], new short[0], new int[0], new byte[0]));
        return job;
    }

    @SuppressWarnings("unchecked")
    private static void progress(Path tmp) throws Exception {
        var advance = DhGroundObjectStore.class.getDeclaredMethod("progress", long.class, long.class);
        advance.setAccessible(true);
        var store = new DhGroundObjectStore(tmp, 1, 1801, message -> {});
        try {
            Map<Long,DhGroundObjectEntry> entries = (Map<Long,DhGroundObjectEntry>)field("entries").get(store);
            for (int i=0; i<128; i++) store.request(i, 7, 1);
            var pending = (LinkedHashMap<Long,DhGroundObjectEntry>)field("pending").get(store);
            var ready = (DhGroundObjectReadyCopies)field("ready").get(store);
            assert pending.size()==128;
            store.prepared(-7,7,1);
            var a=ready.poll(pending,1);
            assert a.x==-7 && pending.size()==128;
            store.prepared(-8,7,1);
            var b=ready.poll(pending,1);
            assert b.x==-8 && entries.get(b.key)==b;
            var first = completed(a);
            var second = completed(b);
            var waiting = new CompletableFuture<DhGroundObjectChunk>();
            var result = first.buildFuture.get();
            first.buildFuture = waiting;
            field("job").set(store, first);
            field("staged").set(store, second);
            advance.invoke(store,2L,Long.MAX_VALUE);
            assert !store.current(a.x,a.z) && !store.current(b.x,b.z);
            store.dirty(b.x,b.z);
            waiting.complete(result);
            advance.invoke(store,3L,Long.MAX_VALUE);
            assert store.current(a.x,a.z) && !store.current(b.x,b.z) && store.drain(4).size()==1;
            assert field("job").get(store)==null && field("staged").get(store)==null;
            field("job").set(store, completed(b));
            var c=entries.get(DhGroundObjectChunk.key(4,7));
            var next=completed(c);
            next.buildFuture=null;
            next.palette=null;
            var palette=new CompletableFuture<List<net.minecraft.world.level.block.state.BlockState>>();
            next.paletteFuture=palette;
            field("staged").set(store,next);
            advance.invoke(store,4L,Long.MAX_VALUE);
            assert store.current(b.x,b.z) && field("job").get(store)==next;
            var tail=completed(a);
            var unfinished=new CompletableFuture<DhGroundObjectChunk>();
            tail.buildFuture=unfinished;
            field("staged").set(store,tail);
            store.close();
            assert palette.isCancelled() && unfinished.isCancelled();
        } finally { store.close(); }
    }

    private static int turns(int ordinary, boolean fast) {
        var pending=new LinkedHashMap<Long,DhGroundObjectEntry>();
        var lane=new DhGroundObjectReadyCopies();
        for(int i=0;i<ordinary+6;i++) {
            var e=new DhGroundObjectEntry(i,0);
            pending.put(e.key,e);
        }
        int done=0, normal=0;
        for (int turn=1;turn<=ordinary+6;turn++) {
            if(fast) for(var e:pending.values()) if(e.x>=ordinary) lane.offer(e,turn);
            var selected=lane.poll(pending,turn);
            assert selected!=null;
            lane.attempt(selected,turn);
            if(selected.x>=ordinary) done++; else normal++;
            if(fast && turn==4 && ordinary>0) assert normal>=1;
            if(done==6) return turn;
        }
        throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        for(int n:new int[]{0,8,32,122}) {
            int old=turns(n,false), next=turns(n,true);
            assert old==n+6 && next<=7;
            System.out.printf("ordinary=%d sixReady copy opportunities=%d -> %d%n",n,old,next);
        }
        var lane=new DhGroundObjectReadyCopies();
        var a=new DhGroundObjectEntry(1,1);
        var b=new DhGroundObjectEntry(2,2);
        var empty=new LinkedHashMap<Long,DhGroundObjectEntry>();
        lane.offer(a,1); lane.offer(a,1);
        assert lane.poll(empty,1)==a && lane.poll(empty,1)==null;
        lane.attempt(a,1);
        lane.offer(a,2); lane.offer(b,2);
        assert lane.poll(empty,2)==b && lane.poll(empty,3)==null;
        progress(Path.of(args[0]));
        System.out.println("PASS saturated requests, ordinary share, stale tickets, slow builds, edit invalidation and shutdown");
    }
}
