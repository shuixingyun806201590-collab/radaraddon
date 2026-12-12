package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectScan;
import java.lang.reflect.Field;
import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** Two bounded occluder-height cascades: 2-block near and 8-block distant. Only captured solid geometry can cast shadows. */
final class DhGroundObjectShadows {
    static final int WIDTH = 512, HEIGHT = 768, MAX_PENDING = 256;
    private static final LinkedHashMap<Long, DhGroundObjectShadowUpdate[]> PENDING = new LinkedHashMap<>();
    private static final IntBuffer TRANSFER = BufferUtils.createIntBuffer(4096);
    private static final Map<Long, DhGroundObjectShadowStamp> STAMPS = new java.util.HashMap<>();
    private static final java.util.ArrayDeque<DhGroundObjectShadowReplay> REPLAY = new java.util.ArrayDeque<>();
    private static final DhGroundObjectScan LOCAL = new DhGroundObjectScan(), NEAR = new DhGroundObjectScan();
    private static final long[] FAR_KEYS = new long[65536], FAR_REVISIONS = new long[65536];
    private static final byte[] FAR_AUTHORITY = new byte[65536];
    private static boolean positioned, refillDirty;
    private static int anchorX, anchorZ, localLeft, nearLeft;
    private static long dropped, replayed;
    private static final int REPLAY_LOOKUPS = 64, UPLOAD_CHUNKS = 64;
    private static final long[] ROW_KEYS = new long[UPLOAD_CHUNKS];
    private static final DhGroundObjectShadowUpdate[] ROW_UPDATES = new DhGroundObjectShadowUpdate[UPLOAD_CHUNKS];
    private static int texture;
    private static boolean allocated, clear = true, blocked, warned;
    private static Field lightTexture;
    private static boolean lightBound;
    private static long uploads;
    private DhGroundObjectShadows() {}

