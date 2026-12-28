package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectDhContext;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/** A short-lived, secondary roof layer. Pages remain invisible until the upload
 * succeeds. They never satisfy hasObserved(), retirement proof or network replay. */
final class DhGroundObjectRoofs {
    private static final int MAX = 192, MAX_BYTES = 12 << 20, QUEUE = 10;
    static final DhGroundObjectSupply SUPPLY = new DhGroundObjectSupply();
    private static final DhGroundObjectRoofPlan PLAN = new DhGroundObjectRoofPlan();
    private static final Long2ObjectLinkedOpenHashMap<Resident> LIVE = new Long2ObjectLinkedOpenHashMap<>();
    private static final Long2LongOpenHashMap retry = new Long2LongOpenHashMap();
    private static final ArrayDeque<Tile> ready = new ArrayDeque<>();
    private static final ArrayList<Resident> draw = new ArrayList<>();
    private static final Matrix4f mv = new Matrix4f(), clip = new Matrix4f();
    private static final FrustumIntersection frustum = new FrustumIntersection();
    private static int bytes, radius, published, dry, probes;
    private static long tick, offUntil, requests, missing, committed, expired, dropped, failures, partial;
    private static Vec3 at;
    private static Object wrapper, repo;
    private DhGroundObjectRoofs() {}

    record Tile(long key, int mask, DhGroundObjectQuads.Data data) {}

    private static final class Resident {
        final long key, birth;
        final DhGroundObjectQuadGpu gpu;
        final DhGroundPartBounds bounds;
        final int bytes, valid;
        int visible;
        Resident(Tile t, DhGroundObjectQuadGpu gpu) {
            this.gpu = gpu;
            key = t.key; valid = t.mask; birth = tick;
            bounds = t.data.bounds(); bytes = t.data.bytes();
        }
    }

    /** Owned by exactly one DH worker until its future completes. Never retains the DH cache. */
    static final class Batch {
        final long[] keys;
        final ArrayList<Tile> output = new ArrayList<>(4);
        int attempted;
        Throwable error;
        Batch(long[] keys) { this.keys = keys; }
        void read(DhGroundObjectDhContext ctx) {
            long deadline = System.nanoTime() + 16_000_000;
            for (long page : keys) {
                if (DhGroundMemoryGuard.pressure() != 0 || Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline) break;
                attempted++;
                try {
                    var roof = ctx.access().roof(ctx, page);
                    if (roof != null && !Thread.currentThread().isInterrupted())
                        output.add(new Tile(page, roof.mask, DhGroundObjectRoofMesh.bake(roof)));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    error = failure;
                    break;
                }
            }
        }
    }

    static void position(Vec3 camera, int reach, long now) {
        at = camera; radius = reach; tick = now;
        if ((tick & 31) == 0) retry.long2LongEntrySet().removeIf(e -> e.getLongValue() <= tick);
        // Retire only a few old entries per tick, even after a suspended client.
        for (int i=0; i<4 && !LIVE.isEmpty() && tick - LIVE.get(LIVE.firstLongKey()).birth > 400; i++) evict();
    }

    static void context(DhGroundObjectDhContext ctx) {
        Object next = ctx == null ? null : ctx.wrapper(), repository = ctx == null ? null : ctx.repository();
        if (wrapper == next && repo == repository) return;
        release();
        wrapper = next; repo = repository;
    }

    static void hold() {
        while (!ready.isEmpty()) {
            retry.remove(ready.removeFirst().key);
            dropped++;
        }
    }

