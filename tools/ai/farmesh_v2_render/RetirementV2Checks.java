package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** R1: actual production build/upload/coverage state machines, with a counted, fault-injecting GL boundary. */
@SuppressWarnings("unchecked")
public final class RetirementV2Checks {
    private static final Class<?> C = DhGroundObjectClient.class, L = DhGroundObjectCoarse.class;
    private static int checks;
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    private static <T> T get(Class<?> type, String name) throws Exception { return LifecycleV2Checks.get(type, name); }
    private static void set(Class<?> type, String name, Object value) throws Exception { LifecycleV2Checks.set(type, name, value); }
    private static Object call(Class<?> type, String name, Class<?>[] types, Object... values) throws Exception {
        return LifecycleV2Checks.invoke(type, name, types, values);
    }
    private static long group(int x, int z) { return DhGroundObjectChunk.key(Math.floorDiv(x, 4), Math.floorDiv(z, 4)); }
    private static long page(int x, int z) { return DhGroundObjectChunk.key(Math.floorDiv(x, 16), Math.floorDiv(z, 16)); }
    private static DhGroundObjectChunk flat(int x, int z, long revision) { return LifecycleV2Checks.flat(x, z, revision); }
    private static Map<Long, DhGroundObjectLive> fineLive() throws Exception { return get(C, "LIVE"); }
    private static Map<Long, DhGroundObjectLive> coarseLive() throws Exception { return get(L, "LIVE"); }
    private static int owner(int x, int z) { return LifecycleV2Checks.ownership(x, z); }
    private static void reset() {
        VertexBuffer.FAIL_AT = -1; DhGroundObjectClient.forget();
        LifecycleV2Checks.MC.level = new ClientLevel(); LifecycleV2Checks.tick(Vec3.ZERO);
        // Establish a server session using an out-of-window packet. It has no retained data or geometry.
        try { DhGroundObjectClient.accept("minecraft:overworld", 1, LifecycleV2Checks.token(), flat(100000, 100000, 1)); }
        catch (Exception failure) { throw new AssertionError(failure); }
    }
    private static void accept(DhGroundObjectChunk chunk, boolean server) throws Exception {
        if (server) DhGroundObjectClient.accept("minecraft:overworld", 1, LifecycleV2Checks.token(), chunk);
        else check(DhGroundObjectClient.acceptImported(LifecycleV2Checks.MC.level,
                LifecycleV2Checks.MC.getConnection().getConnection(), chunk), "current DH chunk accepted");
        check(DhGroundObjectClient.cachedSnapshot(chunk.chunkX, chunk.chunkZ) == chunk, "fixture retained exact source snapshot");
    }
    private static DhGroundObjectBuilt buildFine(long key) throws Exception {
        DhGroundObjectChunk[] chunks = (DhGroundObjectChunk[]) call(C, "members", new Class[]{long.class}, key);
        Set<Long> authoritative = get(C, "AUTHORITATIVE"); byte[] sources = new byte[chunks.length];
        for (int i = 0; i < chunks.length; i++) if (chunks[i] != null)
            sources[i] = authoritative.contains(chunks[i].key()) ? DhGroundObjectProof.SERVER : DhGroundObjectProof.DH;
        Map<Long, Long> versions = get(C, "VERSIONS"); long generation = get(C, "generation");
        return DhGroundObjectMeshBuild.build(generation, key, versions.get(key), chunks, () -> false, Map.of(), sources);
    }
    private static void finishFine(DhGroundObjectBuilt built) throws Exception {
        set(C, "ready", built);
        for (int i = 0; i < 20; i++) {
            call(C, "uploadFineStep", new Class[]{});
            if (get(C, "ready") == null && get(C, "staging") == null) return;
        }
        throw new AssertionError("fine transaction neither completed nor deferred");
    }
    private static void publishFine(DhGroundObjectChunk chunk, boolean server) throws Exception {
        accept(chunk, server); finishFine(buildFine(group(chunk.chunkX, chunk.chunkZ)));
    }
    private static DhGroundObjectBuilt buildCoarse(long key) throws Exception {
        DhGroundObjectCoarseChunk[] chunks = (DhGroundObjectCoarseChunk[]) call(L, "members", new Class[]{long.class}, key);
        Map<Long, Long> versions = get(L, "VERSIONS"); long generation = get(L, "generation");
        return DhGroundObjectMeshBuild.coarse(generation, key, versions.get(key), chunks, () -> false, Map.of(), 16);
    }
    private static void stageCoarse(DhGroundObjectBuilt built) throws Exception {
        set(L, "ready", built); set(L, "readyStep", 16);
    }
    private static void finishCoarse(DhGroundObjectBuilt built) throws Exception {
        stageCoarse(built);
        for (int i = 0; i < 32; i++) {
            DhGroundObjectCoarse.uploadStep();
            if (get(L, "ready") == null && get(L, "staging") == null) return;
        }
        throw new AssertionError("coarse transaction neither completed nor deferred");
    }
    private static void evictCpu(int x, int z) throws Exception {
        Map<Long, DhGroundObjectChunk> cache = get(C, "CACHE"); Set<Long> authority = get(C, "AUTHORITATIVE");
        DhGroundObjectChunk removed = cache.remove(DhGroundObjectChunk.key(x, z));
        check(removed != null, "CPU eviction fixture removes a real retained chunk");
        authority.remove(removed.key()); long bytes = get(C, "cpuBytes"); set(C, "cpuBytes", bytes - removed.estimatedBytes());
        call(C, "changed", new Class[]{long.class}, group(x, z));
    }
    private static void pump(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + 8_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            LifecycleV2Checks.tick(Vec3.ZERO);
            for (int i = 0; i < 4; i++) DhGroundObjectClient.uploadStep();
            Thread.sleep(1);
        }
        check(condition.getAsBoolean(), "stationary no-new-packet worker/upload lane makes bounded progress");
    }
    private static void fill192() throws Exception {
        int count = 0;
        outer: for (int gx = 8; gx <= 20; gx++) for (int gz = -7; gz <= 7; gz++) {
            publishFine(flat(gx * 4, gz * 4, 1), false);
            if (++count == 192) break outer;
        }
        check(fineLive().size() == 192, "fixture reaches production 192 group limit");
    }
    private static void rejectPartial(DhGroundObjectLive before, String reason) throws Exception {
        int closed = VertexBuffer.CLOSED; finishFine(buildFine(0));
        check(fineLive().get(0L) == before && owner(0, 1) == (coarseLive().isEmpty() ? 4 : 12), reason);
        check(VertexBuffer.CLOSED == closed, "deferred partial candidate did not close prior live buffers");
        check(((Set<Long>) get(C, "WAITING_ROOM")).contains(0L), "partial candidate is bounded in waiting set");
    }
    private static void capacityWithFailedParent() throws Exception {
        reset(); fill192(); Map<Long, DhGroundObjectLive> before = new HashMap<>(fineLive());
        DhGroundObjectBuilt coarse = buildCoarse(page(32, -28)); stageCoarse(coarse);
        VertexBuffer.FAIL_AT = VertexBuffer.UPLOADS + 1; DhGroundObjectCoarse.uploadStep(); VertexBuffer.FAIL_AT = -1;
        check((Boolean) get(L, "blocked"), "actual injected parent upload failed and quarantined its lane");
        check(coarseLive().isEmpty(), "failed parent never published a GPU proof");
        int closed = VertexBuffer.CLOSED; publishFine(flat(0, 0, 1), false);
        check(fineLive().equals(before), "193rd group cannot evict any fine member without a committed replacement");
        check(VertexBuffer.CLOSED == closed, "capacity rejection does not retire any old VBO");
        for (long key : before.keySet()) check(owner(DhGroundObjectChunk.x(key) * 4, DhGroundObjectChunk.z(key) * 4) == 4,
                "every one of 192 published chunks retains fine ownership");
        check(owner(80, -28) == 4, "original independent counterexample victim stays owned");
        check(((Set<Long>) get(C, "WAITING_ROOM")).contains(0L), "new candidate waits without retaining rendered CPU parts");
        System.out.println("capacity/coarse-upload-failure: groups=192, victim(80,-28) ownership 4 -> " + owner(80, -28)
                + ", all 192 live identities/VBOs retained, CPU presence not counted as proof");
    }
    private static void capacityParentWake() throws Exception {
        reset(); fill192(); publishFine(flat(0, 0, 1), false);
        check(!fineLive().containsKey(0L), "candidate waits before any parent is committed");
        // One full real coarse page is enough to make several far groups eligible. No new data or camera movement follows.
        finishCoarse(buildCoarse(page(80, -28)));
        check(((Set<Long>) get(C, "DIRTY")).contains(0L), "parent commit wakes the deferred candidate immediately");
        Set<Long> before = new HashSet<>(fineLive().keySet());
        pump(() -> { try { return fineLive().containsKey(0L); } catch (Exception e) { throw new AssertionError(e); } });
        before.removeAll(fineLive().keySet()); check(before.size() == 1, "exactly one parent-backed fine group is retired");
        long victim = before.iterator().next(); int x = DhGroundObjectChunk.x(victim) * 4, z = DhGroundObjectChunk.z(victim) * 4;
        check(owner(x, z) == 8, "capacity victim retains committed coarse ownership");
        check(fineLive().size() == 192, "wake respects fixed group capacity");
        System.out.println("parent-commit wake: stationary candidate committed, victim(" + x + "," + z + ") ownership=8, groups=192");
    }
    private static void bytePressure() throws Exception {
        reset(); publishFine(flat(32, 0, 1), true); DhGroundObjectLive old = fineLive().get(group(32, 0));
        long actual = get(C, "gpuBytes"); set(C, "gpuBytes", DhGroundObjectClient.MAX_GPU_BYTES);
        int closed = VertexBuffer.CLOSED; publishFine(flat(0, 0, 1), true);
        check(fineLive().size() == 1 && fineLive().get(group(32, 0)) == old && owner(32, 0) == 4,
                "byte-budget branch uses identical replacement gate");
        check(VertexBuffer.CLOSED == closed, "byte pressure retains previous VBO"); set(C, "gpuBytes", actual);
        System.out.println("GPU-byte-pressure accounting fixture: prior live geometry retained; not a physical allocation benchmark");
    }
    private static void missingParentAndAllCpuEvicted() throws Exception {
        reset(); accept(flat(0, 0, 20), true); accept(flat(0, 1, 20), true); finishFine(buildFine(0));
        DhGroundObjectLive old = fineLive().get(0L); evictCpu(0, 1); rejectPartial(old, "same-group partial replacement cannot drop a CPU-evicted member without a parent");
        evictCpu(0, 0); finishFine(buildFine(0));
        check(fineLive().get(0L) == old, "empty CPU group still retains its published fine geometry");
        finishCoarse(buildCoarse(0));
        check(((Set<Long>) get(C, "DIRTY")).contains(0L), "parent wakes LIVE-only group with no CPU members");
        pump(() -> { try { return !fineLive().containsKey(0L); } catch (Exception e) { throw new AssertionError(e); } });
        check(owner(0, 0) == 8 && owner(0, 1) == 8, "empty replacement only withdraws fine after complete parent commit");
        System.out.println("partial/all-CPU-evicted: retained until actual parent commit, then ownership 4 -> 8 without movement or packets");
    }
    private static void liveRevisionNotCpuRevision() throws Exception {
        reset(); accept(flat(0, 0, 19), true); accept(flat(0, 1, 19), true); finishCoarse(buildCoarse(0));
        accept(flat(0, 0, 20), true); accept(flat(0, 1, 20), true); finishFine(buildFine(0));
        DhGroundObjectLive old = fineLive().get(0L); evictCpu(0, 1);
        DhGroundObjectCoarse.accept(flat(0, 1, 30), true, Vec3.ZERO);
        check(DhGroundObjectCoarse.cached(0, 1).revision == 30, "CPU parent advanced to 30");
        rejectPartial(old, "LIVE server19 cannot replace server20 despite CPU server30");
        DhGroundObjectBuilt next = buildCoarse(0); stageCoarse(next);
        rejectPartial(old, "ready server30 is not a committed parent");
        for (int i = 0; i < 32 && (get(L, "ready") != null || get(L, "staging") != null); i++) DhGroundObjectCoarse.uploadStep();
        check(DhGroundObjectCoarse.committedReplacement(DhGroundObjectChunk.key(0, 1), old.proof, Vec3.ZERO),
                "fully uploaded server30 can replace server20");
        check(!DhGroundObjectCoarse.committedReplacement(DhGroundObjectChunk.key(0, 1), old.proof, new Vec3(10000, 0, 0)),
                "out-of-range parent has no applicable draw proof");
        pump(() -> { try { return fineLive().get(0L) != old; } catch (Exception e) { throw new AssertionError(e); } });
        check(owner(0, 1) == 8 && owner(0, 0) == 12, "newer committed parent supports safe same-group partial replacement");
        DhGroundObjectLive committed = coarseLive().get(0L);
        Map<Long, DhGroundObjectCoarseChunk> retained = get(L, "CACHE");
        DhGroundObjectCoarseChunk removed = retained.remove(DhGroundObjectChunk.key(0, 1));
        long retainedBytes = get(L, "cpuBytes"); set(L, "cpuBytes", retainedBytes - removed.bytes);
        ((Set<Long>) get(L, "EXPANDED")).remove(removed.key());
        check(DhGroundObjectCoarse.accept(flat(0, 1, 9000), false, Vec3.ZERO), "CPU-evicted parent fixture received independent DH snapshot");
        finishCoarse(buildCoarse(0));
        check(coarseLive().get(0L) == committed && owner(0, 1) == 8,
                "parent cannot downgrade its already committed server identity after CPU eviction/DH reimport");
        DhGroundObjectLive partialFine = fineLive().get(0L);
        accept(flat(0, 1, 9001), false); finishFine(buildFine(0));
        check(fineLive().get(0L) == partialFine && owner(0, 1) == 8,
                "new fine member cannot cover committed server parent with reimported DH after CPU eviction");
        System.out.println("revision fence: LIVE19 + CPU30 + READY30 all rejected for fine20; committed30 permits ownership 12 -> 8");
    }
    private static void dhCannotReplaceServer() throws Exception {
        reset(); accept(flat(0, 0, 9000), false); accept(flat(0, 1, 9000), false); finishCoarse(buildCoarse(0));
        accept(flat(0, 0, 20), true); accept(flat(0, 1, 20), true); finishFine(buildFine(0));
        DhGroundObjectLive old = fineLive().get(0L); evictCpu(0, 1);
        DhGroundObjectCoarse.accept(flat(0, 1, 30), true, Vec3.ZERO);
        rejectPartial(old, "LIVE DH9000 cannot retire authoritative fine20 despite a numerically larger revision");
        stageCoarse(buildCoarse(0)); VertexBuffer.FAIL_AT = VertexBuffer.UPLOADS + 1;
        DhGroundObjectCoarse.uploadStep(); VertexBuffer.FAIL_AT = -1;
        check((Boolean) get(L, "blocked"), "updated server parent failure preserves old DH GPU page");
        rejectPartial(old, "failed server30 upload does not upgrade old DH9000 proof");
        System.out.println("authority fence: DH9000 never replaces server20; failed server30 upload leaves fine authoritative geometry intact");
    }
    private static void authorityAndProofImmutability() throws Exception {
        reset(); publishFine(flat(0, 0, 9000), false); DhGroundObjectLive old = fineLive().get(0L);
        accept(flat(0, 0, 1), true); finishCoarse(buildCoarse(0));
        check(DhGroundObjectCoarse.committedReplacement(0, old.proof, Vec3.ZERO), "server1 replaces DH9000 without comparing unrelated clocks");
        DhGroundObjectChunk[] a = {flat(0, 0, 20)}, b = {flat(0, 0, 21)};
        byte[] server = {DhGroundObjectProof.SERVER}; DhGroundObjectProof previous = DhGroundObjectProof.fine(a, server);
        a[0] = flat(0, 0, 100); server[0] = DhGroundObjectProof.DH;
        DhGroundObjectProof next = DhGroundObjectProof.fine(b, new byte[]{DhGroundObjectProof.SERVER});
        check(next.replaces(previous, 0), "proof copies input revisions and authorities, not mutable CPU arrays");
        check(!DhGroundObjectProof.NONE.replaces(previous, 0) && !next.replaces(DhGroundObjectProof.NONE, 0), "unknown identity authorizes no retirement");
        check(!DhGroundObjectProof.fine(new DhGroundObjectChunk[]{flat(0, 0, 19)}, new byte[]{DhGroundObjectProof.SERVER}).replaces(previous, 0),
                "same-source older revision is rejected");
        // Different positions in each proof catch accidental indexing into the new proof for the previous authority.
        DhGroundObjectProof reordered = DhGroundObjectProof.fine(new DhGroundObjectChunk[]{flat(0, 1, 1), flat(0, 0, 1)},
                new byte[]{DhGroundObjectProof.DH, DhGroundObjectProof.SERVER});
        check(!reordered.replaces(previous, 0), "per-key source comparison uses previous proof's own index");
        System.out.println("proof identities: server dominance, same-source ordering, immutable snapshots, unknown and per-key reordered inputs passed");
    }
    private static DhGroundObjectChunk water(int x, int z, long revision) {
        int[] offsets = new int[257], color = new int[512]; short[] bottom = new short[512], top = new short[512]; byte[] kind = new byte[512];
        for (int i = 0; i < 256; i++) {
            offsets[i] = i * 2; bottom[i * 2] = -64; top[i * 2] = 63; color[i * 2] = 0x557733; kind[i * 2] = 1;
            bottom[i * 2 + 1] = 63; top[i * 2 + 1] = 64; color[i * 2 + 1] = 0x3344cc; kind[i * 2 + 1] = DhGroundObjectChunk.WATER;
        }
        offsets[256] = 512; return new DhGroundObjectChunk(x, z, -64, 320, revision, offsets, bottom, top, color, kind);
    }
    private static void finalCommitRecheck() throws Exception {
        reset(); accept(flat(0, 0, 20), true); accept(flat(0, 1, 20), true); finishFine(buildFine(0)); finishCoarse(buildCoarse(0));
        DhGroundObjectLive old = fineLive().get(0L); evictCpu(0, 1); accept(water(0, 0, 21), true);
        DhGroundObjectBuilt built = buildFine(0); check(built.parts.size() >= 2, "real solid/water geometry spans multiple upload slots");
        set(C, "ready", built); call(C, "uploadFineStep", new Class[]{});
        check(get(C, "staging") != null && fineLive().get(0L) == old, "old fine remains while first replacement part stages");
        DhGroundObjectLive parent = coarseLive().remove(0L); call(L, "retire", new Class[]{DhGroundObjectLive.class}, parent);
        int closed = VertexBuffer.CLOSED;
        for (int i = 0; i < 20 && get(C, "staging") != null; i++) call(C, "uploadFineStep", new Class[]{});
        check(fineLive().get(0L) == old && owner(0, 1) == 4, "parent loss between upload slots aborts partial swap and keeps old fine");
        check(VertexBuffer.CLOSED == closed + built.parts.size(), "aborted staged VBOs close once, no old buffers close");
        check(((Set<Long>) get(C, "WAITING_ROOM")).contains(0L), "failed final gate waits instead of retry-spinning");
        finishCoarse(buildCoarse(0));
        pump(() -> { try { return fineLive().get(0L) != old; } catch (Exception e) { throw new AssertionError(e); } });
        check(owner(0, 1) == 8, "restored committed parent wakes failed final gate");
        System.out.println("multi-upload commit fence: withdrawn parent aborts staged replacement, old fine stays; restored parent wakes safely");
    }
    public static void main(String[] args) throws Exception {
        capacityWithFailedParent(); capacityParentWake(); bytePressure(); missingParentAndAllCpuEvicted();
        liveRevisionNotCpuRevision(); dhCannotReplaceServer(); authorityAndProofImmutability(); finalCommitRecheck();
        DhGroundObjectClient.forget();
        System.out.println("RetirementV2Checks PASS " + checks + " assertions (192 are per-chunk coverage, acceptance/fixture assertions included); "
                + "production lifecycle/geometry, counted GL fault boundary; no real-game/FPS claim");
    }
}
