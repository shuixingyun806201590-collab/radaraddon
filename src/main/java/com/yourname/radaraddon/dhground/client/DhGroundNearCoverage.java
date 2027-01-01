package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Loaded vanilla surface columns, shared by the ground and water passes. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundNearCoverage {
    private static final int MAX_RADIUS = 32, SIDE = MAX_RADIUS * 2 + 1, SLOTS = SIDE * SIDE;
    private static final int FULL_SCANS_PER_FRAME = 128, PREFIX_SIDE = SIDE + 1;
    private static final LevelChunk[] chunks = new LevelChunk[SLOTS];
    private static final int[] chunkX = new int[SLOTS], chunkZ = new int[SLOTS];
    private static final long[][] heights = new long[SLOTS][];
    private static final int[][] sections = new int[SLOTS][];
    private static final int[] scanX = new int[SLOTS], scanZ = new int[SLOTS];
    private static final boolean[] owned = new boolean[SLOTS];
    private static final int[] prefix = new int[PREFIX_SIDE * PREFIX_SIDE];
    private static final int[] rectangles = new int[SLOTS * 3], sectionScratch = new int[256];
    private static final int[] sectionCounts = new int[Long.SIZE];
    private static final int[] EMPTY_SECTIONS = new int[0];
    private static final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private static ClientLevel world;
    private static LevelRenderer renderer;
    private static ViewArea view;
    private static MethodHandle terrainView, terrainChunk;
    private static Class<?> rendererType;
    private static MethodHandle sodiumRenderer;
    private static boolean sodium;
    private static double holdWorldX, holdWorldZ;
    private static float holdSide;
    private static final AtomicLong chunkChanges = new AtomicLong();
    private static long sampledChanges, emptyUntil = -1;

    // Only cache null returns, never present-but-empty chunks. The modular slots
    // need an exact position check because flight can cross a full window in a frame.
    private static final long[] absentUntil = new long[SLOTS], absentKey = new long[SLOTS];
    private static boolean reuseAbsent, sampledBackfill;
    private static final java.util.concurrent.atomic.AtomicLongArray revisions =
            new java.util.concurrent.atomic.AtomicLongArray(SLOTS);
    private static final long[] foundRevision = new long[SLOTS], foundFrame = new long[SLOTS];
    private static final long[] absentRevision = new long[SLOTS];
    private static final AtomicLong resets = new AtomicLong();
    private static long sampledReset;

    static long coverageRevision() { return chunkChanges.get(); }
    static void chunkChanged(int x, int z) {
        revisions.incrementAndGet(Math.floorMod(x, SIDE) + Math.floorMod(z, SIDE) * SIDE);
        chunkChanges.incrementAndGet();
    }

    static void chunksChanged() { resets.incrementAndGet(); chunkChanges.incrementAndGet(); }

    private static long frame, sampledFrame = Long.MIN_VALUE;
    private static int left, north, diameter, radius, centreX, centreZ, cameraSection;
    private static int count, ownedColumns, pendingColumns, fullScans;
    private static boolean supported;
    private static String state = "not sampled";

    static {
        int at = 0;
        // New/changed columns under the camera are proved first, then the surrounding square rings.
        for (int r = 0; r <= MAX_RADIUS; r++) for (int z = -r; z <= r; z++) for (int x = -r; x <= r; x++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
            scanX[at] = x; scanZ[at++] = z;
        }
    }

    private DhGroundNearCoverage() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) frame++;
    }

    static void reset() {
        world = null; renderer = null; view = null;
        clearCache();
        count = 0; holdSide = 0; sampledFrame = Long.MIN_VALUE; supported = false;
        state = "reset";
    }

    private static void clearCache() {
        emptyUntil = -1;
        reuseAbsent = false;
        Arrays.fill(absentUntil, -1L);
        Arrays.fill(foundFrame, -1L);
        Arrays.fill(chunks, null);
        Arrays.fill(heights, null);
        Arrays.fill(sections, null);
    }

    /** The former 32x32 bitmap is retired; both owners now use the same integer atlas. */
    static void bind(ShaderInstance shader, Vec3 camera) {
        if (!supported && holdSide > 0 && camera != null && Double.isFinite(camera.x) && Double.isFinite(camera.z)) {
            // Negative z is a bounded unknown-near hold, NOT a claim of compiled terrain ownership.
            shader.safeGetUniform("FarNearOrigin").set((float) (holdWorldX - camera.x),
                    (float) (holdWorldZ - camera.z), -holdSide);
        } else shader.safeGetUniform("FarNearOrigin").set(0f, 0f, 0f);
    }

    /** No chunk loading, DB reads, GL queries, or blocking synchronization. Render thread only. */
    static boolean sample(Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel current = mc.level;
        int rd = mc.options.getEffectiveRenderDistance();
        if (current == null || mc.levelRenderer == null || camera == null
                || !Double.isFinite(camera.x) || !Double.isFinite(camera.y) || !Double.isFinite(camera.z)) {
            holdSide = 0;
            return unavailable("no current vanilla view");
        }
        double fx = Math.floor(camera.x / 16.0), fz = Math.floor(camera.z / 16.0), fy = Math.floor(camera.y / 16.0);
        if (fx < Integer.MIN_VALUE / 16 || fz < Integer.MIN_VALUE / 16
                || fx > (Integer.MAX_VALUE - 16) / 16 || fz > (Integer.MAX_VALUE - 16) / 16
                || fy < Integer.MIN_VALUE || fy > Integer.MAX_VALUE) {
            holdSide = 0;
            return unavailable("vanilla view coordinates outside supported block range");
        }
        int cx = (int) fx, cz = (int) fz, cy = (int) fy;
        if (world != current || renderer != mc.levelRenderer) {
            clearCache(); world = current; renderer = mc.levelRenderer;
            sampledFrame = Long.MIN_VALUE;
        }
        long changes = chunkChanges.get();
        boolean sameWindow = centreX == cx && centreZ == cz && radius == rd && sampledChanges == changes;
        boolean suspended = DhGroundFlightRadius.suspended();
        boolean backfill = suspended || DhGroundMesh.nearBackfill();
        if (sampledFrame == frame && sameWindow && cameraSection == cy && suspended == reuseAbsent
                && backfill == sampledBackfill) return supported;
        sampledBackfill = backfill;
        long reset = resets.get();
        if (suspended != reuseAbsent || reset != sampledReset || rd != radius || !supported)
            Arrays.fill(absentUntil, -1L);
        if (rd!=radius || reset!=sampledReset || suspended!=reuseAbsent || !supported)
            Arrays.fill(foundFrame,-1L);
        sampledReset = reset;
        reuseAbsent = suspended;
        sampledChanges = changes;
        // A fast whole-window hit expires with the oldest proof it contains.
        if (!sameWindow || !suspended || !supported) emptyUntil = -1;
        sampledFrame = frame; centreX = cx; centreZ = cz; cameraSection = cy; radius = rd;
        // Even an unsupported renderer/distance only holds a finite near square; distant mesh can still draw.
        int holdRadius = Math.max(1, Math.min(rd, 1024));
        holdWorldX = (fx - holdRadius) * 16.0; holdWorldZ = (fz - holdRadius) * 16.0;
        holdSide = backfill ? 0f : (holdRadius * 2 + 1) * 16f;
        if (rd < 1 || rd > MAX_RADIUS) {
            clearCache();
            return unavailable("vanilla view distance " + rd + " unsupported (supported 1.." + MAX_RADIUS
                    + "); conservative near hold radius " + holdRadius);
        }
        if (fx - rd < Integer.MIN_VALUE / 16 || fz - rd < Integer.MIN_VALUE / 16
                || fx + rd > (Integer.MAX_VALUE - 16) / 16 || fz + rd > (Integer.MAX_VALUE - 16) / 16)
            return unavailable("vanilla view bounds outside supported block range");
        int newLeft = cx - rd, newNorth = cz - rd, newDiameter = rd * 2 + 1;
        if (left != newLeft || north != newNorth || diameter != newDiameter) {
            // Slots outside the live window are never queried below. Release their chunks now,
            // including when a smaller view moves without cycling through all 65x65 slots.
            for (int i = 0; i < SLOTS; i++) if (chunks[i] != null
                    && (chunkX[i] < newLeft || chunkX[i] >= newLeft + newDiameter
                    || chunkZ[i] < newNorth || chunkZ[i] >= newNorth + newDiameter)) clear(i);
        }
        left = newLeft; north = newNorth; diameter = newDiameter;
        count = ownedColumns = pendingColumns = fullScans = 0;
        try {
            if (!rendererReady()) return false;
            if (frame <= emptyUntil) {
                CombatPerfProbe.add(CombatPerfProbe.NEAR_SAVED, diameter * diameter);
                return true;
            }
            Arrays.fill(owned, false);
            boolean present = false;
            int saved = 0;
            long oldest = frame + 7;
            // Cached columns only compare the small packed heightmap and their required compiled sections.
            // At most 128 changed/new heightmaps decode all 256 surface columns in one frame.
            int candidates = diameter * diameter;
            boolean yieldCore = !backfill && DhGroundConfig.meshYieldLoaded();
            int centerSlotX = Math.floorMod(cx,SIDE), centerSlotZ = Math.floorMod(cz,SIDE);
            for (int i = 0; i < candidates; i++) {
                int x = cx + scanX[i], z = cz + scanZ[i];
                int sx = centerSlotX + scanX[i], sz = centerSlotZ + scanZ[i];
                int slot = (sx<0 ? sx+SIDE : sx>=SIDE ? sx-SIDE : sx)
                        + (sz<0 ? sz+SIDE : sz>=SIDE ? sz-SIDE : sz)*SIDE;
                long key = ((long) x << 32) | (z & 0xffffffffL);
                // Check the immediate 5x5 every frame. Cache only null outside it.
                // A chunk event invalidates a slot before the next query, even this frame.
                boolean cacheMiss = suspended || i >= 25;
                long revision = suspended || i >= 25 ? revisions.get(slot) : 0;
                if (cacheMiss && absentUntil[slot] >= frame && absentKey[slot] == key
                        && absentRevision[slot] == revision) {
                    oldest = Math.min(oldest, absentUntil[slot]);
                    saved++;
                    continue;
                }
                // Reuse only the reference. Still verify height bits and compiled sections on
                // every frame. Stagger the fallback lookup independently of event invalidation.
                LevelChunk chunk;
                int period = i < 169 ? 4 : 8;
                if (i >= 25 && chunks[slot] != null && chunkX[slot] == x && chunkZ[slot] == z
                        && foundFrame[slot] >= 0 && frame - foundFrame[slot] < period
                        && ((frame + slot) & (period - 1)) != 0 && foundRevision[slot] == revision) {
                    chunk=chunks[slot];
                    saved++;
                } else {
                    chunk=current.getChunkSource().getChunkNow(x,z);
                    foundFrame[slot]=frame;
                    foundRevision[slot]=revision;
                }
                absentUntil[slot] = -1;
                if (cacheMiss && chunk == null) {
                    absentRevision[slot] = revision;
                    absentKey[slot] = key;
                    // Stagger cold-window reprobes to avoid a full ring in one frame.
                    int lifetime = suspended ? 7 : i < 169 ? 1 : 3;
                    absentUntil[slot] = frame + lifetime - (lifetime > 1 ? (slot & 1) : 0);
                }
                if (chunk != null) present = true;
                if (chunk == null || chunk.isEmpty()) { clear(slot); continue; }
                if (chunks[slot] != chunk || chunkX[slot] != x || chunkZ[slot] != z) {
                    clear(slot); chunks[slot] = chunk; chunkX[slot] = x; chunkZ[slot] = z;
                }
                // These public 1.20.1 APIs read an existing map. Do not create or prime a missing one.
                if (!chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) { clearProof(slot); continue; }
                Heightmap map = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE);
                long[] raw = map.getRawData();
                if (raw == null || raw.length == 0 || raw.length > 256) { clearProof(slot); continue; }
                if (!Arrays.equals(raw, heights[slot])) {
                    // A height change on the SAME chunk object immediately revokes its previous ownership.
                    clearProof(slot);
                    if (fullScans == FULL_SCANS_PER_FRAME) { pendingColumns++; continue; }
                    fullScans++;
                    sections[slot] = surfaceSections(chunk);
                    heights[slot] = raw.clone();
                }
                // Only the immediate 5x5 is queried directly every frame. Leave the outer
                // view ring to the compiler even at small RD. Never infer a missing neighbour.
                boolean core = yieldCore && i < 25 && Math.abs(scanX[i]) < rd && Math.abs(scanZ[i]) < rd;
                if (ownsSurface(sections[slot], x, z, cy, rd, core, backfill)) {
                    owned[(z - north) * SIDE + x - left] = true;
                    ownedColumns++;
                }
            }
            if (ownedColumns != 0) compress();
            if (saved != 0) CombatPerfProbe.add(CombatPerfProbe.NEAR_SAVED, saved);
            emptyUntil = suspended && !present ? oldest : -1;
            supported = true;
            state = null; // Format this diagnostic only when requested.
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // A failed sampler may never leave last frame's positive ownership visible to the atlas.
            clearCache();
            return unavailable("vanilla surface proof unavailable: " + ex.getClass().getSimpleName());
        }
    }

    private static boolean rendererReady() throws ReflectiveOperationException {
        if (rendererType != renderer.getClass()) {
            try {
                Method method = renderer.getClass().getMethod("sodium$getWorldRenderer");
                sodiumRenderer = MethodHandles.lookup().unreflect(method)
                        .asType(MethodType.methodType(Object.class, LevelRenderer.class));
            } catch (NoSuchMethodException vanilla) { sodiumRenderer = null; }
            rendererType = renderer.getClass();
        }
        sodium = sodiumRenderer != null;
        if (sodium) {
            // Verified on official Embeddium 0.3.31: the overwritten public isChunkCompiled
            // uses sectionByPosition.get(SectionPos.asLong(x,y,z)), without vanilla's modulo alias.
            try {
                if ((Object) sodiumRenderer.invokeExact(renderer) == null)
                    return unavailable("Embeddium terrain renderer not initialized");
            } catch (Throwable failure) { throw lookupFailure(failure); }
            view = null;
            return true;
        }
        // Resolve once, in both production SRG and development namespaces. No accessor refmap required.
        if (terrainView == null) {
            Field field;
            try { field = LevelRenderer.class.getDeclaredField("f_109469_"); }
            catch (NoSuchFieldException dev) { field = LevelRenderer.class.getDeclaredField("viewArea"); }
            field.setAccessible(true);
            terrainView = MethodHandles.lookup().unreflectGetter(field);
        }
        if (terrainChunk == null) {
            Method method;
            try { method = ViewArea.class.getDeclaredMethod("m_110866_", BlockPos.class); }
            catch (NoSuchMethodException dev) {
                method = ViewArea.class.getDeclaredMethod("getRenderChunkAt", BlockPos.class);
            }
            method.setAccessible(true);
            terrainChunk = MethodHandles.lookup().unreflect(method);
        }
        try { view = (ViewArea) terrainView.invokeExact(renderer); }
        catch (Throwable failure) { throw lookupFailure(failure); }
        if (view == null) return unavailable("vanilla renderer has no current terrain view");
        return true;
    }

    private static ReflectiveOperationException lookupFailure(Throwable failure) {
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
        return new ReflectiveOperationException(failure);
    }

    private static boolean compiledAt(int x, int sy, int z) throws ReflectiveOperationException {
        pos.set(x << 4, sy << 4, z << 4);
        if (sodium) return renderer.isChunkCompiled(pos);
        ChunkRenderDispatcher.RenderChunk section;
        // Typed handles avoid a reflected varargs array for every candidate section.
        try { section = (ChunkRenderDispatcher.RenderChunk) terrainChunk.invokeExact(view, (BlockPos) pos); }
        catch (Throwable failure) { throw lookupFailure(failure); }
        // Vanilla's public isChunkCompiled only indexes a modulo slot. Confirm the slot's world origin first.
        return section != null && pos.equals(section.getOrigin())
                && section.getCompiledChunk() != ChunkRenderDispatcher.CompiledChunk.UNCOMPILED;
    }

    private static void clear(int slot) {
        chunks[slot] = null;
        clearProof(slot);
    }

    private static void clearProof(int slot) {
        heights[slot] = null; sections[slot] = null;
    }

    /** Pairs of section Y and surface area. One treetop must not outvote a whole cliff. */
    private static int[] surfaceSections(LevelChunk chunk) {
        int n = 0, min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight();
        int first = min >> 4;
        boolean fits = ((max - 1) >> 4) - first < Long.SIZE;
        long mask = 0L;
        if (fits) Arrays.fill(sectionCounts, 0);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            // Official 1.20.1 ChunkAccess#getHeight already returns getFirstAvailable() - 1.
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (y < min || y >= max) return EMPTY_SECTIONS;
            if (fits) {
                int offset = (y >> 4) - first;
                mask |= 1L << offset;
                sectionCounts[offset]++;
            } else sectionScratch[n++] = y >> 4;
        }
        // Preserve ascending checks and the original wide-dimension fallback.
        if (fits) {
            int[] result = new int[2 * Long.bitCount(mask)];
            for (int i = 0; mask != 0; mask &= mask - 1) {
                int offset = Long.numberOfTrailingZeros(mask);
                result[i++] = first + offset;
                result[i++] = sectionCounts[offset];
            }
            return result;
        }
        Arrays.sort(sectionScratch, 0, n);
        int unique = 1;
        for (int i = 1; i < n; i++) if (sectionScratch[i] != sectionScratch[i - 1]) unique++;
        int[] result = new int[2 * unique];
        for (int i = 0, at = 0; i < n;) {
            int start = i, sy = sectionScratch[i++];
            while (i < n && sectionScratch[i] == sy) i++;
            result[at++] = sy;
            result[at++] = i - start;
        }
        return result;
    }

    private static boolean ownsSurface(int[] surface, int x, int z, int cy, int rd, boolean core, boolean backfill)
            throws ReflectiveOperationException {
        int visible = 0, compiled = 0;
        for (int i = 0; i < surface.length; i += 2) {
            int sy = surface[i], area = surface[i + 1];
            if (Math.abs((long) cy - sy) > rd) {
                // In flight keep the full proof so a partial upload cannot punch a hole.
                if (backfill) return false;
                continue;
            }
            // All 256 heights were validated. Never yield on heights alone at high altitude.
            if (core) return true;
            visible += area;
            if (compiledAt(x, sy, z)) compiled += area;
            else if (backfill) return false;
        }
        return compiled * 2 > visible;
    }

    private static void compress() {
        Arrays.fill(prefix, 0);
        for (int z = 0; z < diameter; z++) {
            int row = 0;
            for (int x = 0; x < diameter; x++) {
                if (owned[z * SIDE + x]) row++;
                prefix[(z + 1) * PREFIX_SIDE + x + 1] = prefix[z * PREFIX_SIDE + x + 1] + row;
            }
        }
        // A view at most 65 columns wide intersects at most four globally aligned 128-column roots.
        int x0 = Math.floorDiv(left, 128) * 128, z0 = Math.floorDiv(north, 128) * 128;
        for (int z = z0; z < north + diameter; z += 128)
            for (int x = x0; x < left + diameter; x += 128) collect(x, z, 128);
    }

    private static void collect(int x, int z, int width) {
        int x0 = Math.max(x, left), z0 = Math.max(z, north);
        int x1 = Math.min(x + width, left + diameter), z1 = Math.min(z + width, north + diameter);
        if (x0 >= x1 || z0 >= z1) return;
        int lx = x0 - left, lz = z0 - north, rx = x1 - left, rz = z1 - north;
        int present = prefix[rz * PREFIX_SIDE + rx] - prefix[lz * PREFIX_SIDE + rx]
                - prefix[rz * PREFIX_SIDE + lx] + prefix[lz * PREFIX_SIDE + lx];
        if (present == 0) return;
        if (x0 == x && z0 == z && x1 - x == width && z1 - z == width && present == width * width) {
            int at = count++ * 3;
            rectangles[at] = x * 16; rectangles[at + 1] = z * 16; rectangles[at + 2] = width * 16;
            return;
        }
        int half = width >> 1;
        collect(x, z, half); collect(x + half, z, half);
        collect(x, z + half, half); collect(x + half, z + half, half);
    }

    private static boolean unavailable(String reason) {
        count = ownedColumns = pendingColumns = fullScans = 0;
        supported = false; state = reason;
        return false;
    }

    static boolean available() { return supported; }
    static int count() { return supported ? count : 0; }
    static void copyRectangles(int[] target, int offset) { System.arraycopy(rectangles, 0, target, offset, count() * 3); }
    static String status() {
        if (state != null) return state;
        return (sodium ? "Embeddium" : "vanilla") + " " + ownedColumns + " owned columns / " + count + " rectangles; "
                + pendingColumns + " awaiting full surface proof; " + fullScans + " heightmaps scanned; radius " + radius;
    }
}
