package com.yourname.radaraddon.heliircm;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.LoadedChunkScan;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-only, loaded-block lookup for the exact ship currently tracked by a seeker. */
public final class HeliIrcmService {
    private static final Map<ServerLevel, HeliIrcmLevelCache> CACHE = Collections.synchronizedMap(new IdentityHashMap<>());
    private HeliIrcmService() {}

    public static Vec3 offsetAim(ServerLevel level, long targetShipId, UUID missileId,
                                 Vec3 missileWorldPos, Vec3 realAim) {
        return offsetAim(level, targetShipId, missileId, missileWorldPos, realAim, null);
    }

    /** The original aim-only overload has no dispensing side effects. Velocity is in blocks/tick. */
    public static Vec3 offsetAim(ServerLevel level, long targetShipId, UUID missileId,
                                 Vec3 missileWorldPos, Vec3 realAim, Vec3 missileVelocity) {
        // FakeLevel must fail before time, chunks, dimensions or ship lookup are touched.
        if (!VsPhysics.isLiveLevel(level) || targetShipId <= 0 || missileId == null
                || !finite(missileWorldPos) || !finite(realAim)) return realAim;
        Object ship = VsPhysics.loadedShipById(level, targetShipId);
        if (ship == null || VsPhysics.shipId(ship) != targetShipId) return realAim;
        Level yard = VsPhysics.shipLevel(level, ship);
        if (!(yard instanceof ServerLevel source) || !VsPhysics.isLiveLevel(source)) return realAim;
        Vec3 missileLocal = VsPhysics.pointToLocal(ship, missileWorldPos, false);
        if (!finite(missileLocal)) return realAim;
        HeliIrcmLevelCache cache = CACHE.computeIfAbsent(level, ignored -> new HeliIrcmLevelCache());
        long tick = level.getGameTime();
        List<BlockPos> positions;
        synchronized (cache) {
            if (cache.tick != tick) { cache.positions.clear(); cache.tick = tick; }
            positions = cache.positions.computeIfAbsent(targetShipId, ignored -> scan(source, ship, targetShipId));
        }
        boolean inRange = false;
        for (BlockPos pos : positions) {
            LevelChunk chunk = source.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) continue;
            BlockState state = chunk.getBlockState(pos);
            if (!isPod(state) || VsPhysics.shipId(VsPhysics.shipAt(source, pos)) != targetShipId) continue;
            Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
            boolean head = state.is(HeliIrcmRegistry.POD.get());
            boolean left = state.is(HeliIrcmRegistry.WINGTIP_LEFT.get());
            Vec3 origin = head
                    ? rotate(new Vec3(HeliIrcmGeometry.PITCH_X, HeliIrcmGeometry.PITCH_Y, HeliIrcmGeometry.PITCH_Z), facing)
                        .add(pos.getX() + .5, pos.getY() + .27, pos.getZ() + .5)
                    : rotate(new Vec3(left ? -.34 : .34, .2, 0), facing)
                        .add(pos.getX() + .5, pos.getY() + .30, pos.getZ() + .5);
            Vec3 worldOrigin = VsPhysics.pointToWorld(ship, origin, false);
            if (!finite(worldOrigin) || missileWorldPos.distanceToSqr(worldOrigin)
                    > HeliIrcmMath.RANGE * HeliIrcmMath.RANGE) continue;
            inRange = true;
            Vec3 outward = head ? new Vec3(0, -1, 0) : rotate(new Vec3(left ? -1 : 1, 0, 0), facing);
            if (HeliIrcmMath.covers(head ? HeliIrcmMath.POD : HeliIrcmMath.WINGTIP,
                    origin, missileLocal, outward)) {
                if (finite(missileVelocity)) {
                    Vec3 localKick = outward.add(rotate(new Vec3(0, -.2, .15), facing));
                    HeliIrcmAutoDispense.sample(level, tick, targetShipId, ship, missileId,
                            missileWorldPos, missileVelocity, worldOrigin, localKick);
                }
                // One valid device contributes once; additional devices never sum strength.
                return HeliIrcmMath.offsetAim(missileId, missileWorldPos, realAim);
            }
        }
        if (inRange && finite(missileVelocity)) {
            HeliIrcmAutoDispense.sample(level, tick, targetShipId, ship, missileId,
                    missileWorldPos, missileVelocity, null, null);
        }
        return realAim;
    }

    private static List<BlockPos> scan(ServerLevel level, Object ship, long shipId) {
        AABB box = VsPhysics.localBounds(ship);
        if (box == null || !boundsFinite(box)) return List.of();
        int minX = (int) Math.floor(box.minX), maxX = (int) Math.floor(box.maxX);
        int minZ = (int) Math.floor(box.minZ), maxZ = (int) Math.floor(box.maxZ);
        int minY = Math.max(level.getMinBuildHeight(), (int) Math.floor(box.minY));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, (int) Math.floor(box.maxY));
        if (minY > maxY) return List.of();
        List<BlockPos> found = new ArrayList<>();
        // VS bounds may have an inclusive integer maximum. Identity is checked per block.
        // Iterate the loaded index, not every empty coordinate in a potentially huge ship bounds.
        boolean complete = LoadedChunkScan.forEachLoadedChunk(level, chunk -> {
                int cx = chunk.getPos().x, cz = chunk.getPos().z;
                if (cx < (minX >> 4) || cx > (maxX >> 4) || cz < (minZ >> 4) || cz > (maxZ >> 4)) return;
                for (int sy = minY >> 4; sy <= (maxY >> 4); sy++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (section == null || section.hasOnlyAir() || !section.maybeHas(HeliIrcmService::isPod)) continue;
                    for (int y = Math.max(minY, sy << 4); y <= Math.min(maxY, (sy << 4) + 15); y++) {
                        for (int z = Math.max(minZ, cz << 4); z <= Math.min(maxZ, (cz << 4) + 15); z++) {
                            for (int x = Math.max(minX, cx << 4); x <= Math.min(maxX, (cx << 4) + 15); x++) {
                                if (!isPod(section.getBlockState(x & 15, y & 15, z & 15))) continue;
                                BlockPos pos = new BlockPos(x, y, z);
                                if (VsPhysics.shipId(VsPhysics.shipAt(level, pos)) == shipId) found.add(pos);
                            }
                        }
                    }
                }
        });
        return complete ? List.copyOf(found) : List.of();
    }

    private static boolean isPod(BlockState state) {
        return state.is(HeliIrcmRegistry.POD.get()) || state.is(HeliIrcmRegistry.WINGTIP_LEFT.get())
                || state.is(HeliIrcmRegistry.WINGTIP_RIGHT.get());
    }

    private static Vec3 rotate(Vec3 vector, Direction facing) {
        // Exact quarter-turns match the renderer's 180 - facing.toYRot(), without seam rounding.
        return switch (facing) {
            case NORTH -> vector;
            case EAST -> new Vec3(-vector.z, vector.y, vector.x);
            case SOUTH -> new Vec3(-vector.x, vector.y, -vector.z);
            case WEST -> new Vec3(vector.z, vector.y, -vector.x);
            default -> vector;
        };
    }

    static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean boundsFinite(AABB box) {
        return finite(new Vec3(box.minX, box.minY, box.minZ)) && finite(new Vec3(box.maxX, box.maxY, box.maxZ))
                && box.minX > Integer.MIN_VALUE && box.maxX < Integer.MAX_VALUE
                && box.minY > Integer.MIN_VALUE && box.maxY < Integer.MAX_VALUE
                && box.minZ > Integer.MIN_VALUE && box.maxZ < Integer.MAX_VALUE;
    }

    public static void clear(Level level) { CACHE.remove(level); }
    public static void clearAll() { CACHE.clear(); }
}
