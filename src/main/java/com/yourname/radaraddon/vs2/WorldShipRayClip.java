package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.munitions.WeaponSolids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.List;

/**
 * 自写世界射线，避开 VS {@code RaycastUtils.clipIncludeShips}。
 * <p>
 * TAOV 作者口径：方块自己 DDA clip；船上不要步进，先用射线盒缩小候选，
 * 千万不要每一步都问「这里有没有船」。
 * <p>
 * 世界 AABB 只做粗筛。命中必须是船坞碰撞体素，不能停在 VS 实体空盒子面上
 * （激光/炸弹否则会在 AABB 边缘来回晃）。
 */
public final class WorldShipRayClip {

    private WorldShipRayClip() {}

    /** Strict logical-ammunition path. Other weapons keep the existing clip contract. */
    public static WorldShipRayCheck clipMunition(Level level, Vec3 from, Vec3 to,
                                                long skipShipId, List<WorldShipRayTarget> ships) {
        WorldShipRayHit best = clipWorld(level, from, to);
        double missingSq = Double.POSITIVE_INFINITY;
        Vec3 missingAt = to;
        AABB search = new AABB(from, to).inflate(.25);
        for (WorldShipRayTarget target : ships) {
            if (target.id() == skipShipId) continue;
            if (target.bounds() == null) {
                missingSq = 0; missingAt = from; continue;
            }
            if (!broadphase(from, to, search, target.bounds())) continue;
            Object ship = target.ship();
            Vec3 a = VS2ReflectionHelper.worldPosToShipyard(ship, from.x, from.y, from.z);
            Vec3 b = VS2ReflectionHelper.worldPosToShipyard(ship, to.x, to.y, to.z);
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            Level yl = yardLevel(level, ship);
            Vec3[] segment = a == null || b == null || yard == null ? null : clipSegmentToBox(a, b, yard);
            // A valid empty broadphase volume can miss; a missing transform cannot.
            boolean unavailable = a == null || b == null || yard == null || yl == null;
            if (!unavailable && segment == null) continue;
            if (unavailable || !loadedColumns(yl, segment[0], segment[1])) {
                Vec3 entry = target.bounds().inflate(.05).contains(from) ? from
                        : target.bounds().inflate(.05).clip(from, to).orElse(from);
                double d = from.distanceToSqr(entry);
                if (d < missingSq) { missingSq = d; missingAt = entry; }
                continue;
            }
            BlockHitResult voxel = clipBlocks(yl, segment[0], segment[1]);
            if (voxel == null || voxel.getType() == HitResult.Type.MISS) continue;
            Vec3 p = voxel.getLocation();
            Vec3 worldHit = VS2ReflectionHelper.shipyardPosToWorld(ship, p.x, p.y, p.z);
            if (worldHit == null) { missingSq = 0; missingAt = from; continue; }
            if (best.miss() || from.distanceToSqr(worldHit) < from.distanceToSqr(best.location()))
                best = new WorldShipRayHit(worldHit, WorldShipRayKind.SHIP, target.id(), voxel.getBlockPos());
        }
        boolean complete = missingSq == Double.POSITIVE_INFINITY
                || (!best.miss() && from.distanceToSqr(best.location()) < missingSq);
        return new WorldShipRayCheck(best, complete, complete ? best.location() : missingAt);
    }

    /** Readiness only: no shipyard tickets, no terrain generation. Includes corner-touch columns. */
    private static boolean loadedColumns(Level level, Vec3 from, Vec3 to) {
        if (!ShipRayQuery.active()) {
            try (ShipRayQuery ignored = ShipRayQuery.open()) {
                return loadedColumns(level, from, to);
            }
        }
        double dx = to.x - from.x, dz = to.z - from.z;
        int x = Mth.floor(from.x) >> 4, z = Mth.floor(from.z) >> 4;
        int sx = Double.compare(dx, 0), sz = Double.compare(dz, 0);
        double tx = sectionT(from.x, dx, x << 4, sx), tz = sectionT(from.z, dz, z << 4, sz);
        double dtx = sectionDelta(dx, sx), dtz = sectionDelta(dz, sz);
        for (int n = 0; n < 1024; n++) {
            if (loadedChunk(level, x, z) == null) return false;
            double next = Math.min(tx, tz);
            if (next > 1) return true;
            boolean crossX = tx <= tz, crossZ = tz <= tx;
            if (crossX && crossZ && sx != 0 && sz != 0
                    && (loadedChunk(level, x + sx, z) == null || loadedChunk(level, x, z + sz) == null)) return false;
            if (crossX) { x += sx; tx += dtx; }
            if (crossZ) { z += sz; tz += dtz; }
        }
        return false;
    }

