package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Main-thread terrain boundary for logical ammunition. Only loaded chunks are exact.
 * Explicit far-flight queries may advance through approximate clear corridors. Approximate
 * ceilings never authorize an impact. No generator calls or disk reads on this thread.
 */
public final class AmmoTerrainProvider {
    private static final int MAX_PATH_CHUNKS = 256;
    private static final int MAX_SNAPSHOTS = 1024;
    private static final int CAPTURES_PER_TICK = 64;
    private static final long SNAPSHOT_MAX_AGE = 200;
    private static final Map<ServerLevel, TerrainCache> CACHES = new IdentityHashMap<>();

    private AmmoTerrainProvider() {}

    public static TerrainResult query(ServerLevel level, Vec3 from, Vec3 to, long skipShipId) {
        return query(level, from, to, skipShipId, false, null, false, false);
    }

    /** Far corridors may advance above a documented approximate ceiling; events still need exact data. */
    public static TerrainResult queryFlight(ServerLevel level, Vec3 from, Vec3 to, long skipShipId,
                                            boolean allowApproximate, List<WorldShipRayTarget> ships) {
        return query(level, from, to, skipShipId, allowApproximate, ships, false, false);
    }

    public static TerrainResult queryChunkFree(ServerLevel level, Vec3 from, Vec3 to, long skipShipId,
                                                boolean allowApproximate, List<WorldShipRayTarget> ships) {
        return queryChunkFree(level, from, to, skipShipId, allowApproximate, ships, false);
    }

    public static TerrainResult queryChunkFree(ServerLevel level, Vec3 from, Vec3 to, long skipShipId,
                                              boolean allowApproximate, List<WorldShipRayTarget> ships, boolean combatFlight) {
        return query(level, from, to, skipShipId, allowApproximate, ships, true, combatFlight);
    }