    static Batch plan(ClientLevel world, DhGroundObjectDhContext ctx, DhGroundObjectFlightScan flight, int allowance, long fullPage) {
        if (allowance <= 0) return null;
        if (!flight.moving() || tick < offUntil || !ctx.access().canReadRoofs()
                || !DhGroundObjectQuadGpu.available() || Boolean.getBoolean("radar.farmesh.noRoof")) return null;
        int quota = Math.min(QUEUE - ready.size(), dry >= 6 ? 1 : allowance);
        if (quota <= 0) return null;
        boolean near = dry >= 6 && (++probes & 3) != 0;
        long[] keys = PLAN.pick(flight, at.x, at.z, near ? Math.min(radius, 448) : radius, quota, key ->
                key == fullPage || retry.get(key) > tick || LIVE.containsKey(key) || DhGroundObjectClient.fullyDetailed(key));
        // The VS check runs on the client thread only. Reject the whole page on any claim.
        int n = 0;
        outer: for (long k : keys) {
            for (int i = 0; i < 16; i++) {
                int x = DhGroundObjectChunk.x(k)*4+(i>>2), z = DhGroundObjectChunk.z(k)*4+(i&3);
                if (VS2ReflectionHelper.isShipyardClaimChunk(world, x, z)) {
                    retry.put(k, tick + 200);
                    continue outer;
                }
            }
            keys[n++] = k;
        }
        return n == 0 ? null : new Batch(n == keys.length ? keys : java.util.Arrays.copyOf(keys,n));
    }

    static void accept(Batch batch, DhGroundObjectDhContext ctx) {
        if (batch == null || wrapper != ctx.wrapper() || repo != ctx.repository()) return;
        if (batch.attempted > 0) dry = batch.output.isEmpty() ? Math.min(6, dry + 1) : 0;
        requests += batch.attempted;
        missing += batch.attempted - batch.output.size();
        for (int i = 0; i < batch.attempted; i++) {
            long key = batch.keys[i];
            retry.put(key, tick + 48);
            // Do not treat interrupted, failed or unattempted reads as evidence.
            if (batch.error != null) continue;
            int mask = 0;
            for (Tile t : batch.output) if (t.key == key) { mask = t.mask; break; }
            SUPPLY.observe(key, mask, tick);
        }
        if (batch.error != null) {
            if (++failures == 1) RadarAddonMod.LOGGER.warn("[DhGround] Surface preview unavailable, keeping full imports",batch.error);
            offUntil = tick + 200;
        }
        for (Tile t : batch.output) {
            if (t.mask != 65535) partial++;
            if (ready.size() < QUEUE && relevant(t.key)) ready.add(t);
            else { dropped++; retry.remove(t.key); }
        }
    }

    private static boolean relevant(long key) {
        double x = DhGroundObjectChunk.x(key)*64.0+32-at.x, z = DhGroundObjectChunk.z(key)*64.0+32-at.z;
        var f = DhGroundObjectClient.FLIGHT;
        return x*x+z*z <= (double)radius*radius && (!f.moving() || x*f.headingX()+z*f.headingZ() >= -64);
    }

    static boolean upload() {
        if (ready.isEmpty()) return false;
        Tile t = ready.removeFirst();
        if (!relevant(t.key) || LIVE.containsKey(t.key) || DhGroundObjectClient.fullyDetailed(t.key)) {
            retry.remove(t.key); dropped++; return true;
        }
        DhGroundObjectQuadGpu gpu;
        try {
            FarObjectUploadErrors.before("roof");
            gpu = DhGroundObjectQuadGpu.upload(t.data);
        } catch (RuntimeException ex) {
            DhGroundObjectQuadGpu.disable(ex);
            ready.clear(); failures++; return true;
        }
        for (int i=0; i<4 && (LIVE.size() >= MAX || bytes + t.data.bytes() > MAX_BYTES); i++) evict();
        if (bytes + t.data.bytes() > MAX_BYTES) { gpu.close(); dropped++; return true; }
        LIVE.put(t.key, new Resident(t,gpu));
        bytes += t.data.bytes();
        DhGroundFrameClock.uploaded(t.data.bytes());
        committed++;
        return true;
    }

    private static void evict() {
        var r = LIVE.removeFirst();
        retry.remove(r.key);
        r.gpu.close();
        bytes -= r.bytes;
        expired++;
    }