    /** Nearest loaded fluid surface, including flowing/waterlogged block shapes. */
    public static BlockHitResult clipFluid(Level level, Vec3 from, Vec3 to) {
        if (!ShipRayQuery.active()) {
            try (ShipRayQuery ignored = ShipRayQuery.open()) {
                return clipFluid(level, from, to);
            }
        }
        return BlockGetter.traverseBlocks(from, to, Boolean.TRUE, (unused, pos) -> {
            LevelChunk chunk = loadedChunk(level, pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return null;
            if (!sectionMayHaveFluid(chunk, pos.getY())) return null;
            var fluid = chunk.getFluidState(pos);
            if (fluid.isEmpty()) return null;
            return fluid.getShape(level, pos).clip(from, to, pos);
        }, unused -> null);
    }

    /** 未命中时返回 {@code to}（与原版 miss 落点一致）。 */
    public static Vec3 hitOrEnd(Level level, Vec3 from, Vec3 to, long skipShipId) {
        return clip(level, from, to, skipShipId).location();
    }

    public static WorldShipRayHit clip(Level level, Vec3 from, Vec3 to, long skipShipId) {
        WorldShipRayHit best = clipWorld(level, from, to);
        if (level == null || from == null || to == null || best == null) {
            return best;
        }
        Vec3 limit = best.location();
        AABB search = new AABB(from, limit).inflate(0.25);
        WorldShipRayHit shipHit = clipShipsVoxels(level, from, limit, search, skipShipId);
        if (shipHit != null && !shipHit.miss()) {
            double d = from.distanceToSqr(shipHit.location());
            if (d < from.distanceToSqr(limit)) {
                best = shipHit;
            }
        }
        return best;
    }

    /**
     * 只测船（LANCE 远射，TK-015 规则 2）：沿 from→to 测所有已加载的船（跳过 skipShipId），不看世界地形、不加载区块。
     * 船对象已加载不代表船坞方块已驻留；只读已经完成的船坞区块。
     * 中间世界区块不影响坐标变换，但缺少船坞体素时不能把包围盒当作命中。未命中返回 null。
     */
    @Nullable
    public static WorldShipRayHit clipShips(Level level, Vec3 from, Vec3 to, long skipShipId) {
        if (level == null || from == null || to == null || from.distanceToSqr(to) < 1.0e-12) return null;
        WorldShipRayHit hit = clipShipsVoxels(level, from, to, new AABB(from, to).inflate(0.25), skipShipId);
        return hit == null || hit.miss() ? null : hit;
    }

    /**
     * 只对指定且已加载的船做船坞体素 DDA；不会遍历其它船，也不会加载区块。
     */
    @Nullable
    public static WorldShipRayHit clipShip(Level level, long shipId, Vec3 worldFrom, Vec3 worldTo) {
        if (level == null || worldFrom == null || worldTo == null || shipId == 0L || shipId == -1L
                || !VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return null;
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return null;
        return clipOneShipVoxels(level, worldFrom, worldTo, ship, shipId);
    }

    /**
     * A real loaded ship voxel, preserving its hit face for contact weapons. The location is in world space;
     * BlockPos and Direction remain in the ship's local frame. No match returns null, and no chunks are loaded.
     */
    @Nullable
    public static BlockHitResult clipShipBlock(Level level, long shipId, Vec3 worldFrom, Vec3 worldTo) {
        if (level == null || worldFrom == null || worldTo == null || shipId == 0L || shipId == -1L
                || !VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return null;
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null || VsPhysics.knownElsewhere(level, ship)) return null;
        return clipOneShipBlock(level, worldFrom, worldTo, ship);
    }

    /**
     * 船坞坐标版指定船 DDA，供稳定锚点候选射线使用。
     */
    @Nullable
    public static WorldShipRayHit clipShipyard(Level level, long shipId, Vec3 yardFrom, Vec3 yardTo) {
        if (level == null || yardFrom == null || yardTo == null || shipId == 0L || shipId == -1L
                || !VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return null;
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return null;
        Vec3[] seg = clipSegmentToBox(yardFrom, yardTo, yard);
        if (seg == null || seg[0].distanceToSqr(seg[1]) < 1.0e-12) return null;
        Level yardLevel = yardLevel(level, ship);
        if (yardLevel == null) return null;
        BlockHitResult voxel = clipBlocks(yardLevel, seg[0], seg[1]);
        if (voxel == null || voxel.getType() == HitResult.Type.MISS) return null;
        Vec3 yl = voxel.getLocation();
        Vec3 worldHit = VS2ReflectionHelper.shipyardPosToWorld(ship, yl.x, yl.y, yl.z);
        if (worldHit == null) return null;
        return new WorldShipRayHit(worldHit, WorldShipRayKind.SHIP, shipId, voxel.getBlockPos());
    }

    /**
     * 从上往下打指定船第一格实心甲板/舱面。GPS 锁舰用，避免 AABB 顶面当落点。
     */
    @Nullable
    public static Vec3 firstVoxelOnShip(Level level, long shipId) {
        if (level == null || shipId == 0L || shipId == -1L) return null;
        if (!VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return null;
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return null;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        Vec3 c = VS2ReflectionHelper.getShipPos(ship);
        if (c == null) return null;
        double top = box != null ? box.maxY + 4.0 : c.y + 48.0;
        double bot = box != null ? box.minY - 1.0 : c.y - 48.0;
        double[] ox = {0, 8, -8, 0, 0, 16, -16};
        double[] oz = {0, 0, 0, 8, -8, 0, 0};
        Vec3 best = null;
        double bestY = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < ox.length; i++) {
            Vec3 from = new Vec3(c.x + ox[i], top, c.z + oz[i]);
            Vec3 to = new Vec3(c.x + ox[i], bot, c.z + oz[i]);
            WorldShipRayHit hit = clipShip(level, shipId, from, to);
            if (hit == null || hit.miss() || hit.kind() != WorldShipRayKind.SHIP) continue;
            if (hit.shipId() != shipId) continue;
            if (hit.location().y > bestY) {
                bestY = hit.location().y;
                best = hit.location();
            }
        }
        return best;
    }

    /** 只打世界方块，不扫全表舰 AABB。近防打弹药用这个，避免每发扫全服船。 */
    public static WorldShipRayHit clipWorld(Level level, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null) {
            Vec3 p = to != null ? to : Vec3.ZERO;
            return new WorldShipRayHit(p, WorldShipRayKind.MISS, 0L, BlockPos.containing(p));
        }
        if (from.distanceToSqr(to) < 1.0e-12) {
            return new WorldShipRayHit(to, WorldShipRayKind.MISS, 0L, BlockPos.containing(to));
        }
        BlockHitResult ground = clipBlocks(level, from, to);
        boolean groundHit = ground != null && ground.getType() != HitResult.Type.MISS;
        Vec3 limit = groundHit ? ground.getLocation() : to;
        return groundHit
                ? new WorldShipRayHit(limit, WorldShipRayKind.BLOCK, 0L, ground.getBlockPos())
                : new WorldShipRayHit(to, WorldShipRayKind.MISS, 0L, BlockPos.containing(to));
    }

    /** Loaded world blocks only, with the actual collision face. No match returns null. */
    @Nullable
    public static BlockHitResult clipWorldBlock(Level level, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null || from.distanceToSqr(to) < 1.0e-12) return null;
        BlockHitResult hit = clipBlocks(level, from, to);
        return hit == null || hit.getType() == HitResult.Type.MISS ? null : hit;
    }

    /**
     * 先按 16 格的区块段走。段里只有空气或液体就跳过；有可能碰撞的段仍逐格
     * {@link BlockGetter#traverseBlocks}。未加载区块当空气，不调用 {@code Level.clip}。
     * 假世界不走分段，避免去问游戏时间或把区块拉进来。
     */
    private static BlockHitResult clipBlocks(Level level, Vec3 from, Vec3 to) {
        if (!ShipRayQuery.active()) {
            try (ShipRayQuery ignored = ShipRayQuery.open()) {
                return clipBlocks(level, from, to);
            }
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return clipBlocksDirect(level, from, to, from, to);
        }
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        if (dx * dx + dy * dy + dz * dz < 1.0e-12) {
            return clipBlocksDirect(level, from, to, from, to);
        }
        int minY = level.getMinBuildHeight();
        int cx = Mth.floor(from.x) >> 4;
        int sy = (Mth.floor(from.y) - minY) >> 4;
        int cz = Mth.floor(from.z) >> 4;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tMaxX = sectionT(from.x, dx, cx << 4, stepX);
        double tMaxY = sectionT(from.y, dy, minY + sy * 16, stepY);
        double tMaxZ = sectionT(from.z, dz, cz << 4, stepZ);
        double tDeltaX = sectionDelta(dx, stepX);
        double tDeltaY = sectionDelta(dy, stepY);
        double tDeltaZ = sectionDelta(dz, stepZ);
        double tEnter = 0;
        BlockHitResult miss = null;
        for (int guard = 0; guard < 1024 && tEnter < 1.0 - 1.0e-9; guard++) {
            double boundary = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
            double tExit = Math.min(1.0, boundary);
            boolean degenerate = tExit <= tEnter + 1.0e-15;
            double walkEnd = degenerate ? Math.min(1.0, tEnter + 1.0e-5) : tExit;
            if (walkEnd > tEnter && sectionMayCollide(level, cx, sy, cz, minY)) {
                Vec3 a = from.lerp(to, tEnter);
                Vec3 b = from.lerp(to, walkEnd);
                BlockHitResult hit = clipBlocksDirect(level, a, b, from, to);
                if (hit != null && hit.getType() != HitResult.Type.MISS) return hit;
                if (miss == null && hit != null) miss = hit;
            }
            if (!degenerate && tExit >= 1.0 - 1.0e-12) break;
            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                if (stepX == 0) break;
                cx += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY <= tMaxZ) {
                if (stepY == 0) break;
                sy += stepY;
                tMaxY += tDeltaY;
            } else {
                if (stepZ == 0) break;
                cz += stepZ;
                tMaxZ += tDeltaZ;
            }
            if (!degenerate) tEnter = tExit;
        }
        if (miss != null) return miss;
        Vec3 delta = from.subtract(to);
        Direction missDir = Direction.getNearest(delta.x, delta.y, delta.z);
        return BlockHitResult.miss(to, missDir, BlockPos.containing(to));
    }