    private static boolean farWindow(int cx, int cz) {
        return positioned && cx >= anchorX - 128 && cx < anchorX + 128 && cz >= anchorZ - 128 && cz < anchorZ + 128;
    }
    private static boolean nearWindow(int cx, int cz) {
        return positioned && cx >= anchorX - 16 && cx < anchorX + 16 && cz >= anchorZ - 16 && cz < anchorZ + 16;
    }
    private static void window(Vec3 camera) {
        int x = (int) Math.floor(camera.x / 16), z = (int) Math.floor(camera.z / 16);
        if (positioned && x == anchorX && z == anchorZ) return;
        int oldX = anchorX, oldZ = anchorZ;
        boolean reset = !positioned || Math.abs((long) x - oldX) >= 256 || Math.abs((long) z - oldZ) >= 256;
        anchorX = x; anchorZ = z; positioned = true;
        LOCAL.reset(x, z, 8); localLeft = 17 * 17;
        NEAR.reset(x, z, 16); nearLeft = 33 * 33;
        if (reset) { REPLAY.clear(); rectangle(x - 128, z - 128, x + 128, z + 128); }
        else {
            if (x > oldX) rectangle(oldX + 128, z - 128, x + 128, z + 128);
            if (x < oldX) rectangle(x - 128, z - 128, oldX - 128, z + 128);
            if (z > oldZ) rectangle(x - 128, oldZ + 128, x + 128, z + 128);
            if (z < oldZ) rectangle(x - 128, z - 128, x + 128, oldZ - 128);
        }
        // At most 256 pending chunk records; remove old-window writes before they can alias the new live torus.
        var entries = PENDING.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next(); int cx = DhGroundObjectChunk.x(entry.getKey()), cz = DhGroundObjectChunk.z(entry.getKey());
            DhGroundObjectShadowUpdate[] kept = java.util.Arrays.stream(entry.getValue())
                    .filter(u -> u.z() < 512 ? farWindow(cx, cz) : nearWindow(cx, cz)).toArray(DhGroundObjectShadowUpdate[]::new);
            if (kept.length == 0) { STAMPS.remove(entry.getKey()); entries.remove(); }
            else if (kept.length != entry.getValue().length) entry.setValue(kept);
        }
    }
    private static void rectangle(int minX, int minZ, int maxX, int maxZ) {
        if (minX >= maxX || minZ >= maxZ) return;
        if (REPLAY.size() >= 8) { REPLAY.clear(); REPLAY.add(new DhGroundObjectShadowReplay(anchorX - 128, anchorZ - 128, anchorX + 128, anchorZ + 128)); }
        else REPLAY.add(new DhGroundObjectShadowReplay(minX, minZ, maxX, maxZ));
    }
    private static DhGroundObjectShadowUpdate far(DhGroundObjectCoarseChunk coarse) {
        int[] pixels = new int[16];
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            int at = (z * 2 + x) * 4, cellX = coarse.chunkX * 2 + x, cellZ = coarse.chunkZ * 2 + z;
            pixels[at] = coarse.occluders[x * 2 + z]; pixels[at + 1] = cellX; pixels[at + 2] = cellZ; pixels[at + 3] = 1;
        }
        return new DhGroundObjectShadowUpdate(Math.floorMod(coarse.chunkX * 2, 512), Math.floorMod(coarse.chunkZ * 2, 512), 2, 2, pixels);
    }
    private static void queue(long key, DhGroundObjectShadowUpdate[] updates, long revision, boolean authoritative) {
        if (updates.length == 0) return;
        PENDING.remove(key); PENDING.put(key, updates); STAMPS.put(key, new DhGroundObjectShadowStamp(revision, authoritative));
        if (PENDING.size() > MAX_PENDING) {
            long oldest = PENDING.keySet().iterator().next(); PENDING.remove(oldest); STAMPS.remove(oldest); refillDirty = true; dropped++;
        }
    }
    static void accept(DhGroundObjectChunk chunk, DhGroundObjectCoarseChunk coarse, Vec3 camera) {
        window(camera);
        DhGroundObjectShadowUpdate a = farWindow(chunk.chunkX, chunk.chunkZ) ? far(coarse) : null;
        DhGroundObjectShadowUpdate b = near(chunk, camera);
        queue(chunk.key(), a == null ? b == null ? new DhGroundObjectShadowUpdate[0] : new DhGroundObjectShadowUpdate[]{b}
                : b == null ? new DhGroundObjectShadowUpdate[]{a} : new DhGroundObjectShadowUpdate[]{a, b}, coarse.revision, coarse.authoritative);
    }
    static void revisit(DhGroundObjectChunk chunk, Vec3 camera) {
        DhGroundObjectShadowUpdate update = near(chunk, camera);
        if (update == null || PENDING.containsKey(chunk.key())) return;
        queue(chunk.key(), new DhGroundObjectShadowUpdate[]{update}, chunk.revision, DhGroundObjectCoarse.authoritative(chunk.chunkX, chunk.chunkZ));
    }
    /** At most 16 fine-cache and 64 coarse-cache lookups per tick, including stationary same-revision replay. */
    static void tick(Vec3 camera) {
        window(camera);
        for (int n = 0; n < 16 && nearLeft > 0 && PENDING.size() < MAX_PENDING / 2; n++, nearLeft--) {
            long key = NEAR.next(); DhGroundObjectChunk chunk = DhGroundObjectClient.cachedSnapshot(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key));
            if (chunk != null) revisit(chunk, camera);
        }
        if (REPLAY.isEmpty() && refillDirty) { rectangle(anchorX - 128, anchorZ - 128, anchorX + 128, anchorZ + 128); refillDirty = false; }
        for (int n = 0; n < REPLAY_LOOKUPS && PENDING.size() < MAX_PENDING / 2; n++) {
            long key;
            if (localLeft > 0 && n < 8) { key = LOCAL.next(); localLeft--; }
            else {
                while (!REPLAY.isEmpty() && REPLAY.peek().done()) REPLAY.remove();
                if (REPLAY.isEmpty()) break;
                key = REPLAY.peek().next();
            }
            int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
            if (!farWindow(cx, cz) || PENDING.containsKey(key)) continue;
            DhGroundObjectCoarseChunk coarse = DhGroundObjectCoarse.cached(cx, cz); if (coarse == null) continue;
            int at = Math.floorMod(cz, 256) * 256 + Math.floorMod(cx, 256);
            if (FAR_AUTHORITY[at] == (coarse.authoritative ? 2 : 1) && FAR_KEYS[at] == key && FAR_REVISIONS[at] == coarse.revision) continue;
            queue(key, new DhGroundObjectShadowUpdate[]{far(coarse)}, coarse.revision, coarse.authoritative); replayed++;
        }
    }
    private static DhGroundObjectShadowUpdate near(DhGroundObjectChunk chunk, Vec3 camera) {
        if (!nearWindow(chunk.chunkX, chunk.chunkZ)) return null;
        int[] pixels = new int[256];
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
            int top = Integer.MIN_VALUE;
            for (int ox = 0; ox < 2; ox++) for (int oz = 0; oz < 2; oz++) {
                int col = (x * 2 + ox) * 16 + z * 2 + oz;
                for (int i = chunk.end(col) - 1; i >= chunk.offset(col); i--) if (chunk.kind(i) != DhGroundObjectChunk.WATER) { top = Math.max(top, chunk.top(i)); break; }
            }
            int at = (z * 8 + x) * 4;
            pixels[at] = top; pixels[at + 1] = chunk.chunkX * 8 + x; pixels[at + 2] = chunk.chunkZ * 8 + z; pixels[at + 3] = 1;
        }
        return new DhGroundObjectShadowUpdate(Math.floorMod(chunk.chunkX * 8, 256), Math.floorMod(chunk.chunkZ * 8, 256) + 512, 8, 8, pixels);
    }

    /** A single operation in the existing FarMesh upload lane; at most 64 chunk records; adjacent far-only records are coalesced into one row upload. */
    static boolean uploadStep() {
        if (blocked || (!clear && PENDING.isEmpty())) return false;
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int row = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH), rows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int pixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS), swap = GL11.glGetInteger(GL11.GL_UNPACK_SWAP_BYTES);
        try {
            FarObjectUploadErrors.before("shadow");
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0); GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0); GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, 0);
            ensureTexture(); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (clear) {
                IntBuffer zero = BufferUtils.createIntBuffer(WIDTH * HEIGHT * 4);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32I, WIDTH, HEIGHT, 0, GL30.GL_RGBA_INTEGER, GL11.GL_INT, zero);
                clear = false; allocated = true; DhGroundFrameClock.uploaded((long) WIDTH * HEIGHT * 16);
            } else for (int n = 0; n < UPLOAD_CHUNKS && !PENDING.isEmpty(); n++) {
                Map.Entry<Long, DhGroundObjectShadowUpdate[]> entry = PENDING.entrySet().iterator().next();
                if (entry.getValue().length == 1 && entry.getValue()[0].z() < 512) {
                    int merged = uploadFarRow(UPLOAD_CHUNKS - n);
                    if (merged > 0) { n += merged - 1; continue; }
                }
                for (DhGroundObjectShadowUpdate update : entry.getValue()) {
                    TRANSFER.clear(); TRANSFER.put(update.pixels()).flip();
                    GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, update.x(), update.z(), update.width(), update.height(), GL30.GL_RGBA_INTEGER, GL11.GL_INT, TRANSFER);
                    DhGroundFrameClock.uploaded(update.pixels().length * 4L); uploads++;
                    if (update.z() < 512) rememberFar(entry.getKey());
                }
                PENDING.remove(entry.getKey()); STAMPS.remove(entry.getKey());
            }
            int error = GL11.glGetError(); if (error != GL11.GL_NO_ERROR) throw new IllegalStateException("Object shadow atlas GL error " + error);
        } catch (RuntimeException failure) {
            blocked = true; allocated = false;
            RadarAddonMod.LOGGER.warn("[DhGround] Object shadow atlas unavailable; retaining local sky/block lighting", failure);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture); GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pbo);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, row); GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, rows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, pixels); GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, swap);
        }
        return true;
    }

    private static void rememberFar(long key) {
        DhGroundObjectShadowStamp stamp = STAMPS.get(key); if (stamp == null) return;
        int at = Math.floorMod(DhGroundObjectChunk.z(key), 256) * 256 + Math.floorMod(DhGroundObjectChunk.x(key), 256);
        FAR_KEYS[at] = key; FAR_REVISIONS[at] = stamp.revision(); FAR_AUTHORITY[at] = (byte) (stamp.authoritative() ? 2 : 1);
    }
    private static int uploadFarRow(int budget) {
        long[] keys = ROW_KEYS; DhGroundObjectShadowUpdate[] updates = ROW_UPDATES;
        int n = 0, x = -1, z = -1;
        for (var entry : PENDING.entrySet()) {
            if (n == budget || entry.getValue().length != 1) break;
            DhGroundObjectShadowUpdate u = entry.getValue()[0];
            if (u.z() >= 512 || (n > 0 && (u.z() != z || u.x() != x + n * 2))) break;
            if (n == 0) { x = u.x(); z = u.z(); }
            keys[n] = entry.getKey(); updates[n++] = u;
        }
        if (n == 0) return 0;
        TRANSFER.clear();
        for (int row = 0; row < 2; row++) for (int i = 0; i < n; i++) TRANSFER.put(updates[i].pixels(), row * 8, 8);
        TRANSFER.flip();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, z, n * 2, 2, GL30.GL_RGBA_INTEGER, GL11.GL_INT, TRANSFER);
        DhGroundFrameClock.uploaded(n * 64L); uploads++;
        for (int i = 0; i < n; i++) { rememberFar(keys[i]); PENDING.remove(keys[i]); STAMPS.remove(keys[i]); }
        return n;
    }

    private static void ensureTexture() {
        if (texture != 0) return;
        texture = GL11.glGenTextures(); if (texture == 0) throw new IllegalStateException("Object shadow texture allocation failed");
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32I, 1, 1, 0, GL30.GL_RGBA_INTEGER, GL11.GL_INT, BufferUtils.createIntBuffer(4));
    }

    /** Called for every far_mesh use: even a disabled integer sampler must not alias a floating-point texture unit. */
    static void bind(ShaderInstance shader) {
        int old = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try { ensureTexture(); } finally { GL11.glBindTexture(GL11.GL_TEXTURE_2D, old); }
        shader.setSampler("FarObjectShadow", texture);
        shader.safeGetUniform("FarObjectShadowReady").set(allocated && !clear && !blocked ? 1f : 0f);
        int light = lightmap();
        shader.setSampler("FarObjectLightmap", light);
        shader.safeGetUniform("FarObjectLighting").set(light != 0 ? 1f : 0f);
    }
    private static int lightmap() {
        try {
            if (!lightBound) {
                lightBound = true;
                for (Field field : LightTexture.class.getDeclaredFields()) if (field.getType() == DynamicTexture.class) { field.setAccessible(true); lightTexture = field; break; }
            }
            if (lightTexture == null || Minecraft.getInstance().gameRenderer == null) return 0;
            DynamicTexture image = (DynamicTexture) lightTexture.get(Minecraft.getInstance().gameRenderer.lightTexture());
            return image == null ? 0 : image.getId();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            if (!warned) { warned = true; RadarAddonMod.LOGGER.warn("[DhGround] Object lightmap lookup unavailable; using bounded analytic lighting", failure); }
            return 0;
        }
    }
    static void clear() {
        PENDING.clear(); STAMPS.clear(); REPLAY.clear(); java.util.Arrays.fill(FAR_AUTHORITY, (byte) 0);
        clear = true; allocated = false; blocked = false; positioned = refillDirty = false; localLeft = nearLeft = 0;
    }
    static String status() { return "shadow updates " + uploads + " pending " + PENDING.size() + " replayed " + replayed + " dropped/replayed " + dropped + " window 4096x4096 blocks" + (blocked ? " unavailable" : ""); }
}