    static int unclaimed(int mask, DhGroundObjectLive fine) {
        if (fine != null) for (long member : fine.chunks)
            mask &= ~(1 << ((DhGroundObjectChunk.x(member)&3)*4+(DhGroundObjectChunk.z(member)&3)));
        return mask;
    }

    static boolean shown(int cx, int cz) {
        var r = LIVE.get(DhGroundObjectChunk.key(cx >> 2, cz >> 2));
        return r != null && (r.visible & (1 << ((cx & 3)*4+(cz & 3)))) != 0;
    }

    static void clearPrepared() {
        for (var resident : draw) resident.visible = 0;
        draw.clear();
        published = 0;
    }

    static int prepare(Vec3 camera, int reach, Map<Long,DhGroundObjectLive> fine, int capacity) {
        for (Resident r : LIVE.values()) {
            double x = DhGroundObjectChunk.x(r.key)*64.0+32-camera.x, z = DhGroundObjectChunk.z(r.key)*64.0+32-camera.z;
            if (x*x+z*z > (double)reach*reach) continue;
            r.visible = unclaimed(r.valid, fine.get(r.key));
            if (r.visible == 0) continue;
            r.visible &= ~DhGroundObjectCoarse.protectedMask(r.key);
            int n = Integer.bitCount(r.visible);
            if (n == 0 || n > capacity - published) { r.visible = 0; continue; }
            published += n;
            draw.add(r);
        }
        return published;
    }

    static int copy(int[] target, int offset) {
        for (Resident r : draw) for (int bits = r.visible; bits != 0; bits &= bits-1) {
            int i = Integer.numberOfTrailingZeros(bits);
            target[offset++] = DhGroundObjectChunk.x(r.key)*64 + (i>>2)*16;
            target[offset++] = DhGroundObjectChunk.z(r.key)*64 + (i&3)*16;
            target[offset++] = 16;
        }
        return offset;
    }

    static int draw(ShaderInstance shader, Matrix4f view, Matrix4f projection, Vec3 camera,
                    boolean afterPack, boolean waterPass, boolean composite, float curve, float from) {
        if (draw.isEmpty()) return 0;
        int calls = 0;
        shader.safeGetUniform("FarObject").set(2f);
        try {
            for (Resident r : draw) {
                if (composite && !(waterPass ? r.gpu.water : r.gpu.solid)) continue;
                float x = (float)(DhGroundObjectChunk.x(r.key)*64.0-camera.x);
                float z = (float)(DhGroundObjectChunk.z(r.key)*64.0-camera.z);
                mv.set(view).translate(x,(float)-camera.y,z);
                frustum.set(clip.set(projection).mul(mv),false);
                if (!afterPack && !r.bounds.visible(frustum,x,z,curve,from)) continue;
                shader.safeGetUniform("FarOrigin").set(x,(float)-camera.y,z);
                shader.safeGetUniform("FarPreviewMask").set(r.visible);
                DhGroundObjectBatch.draw(r.gpu, mv, projection, shader, afterPack, true);
                calls++;
            }
        } finally { shader.safeGetUniform("FarObject").set(1f); }
        return calls;
    }

    private static void release() {
        while (!LIVE.isEmpty()) evict();
        retry.clear(); ready.clear(); clearPrepared(); SUPPLY.clear(); dry = probes = 0;
        wrapper = repo = null;
    }
    static void clear() {
        release();
        tick = offUntil = requests = missing = committed = expired = dropped = failures = partial = 0;
    }
    static String status() {
        return " roof=" + published + " live=" + LIVE.size() + " waiting=" + ready.size() + " reads=" + requests
                + " absent=" + missing + " partial=" + partial + " uploads=" + committed + " evicted=" + expired
                + " dropped=" + dropped + " errors=" + failures + " blankSkips=" + SUPPLY.skipped
                + " guided=" + SUPPLY.preferred + " guidedHits=" + SUPPLY.upgrades + "/" + SUPPLY.upgradeKeys
                + " retryHolds=" + SUPPLY.retryHolds + " idleHolds=" + SUPPLY.dryHolds;
    }
}