    private static TerrainResult query(ServerLevel level, Vec3 from, Vec3 to, long skipShipId,
                                        boolean allowApproximate, List<WorldShipRayTarget> ships, boolean chunkFree, boolean combatFlight) {
        if (level == null || !finite(from) || !finite(to)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return new TerrainResult(TerrainConfidence.UNKNOWN, null,
                    finite(from) ? from : Vec3.ZERO, List.of());
        }
        requireThread(level);
        if (Math.abs(from.x) > 3.0e7 || Math.abs(from.z) > 3.0e7
                || Math.abs(to.x) > 3.0e7 || Math.abs(to.z) > 3.0e7) {
            return new TerrainResult(TerrainConfidence.UNKNOWN, null, from, List.of());
        }
        // Compatibility queries derive blocks/second from one 1/80-second substep.
        if (ships == null && AmmoBaseHeightService.enabled()) {
            AmmoBaseHeightService.prefetch(level, from, new Vec3(
                    (to.x - from.x) * 80.0, (to.y - from.y) * 80.0, (to.z - from.z) * 80.0));
        }
        TerrainCache cache = CACHES.computeIfAbsent(level, unused -> new TerrainCache());
        long now = level.getGameTime();
        if (cache.tick != now) { cache.tick = now; cache.samples = 0; }
        double dx = to.x - from.x, dz = to.z - from.z;
        int cx = chunk(from.x), cz = chunk(from.z);
        int sx = Double.compare(dx, 0), sz = Double.compare(dz, 0);
        double tx = boundary(from.x, dx, cx, sx), tz = boundary(from.z, dz, cz, sz);
        double dtx = sx == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dx);
        double dtz = sz == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dz);
        double entered = 0, knownUntil = 1;
        boolean approximate = false, unknown = false, complete = false;
        Vec3 surfaceContact = null;
        TerrainWaitReason reason = TerrainWaitReason.NONE;
        List<ChunkPos> required = new ArrayList<>();
        for (int n = 0; n < MAX_PATH_CHUNKS; n++) {
            double exited = Math.min(1.0, Math.min(tx, tz));
            double lowY = Math.min(from.y + (to.y - from.y) * entered,
                    from.y + (to.y - from.y) * exited);
            int coverage = flightCoverage(level, cache, cx, cz, lowY, now, ships != null, chunkFree, combatFlight);
            if (coverage == 6) {
                if (reason != TerrainWaitReason.NONE) { complete = true; break; }
                int ceiling = AmmoBaseHeightService.lookupChunkFree(level,cx,cz).maxHeight();
                double vertical = to.y - from.y;
                double contact = vertical < 0 ? (ceiling - from.y) / vertical : entered;
                knownUntil = Math.max(entered, Math.min(exited, contact));
                Vec3 at = from.lerp(to, knownUntil);
                surfaceContact = new Vec3(at.x, ceiling, at.z);
                approximate = complete = true;
                break;
            }
            if (coverage != 0) {
                approximate |= coverage == 1 || coverage == 3 || coverage == 5;
                boolean usable = coverage == 5 || (allowApproximate && (coverage == 1 || coverage == 3));
                if (!usable) {
                    knownUntil = Math.min(knownUntil, entered);
                    required.add(new ChunkPos(cx, cz));
                    reason = coverage == 2 ? TerrainWaitReason.NO_DATA : TerrainWaitReason.PRECISE_REGION;
                }
                unknown |= coverage == 2 || coverage == 4;
                if (unknown) break;
            }
            if (entered >= 1.0 || (exited >= 1.0 && tx > 1.0 && tz > 1.0)) {
                complete = true;
                break;
            }
            boolean crossX = tx <= tz, crossZ = tz <= tx;
            if (crossX && crossZ && sx != 0 && sz != 0) {
                // A corner crossing touches two side chunks too. Missing either is not air.
                for (int side = 0; side < 2; side++) {
                    int sideX = cx + (side == 0 ? sx : 0);
                    int sideZ = cz + (side == 1 ? sz : 0);
                    int c = flightCoverage(level, cache, sideX, sideZ,
                            from.y + (to.y - from.y) * exited, now, ships != null, chunkFree, combatFlight);
                    if (c == 6) {
                        if (reason != TerrainWaitReason.NONE) break;
                        int ceiling = AmmoBaseHeightService.lookupChunkFree(level,sideX,sideZ).maxHeight();
                        Vec3 at = from.lerp(to,exited);
                        surfaceContact = new Vec3(at.x,ceiling,at.z);
                        knownUntil = exited;
                        approximate = complete = true;
                        break;
                    }
                    if (c != 0) {
                        approximate |= c == 1 || c == 3 || c == 5;
                        if (c != 5 && !(allowApproximate && (c == 1 || c == 3))) {
                            knownUntil = Math.min(knownUntil, exited);
                            required.add(new ChunkPos(sideX, sideZ));
                            reason = c == 2 ? TerrainWaitReason.NO_DATA : TerrainWaitReason.PRECISE_REGION;
                        }
                        unknown |= c == 2 || c == 4;
                    }
                }
                if (unknown || surfaceContact != null) break;
            }
            if (crossX) { cx += sx; tx += dtx; }
            if (crossZ) { cz += sz; tz += dtz; }
            entered = exited;
        }
        if (!complete && !unknown) {
            unknown = true;
            reason = TerrainWaitReason.NO_DATA;
            knownUntil = Math.min(knownUntil, entered);
            if (required.isEmpty()) required.add(new ChunkPos(cx, cz));
        }
        // The complete known prefix still gets true world/ship voxel collision, including near hits.
        Vec3 knownEnd = from.lerp(to, Math.max(0, Math.min(1, knownUntil)));
        Vec3 fluidEntry = null;
        boolean endInFluid = false;
        if (from.distanceToSqr(knownEnd) > 1.0e-12 || (complete && !approximate)) {
            WorldShipRayHit hit;
            if (ships == null) hit = WorldShipRayClip.clip(level, from, knownEnd, skipShipId);
            else {
                var checked = WorldShipRayClip.clipMunition(level, from, knownEnd, skipShipId, ships);
                if (!checked.complete()) return new TerrainResult(TerrainConfidence.UNKNOWN, null,
                        checked.knownEnd(), List.of(), TerrainWaitReason.SHIP_GEOMETRY, null, false);
                hit = checked.hit();
                Vec3 end = hit != null && !hit.miss() ? hit.location() : knownEnd;
                var fluid = WorldShipRayClip.clipFluid(level, from, end);
                if (fluid != null) fluidEntry = fluid.getLocation();
                BlockPos p = BlockPos.containing(end);
                LevelChunk c = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (c != null) {
                    var f = c.getFluidState(p);
                    endInFluid = !f.isEmpty() && end.y < p.getY() + f.getHeight(level, p);
                }
            }
            if (hit != null && !hit.miss()) {
                return new TerrainResult(TerrainConfidence.EXACT, hit, hit.location(), List.of(),
                        TerrainWaitReason.NONE, fluidEntry, endInFluid);
            }
        }
        if (unknown) return new TerrainResult(TerrainConfidence.UNKNOWN, null, knownEnd, required, reason, fluidEntry, endInFluid);
        if (surfaceContact != null) return new TerrainResult(TerrainConfidence.APPROXIMATE, null,
                surfaceContact, List.of(), TerrainWaitReason.UNGENERATED_SURFACE, fluidEntry, endInFluid);
        if (approximate) return new TerrainResult(TerrainConfidence.APPROXIMATE, null, knownEnd, required, reason, fluidEntry, endInFluid);
        return new TerrainResult(TerrainConfidence.EXACT, null, to, List.of(), TerrainWaitReason.NONE, fluidEntry, endInFluid);
    }

    // 5 means flight through a confirmed ungenerated column. It never authorizes block damage.
    private static int flightCoverage(ServerLevel level, TerrainCache cache, int x, int z,
                                      double lowY, long now, boolean flight, boolean chunkFree, boolean combatFlight) {
        // No world block can intersect this segment. query() still clips against loaded VS hull voxels,
        // and collide() still checks entities and campaign hitboxes.
        if (combatFlight && lowY >= level.getMaxBuildHeight()) return 0;
        int state = coverage(level, cache, x, z, lowY, now, flight);
        if (!chunkFree || (state != 2 && state != 3 && state != 4)
                || !com.yourname.radaraddon.world.ChunkDemand.ungeneratedForFlight(level, x, z)) return state;
        AmmoHeightSample surface = AmmoBaseHeightService.lookupChunkFree(level, x, z);
        if (surface == null) {
            AmmoBaseHeightService.offer(level, x, z);
            // A combat sweep below the build ceiling must wait for the surface sample before it can pass.
            return combatFlight ? 2 : 5;
        }
        return lowY > surface.maxHeight() ? 5 : 6;
    }

    /** 0 exact loaded; 1 cached conservative ceiling only; 2 unavailable. */
    private static int coverage(ServerLevel level, TerrainCache cache, int cx, int cz,
                                double lowY, long now, boolean flight) {
        LevelChunk loaded = level.getChunkSource().getChunkNow(cx, cz);
        long key = ChunkPos.asLong(cx, cz);
        if (loaded != null) {
            TerrainChunkSnapshot old = cache.chunks.get(key);
            if ((old == null || now - old.tick() >= 20) && cache.samples < CAPTURES_PER_TICK) {
                int ceiling = level.getMinBuildHeight();
                LevelChunkSection[] sections = loaded.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i] != null && !sections[i].hasOnlyAir()) {
                        ceiling = level.getMinBuildHeight() + (i + 1) * 16;
                    }
                }
                cache.chunks.put(key, new TerrainChunkSnapshot(now, ceiling));
                cache.samples++;
                while (cache.chunks.size() > MAX_SNAPSHOTS) {
                    cache.chunks.remove(cache.chunks.keySet().iterator().next());
                }
            }
            return 0;
        }
        TerrainChunkSnapshot old = cache.chunks.get(key);
        if (old != null && now - old.tick() >= 0 && now - old.tick() <= SNAPSHOT_MAX_AGE) {
            if (lowY > old.occupiedCeiling() + (flight ? 8.0 : 2.0)) return 1;
            if (flight) return 4;
        }
        if (flight) {
            AmmoHeightSample base = AmmoBaseHeightService.lookup(level, cx, cz);
            if (base != null) return lowY > base.maxHeight() + 32.0 ? 3 : 4;
        }
        return 2;
    }

    /** Preparation uses the same confidence rules but does not perform a voxel/world ray. */
    public static boolean needsPrecisePreparation(ServerLevel level, Vec3 point, boolean allowApproximate) {
        TerrainCache cache = CACHES.computeIfAbsent(level, unused -> new TerrainCache());
        long now = level.getGameTime();
        if (cache.tick != now) { cache.tick = now; cache.samples = 0; }
        int state = coverage(level, cache, chunk(point.x), chunk(point.z), point.y, now, true);
        if (state == 0) return !allowApproximate; // Near entity queries also need entity ticking readiness.
        if (!allowApproximate || state == 4) return true;
        return state == 2 && !AmmoBaseHeightService.supported(level);
    }

    public static void clear(ServerLevel level) {
        CACHES.remove(level);
        AmmoBaseHeightService.discard(level);
    }
    /** Call before unloading a chunk: stale observed ceilings must not survive an unobserved edit. */
    public static void invalidate(ServerLevel level, int chunkX, int chunkZ) {
        requireThread(level);
        TerrainCache cache = CACHES.get(level);
        if (cache != null) cache.chunks.remove(ChunkPos.asLong(chunkX, chunkZ));
    }
    /** Final loaded snapshot includes edits made since the periodic observation. */
    public static void rememberUnloading(ServerLevel level, LevelChunk chunk) {
        requireThread(level);
        TerrainCache cache=CACHES.get(level);
        if(cache==null)return;
        int ceiling=level.getMinBuildHeight();
        LevelChunkSection[] sections=chunk.getSections();
        for(int i=0;i<sections.length;i++)if(sections[i]!=null&&!sections[i].hasOnlyAir())
            ceiling=level.getMinBuildHeight()+(i+1)*16;
        cache.chunks.put(chunk.getPos().toLong(),new TerrainChunkSnapshot(level.getGameTime(),ceiling));
        while(cache.chunks.size()>MAX_SNAPSHOTS)cache.chunks.remove(cache.chunks.keySet().iterator().next());
    }
    public static void clearAll() {
        CACHES.clear();
        AmmoBaseHeightService.discardAll();
    }
    public static int cachedChunks(ServerLevel level) {
        TerrainCache cache = CACHES.get(level);
        return cache == null ? 0 : cache.chunks.size();
    }

    static void requireThread(ServerLevel level) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Logical munition terrain/leases require the server thread");
        }
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
    private static int chunk(double p) { return ((int) Math.floor(p)) >> 4; }
    private static double boundary(double p, double delta, int c, int step) {
        if (step == 0) return Double.POSITIVE_INFINITY;
        return Math.max(0, (((step > 0 ? c + 1 : c) * 16.0) - p) / delta);
    }
}