    private static double sectionT(double origin, double dir, int cellBase, int step) {
        if (step == 0 || dir == 0.0) return Double.POSITIVE_INFINITY;
        double boundary = step > 0 ? cellBase + 16.0 : cellBase;
        double t = (boundary - origin) / dir;
        return t < 0 ? 0 : t;
    }

    private static double sectionDelta(double dir, int step) {
        if (step == 0 || dir == 0.0) return Double.POSITIVE_INFINITY;
        return (16.0 * step) / dir;
    }

    /** 调色板里出现过非空气、非液体才值得逐格打。未加载段当空气。 */
    private static boolean sectionMayCollide(Level level, int cx, int sy, int cz, int minY) {
        int y = minY + sy * 16;
        if (y < minY || y >= level.getMaxBuildHeight()) return false;
        LevelChunk chunk = loadedChunk(level, cx, cz);
        if (chunk == null) return false;
        int idx = chunk.getSectionIndex(y);
        LevelChunkSection[] sections = chunk.getSections();
        if (sections == null || idx < 0 || idx >= sections.length) return false;
        LevelChunkSection sec = sections[idx];
        if (sec == null || sec.hasOnlyAir()) return false;
        try {
            return sec.getStates().maybeHas(WorldShipRayClip::paletteSolid);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean paletteSolid(BlockState state) {
        return !WeaponSolids.passesThrough(state);
    }

    /** 调色板不能证明无液体时仍逐格读流体，不用“只有空气”推断没水。 */
    private static boolean sectionMayHaveFluid(LevelChunk chunk, int y) {
        int idx = chunk.getSectionIndex(y);
        LevelChunkSection[] sections = chunk.getSections();
        if (sections == null || idx < 0 || idx >= sections.length) return true;
        LevelChunkSection sec = sections[idx];
        if (sec == null) return true;
        try {
            return sec.getStates().maybeHas(WorldShipRayClip::paletteHasFluid);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** 1.20.1 的段没有流体调色板入口。方块状态上的流体包含水方块和含水方块。 */
    private static boolean paletteHasFluid(BlockState state) {
        return state != null && !state.getFluidState().isEmpty();
    }

    @Nullable
    private static LevelChunk loadedChunk(Level level, int cx, int cz) {
        if (ShipRayQuery.active()) return ShipRayQuery.chunk(level, cx, cz);
        return ShipRayQuery.fetch(level, cx, cz);
    }

    /**
     * 只走 {@link BlockGetter#traverseBlocks} + {@code getBlockState}，不调用 {@code Level.clip}。
     * {@code clipFrom}/{@code clipTo} 是整条射线，形状相交跟不分段时一样。
     */
    private static BlockHitResult clipBlocksDirect(Level level, Vec3 walkFrom, Vec3 walkTo, Vec3 clipFrom, Vec3 clipTo) {
        Vec3 delta = clipFrom.subtract(clipTo);
        Direction missDir = Direction.getNearest(delta.x, delta.y, delta.z);
        BlockHitResult miss = BlockHitResult.miss(clipTo, missDir, BlockPos.containing(clipTo));
        BlockHitResult hit = BlockGetter.traverseBlocks(walkFrom, walkTo, Boolean.TRUE, (ctx, pos) -> {
            BlockState state;
            if (level instanceof ServerLevel sl) {
                var chunk = loadedChunk(sl, pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) return null;
                state = chunk.getBlockState(pos);
            } else {
                if (!level.isLoaded(pos)) return null;
                state = level.getBlockState(pos);
            }
            if (WeaponSolids.passesThrough(state)) return null;
            VoxelShape shape = state.getCollisionShape(level, pos, CollisionContext.empty());
            if (shape.isEmpty()) return null;
            return shape.clip(clipFrom, clipTo, pos);
        }, ctx -> miss);
        return hit != null ? hit : miss;
    }

    @Nullable
    private static WorldShipRayHit clipShipsVoxels(Level level, Vec3 from, Vec3 limit, AABB search, long skipShipId) {
        if (!VS2ReflectionHelper.isVS2Present()) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        int n = VS2ReflectionHelper.prepareRayShips(level, from, limit);
        WorldShipRayHit best = null;
        double bestSq = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            Object ship = VS2ReflectionHelper.rayShip(i);
            if (ship == null) continue;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id == 0L || id == -1L || id == skipShipId) continue;
            AABB box = VS2ReflectionHelper.getShipAABB(ship);
            if (box == null) box = VS2ReflectionHelper.rayBox(i);
            if (!broadphase(from, limit, search, box)) continue;
            WorldShipRayHit cand = clipOneShipVoxels(level, from, limit, ship, id);
            if (cand == null) continue;
            double d = from.distanceToSqr(cand.location());
            if (d < bestSq) {
                bestSq = d;
                best = cand;
            }
        }
        return best;
    }

    private static boolean broadphase(Vec3 from, Vec3 limit, AABB search, @Nullable AABB box) {
        if (box == null) return false;
        AABB fat = box.inflate(0.05);
        if (!fat.intersects(search) && !fat.contains(from) && !fat.contains(limit)) {
            return false;
        }
        if (fat.contains(from) || fat.contains(limit)) return true;
        return fat.clip(from, limit).isPresent();
    }

    @Nullable
    private static WorldShipRayHit clipOneShipVoxels(Level world, Vec3 worldFrom, Vec3 worldTo, Object ship, long shipId) {
        BlockHitResult hit = clipOneShipBlock(world, worldFrom, worldTo, ship);
        return hit == null ? null : new WorldShipRayHit(hit.getLocation(), WorldShipRayKind.SHIP, shipId, hit.getBlockPos());
    }

    @Nullable
    private static BlockHitResult clipOneShipBlock(Level world, Vec3 worldFrom, Vec3 worldTo, Object ship) {
        Vec3 yFrom = VS2ReflectionHelper.worldPosToShipyard(ship, worldFrom.x, worldFrom.y, worldFrom.z);
        Vec3 yTo = VS2ReflectionHelper.worldPosToShipyard(ship, worldTo.x, worldTo.y, worldTo.z);
        if (yFrom == null || yTo == null) return null;
        if (yFrom.distanceToSqr(yTo) < 1.0e-12) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return null;
        Vec3[] seg = clipSegmentToBox(yFrom, yTo, yard);
        if (seg == null) return null;
        Level yardLevel = yardLevel(world, ship);
        if (yardLevel == null) return null;
        BlockHitResult voxel = clipBlocks(yardLevel, seg[0], seg[1]);
        if (voxel == null || voxel.getType() == HitResult.Type.MISS) return null;
        Vec3 yl = voxel.getLocation();
        Vec3 worldHit = VS2ReflectionHelper.shipyardPosToWorld(ship, yl.x, yl.y, yl.z);
        if (worldHit == null) return null;
        return new BlockHitResult(worldHit, voxel.getDirection(), voxel.getBlockPos(), voxel.isInside());
    }

    /**
     * 世界点是否压着指定船的船坞碰撞体素。空 AABB 里的空气是 false。
     * 只用 {@code getChunkNow}/{@code isLoaded}，不 {@code getBlockEntity}。
     */
    public static boolean hasCollisionVoxel(Level level, Vec3 worldPos, long shipId) {
        if (level == null || worldPos == null || shipId == 0L || shipId == -1L) {
            return false;
        }
        if (!VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return false;
        }
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) {
            ship = VS2ReflectionHelper.getShipById(level, shipId);
        }
        if (ship == null) {
            return false;
        }
        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, worldPos.x, worldPos.y, worldPos.z);
        if (yard == null) {
            return false;
        }
        AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
        if (box != null && !box.inflate(0.51).contains(yard)) {
            return false;
        }
        Level yardLevel = yardLevel(level, ship);
        if (yardLevel == null) {
            return false;
        }
        BlockPos bp = BlockPos.containing(yard);
        BlockState st;
        if (yardLevel instanceof ServerLevel sl) {
            var ch = loadedChunk(sl, bp.getX() >> 4, bp.getZ() >> 4);
            if (ch == null) {
                return false;
            }
            st = ch.getBlockState(bp);
        } else {
            if (!yardLevel.isLoaded(bp)) {
                return false;
            }
            st = yardLevel.getBlockState(bp);
        }
        if (WeaponSolids.passesThrough(st)) {
            return false;
        }
        return !st.getCollisionShape(yardLevel, bp, CollisionContext.empty()).isEmpty();
    }

    private static Level yardLevel(Level world, Object ship) {
        if (world instanceof ServerLevel sl) {
            ServerLevel sy = VS2ReflectionHelper.getShipyardLevel(ship);
            if (sy != null) return sy;
        }
        return world;
    }

    @Nullable
    private static Vec3[] clipSegmentToBox(Vec3 from, Vec3 to, AABB box) {
        AABB fat = box.inflate(0.05);
        boolean inFrom = fat.contains(from);
        boolean inTo = fat.contains(to);
        if (inFrom && inTo) {
            return new Vec3[]{from, to};
        }
        // AABB.clip returns the entry face. Start outside in each one-ended case.
        // Otherwise a remote sight ray tests empty shipyard chunks all the way to the observer.
        if (inFrom) {
            Optional<Vec3> exit = fat.clip(to, from);
            return new Vec3[]{from, exit.orElse(to)};
        }
        if (inTo) {
            Optional<Vec3> enter = fat.clip(from, to);
            return new Vec3[]{enter.orElse(from), to};
        }
        Optional<Vec3> enter = fat.clip(from, to);
        if (enter.isEmpty()) return null;
        Optional<Vec3> exit = fat.clip(to, from);
        return new Vec3[]{enter.get(), exit.orElse(to)};
    }
}
