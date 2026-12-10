package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

/** Independent production-budget probe. Existing GL/model/network fixture is the boundary. */
public final class AuthorityPressureCheck {
    private static final Class<?> C = DhGroundObjectClient.class, L = DhGroundObjectCoarse.class, R = RetirementV2Checks.class;
    private static Object fixture(String method, Class<?>[] types, Object... args) throws Exception {
        return LifecycleV2Checks.invoke(R, method, types, args);
    }
    private static <T> T get(Class<?> type, String field) throws Exception { return LifecycleV2Checks.get(type, field); }
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static DhGroundObjectChunk complex(int x, int z, long revision) {
        int[] offsets = new int[257], colors = new int[8192]; short[] bottom = new short[8192], top = new short[8192]; byte[] kinds = new byte[8192];
        for (int col = 0; col < 256; col++) {
            offsets[col] = col * 32;
            for (int j = 0; j < 32; j++) { int i = col * 32 + j; bottom[i] = (short)(-64 + j * 3); top[i] = (short)(bottom[i] + 1); colors[i] = 0x557733; kinds[i] = 1; }
        }
        offsets[256] = 8192;
        return new DhGroundObjectChunk(x, z, -64, 320, revision, offsets, bottom, top, colors, kinds);
    }
    private static void accept(DhGroundObjectChunk chunk) throws Exception {
        DhGroundObjectClient.accept("minecraft:overworld", 1, LifecycleV2Checks.token(), chunk);
    }
    private static void fine(long key) throws Exception {
        fixture("finishFine", new Class[]{DhGroundObjectBuilt.class}, fixture("buildFine", new Class[]{long.class}, key));
    }
    private static void coarse(long key) throws Exception {
        fixture("finishCoarse", new Class[]{DhGroundObjectBuilt.class}, fixture("buildCoarse", new Class[]{long.class}, key));
    }
    public static void main(String[] args) throws Exception {
        fixture("reset", new Class[]{});
        int filled = 0;
        outer: for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
            accept(complex(x, z, 1)); if (++filled == 451) break outer;
        }
        DhGroundObjectChunk old = LifecycleV2Checks.flat(64, 0, 19), newer = complex(64, 0, 20);
        long key = old.key(), group = DhGroundObjectChunk.key(16, 0), page = DhGroundObjectChunk.key(4, 0);
        accept(old); fine(group);
        Map<Long, DhGroundObjectChunk> cache = get(C, "CACHE"); Map<Long, DhGroundObjectLive> live = get(C, "LIVE"), parents = get(L, "LIVE");
        DhGroundObjectLive before = live.get(group);
        long accounted = get(C, "cpuBytes"), actual = cache.values().stream().mapToLong(DhGroundObjectChunk::estimatedBytes).sum();
        check(accounted == actual && actual <= DhGroundObjectClient.MAX_CPU_BYTES && actual - old.estimatedBytes() + newer.estimatedBytes() > DhGroundObjectClient.MAX_CPU_BYTES, "real production CPU budget is full enough to reject larger far update");
        check(cache.get(key) == old && before != null, "old source19 CPU and LIVE actually exist");
        System.out.println("BEFORE realBytes=" + actual + " chunks=" + cache.size() + " incomingExtra=" + (newer.estimatedBytes()-old.estimatedBytes()) + " max=" + DhGroundObjectClient.MAX_CPU_BYTES);
        accept(newer);
        check(DhGroundObjectCoarse.cached(64, 0).revision == 20, "coarse accepted actual new source20 first");
        check(cache.get(key) == old, "fine budget rejection retained old source19 snapshot");
        boolean dirtyBefore = ((Set<Long>)get(C, "DIRTY")).contains(group), waitingBefore = ((Set<Long>)get(C, "WAITING_ROOM")).contains(group);
        coarse(page);
        DhGroundObjectLive parent = parents.get(page);
        check(parent != null && parent.proof.replaces(before.proof, key), "new source20 parent genuinely uploaded and covers old19");
        boolean dirtyAfter = ((Set<Long>)get(C, "DIRTY")).contains(group), waitingAfter = ((Set<Long>)get(C, "WAITING_ROOM")).contains(group);
        int owners = LifecycleV2Checks.ownership(64, 0);
        System.out.println("AFTER fineCPU=" + cache.get(key).revision + " fineLIVEsame=" + (live.get(group) == before) + " coarseCPU=" + DhGroundObjectCoarse.cached(64, 0).revision + " parentReplacesFine=" + parent.proof.replaces(before.proof,key) + " fineReplacesParent=" + before.proof.replaces(parent.proof,key) + " owners=" + owners + " dirty=" + dirtyBefore + "->" + dirtyAfter + " waiting=" + waitingBefore + "->" + waitingAfter);
        check((owners & 4) == 0 || before.proof.replaces(parent.proof, key) || dirtyAfter || waitingAfter,
                "older retained fine may not mask newer committed authoritative parent indefinitely without pending replacement");
        DhGroundObjectClient.forget();
    }
}
