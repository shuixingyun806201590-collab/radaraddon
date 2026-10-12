package com.yourname.radaraddon.blueprint;

import com.yourname.radaraddon.compat.create.CreateKineticRedeploy;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 捕获 / 放出飞机蓝图。
 *
 * 收纳：输入载具 ID/名称 + 库坞 10m 内；排除本舰；不按质量/体积/线框包围判定。
 */
public final class BlueprintIO {

    public static final double STORE_RANGE = 10.0;
    public static final int MAX_BLOCKS = 2500;
    /** 放出时仍用于提示的软上限（不再拦截收纳） */
    public static final double MAX_AIRCRAFT_LEN = 64.0;
    public static final double MAX_AIRCRAFT_WIDTH = 48.0;
    public static final double MAX_AIRCRAFT_HEIGHT = 24.0;

    private BlueprintIO() {}

    public record NearbyShip(long id, String name, double dist) {}

    /** 库坞 10m 内的载具列表（不含本舰），按到船体 AABB 的最短距离排序 */
    public static List<NearbyShip> listNearby(ServerLevel level, Vec3 bayWorld, long excludeShipId) {
        List<NearbyShip> out = new ArrayList<>();
        if (bayWorld == null) return out;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (excludeShipId != 0 && id == excludeShipId) continue;
            double dist = VS2ReflectionHelper.distanceToShipHull(bayWorld, ship);
            if (dist > STORE_RANGE) continue;
            String name = VS2ReflectionHelper.getShipSlug(ship);
            if (name == null || name.isBlank()) name = "#" + id;
            out.add(new NearbyShip(id, name, dist));
        }
        out.sort((a, b) -> Double.compare(a.dist(), b.dist()));
        return out;
    }

    /**
     * 按 ID 或名称查询 10m 内载具。
     * query 为空：取最近一艘；为数字：按 shipId；否则按 slug/名称包含匹配（忽略大小写）。
     */
    public static Object findShipForStore(ServerLevel level, Vec3 bayWorld, long excludeShipId, String query) {
        if (bayWorld == null) return null;
        String q = query == null ? "" : query.trim();
        List<NearbyShip> nearby = listNearby(level, bayWorld, excludeShipId);
        if (nearby.isEmpty()) return null;

        Long wantId = null;
        if (!q.isEmpty()) {
            try {
                wantId = Long.parseLong(q.replace("#", "").trim());
            } catch (NumberFormatException ignored) {}
        }

        Object best = null;
        double bestDist = Double.MAX_VALUE;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (excludeShipId != 0 && id == excludeShipId) continue;
            double dist = VS2ReflectionHelper.distanceToShipHull(bayWorld, ship);
            if (dist > STORE_RANGE) continue;

            String slug = VS2ReflectionHelper.getShipSlug(ship);
            boolean match;
            if (q.isEmpty()) {
                match = true; // 候选：取最近
            } else if (wantId != null) {
                match = id == wantId;
            } else {
                match = (slug != null && slug.toLowerCase().contains(q.toLowerCase()))
                        || Long.toString(id).contains(q);
            }
            if (!match) continue;
            if (dist < bestDist) {
                bestDist = dist;
                best = ship;
            }
        }
        return best;
    }

    /** 玩家是否站在该船上（用 VS 区块归属，不用 AABB——避免站在旁边地面被误判） */
    public static boolean hasPlayerOnShip(ServerLevel level, Object ship) {
        if (ship == null) return false;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId <= 0) return false;
        for (Player p : level.players()) {
            Object at = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(p.getX(), p.getY() - 0.1, p.getZ()));
            if (at == null) {
                at = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(p.position()));
            }
            if (at != null && VS2ReflectionHelper.getShipId(at) == shipId) return true;
        }
        return false;
    }

    public static Object findShipInBay(ServerLevel level, AABB bayBox, long excludeShipId) {
        Vec3 c = bayBox != null ? bayBox.getCenter() : Vec3.ZERO;
        return findShipForStore(level, c, excludeShipId, "");
    }

    public static AircraftBlueprint capture(ServerLevel level, Object ship, String name) {
        if (ship == null) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return null;

        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yardLevel == null) yardLevel = level;

        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);

        int sx = Math.max(1, maxX - minX);
        int sy = Math.max(1, maxY - minY);
        int sz = Math.max(1, maxZ - minZ);
        if (sx * sy * sz > AircraftBlueprint.MAX_BLOCKS * 4) {
            // 包围盒过大仍可能稀疏；下面按实心块计数再限
        }

        AircraftBlueprint bp = new AircraftBlueprint(UUID.randomUUID(), name);
        bp.sizeX = sx;
        bp.sizeY = sy;
        bp.sizeZ = sz;

        BlueprintBlockNbt.CaptureCtx ctx = BlueprintBlockNbt.CaptureCtx.ofShip(ship);
        bp.sourceShipId = ctx.shipId();
        bp.sourceCenterX = ctx.centerX();
        bp.sourceCenterY = ctx.centerY();
        bp.sourceCenterZ = ctx.centerZ();

        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!yardLevel.isLoaded(pos)) continue;
                    BlockState state = yardLevel.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (bp.blocks.size() >= AircraftBlueprint.MAX_BLOCKS) {
                        return null; // 超限
                    }

                    BlockEntity be = yardLevel.getBlockEntity(pos);
                    CompoundTag beTag = BlueprintBlockNbt.captureBeTag(yardLevel, pos, state, be, ship, ctx);
                    // 库坞收纳防刷：清空容器物品，但保留控制学/线控等非容器 NBT
                    if (beTag != null) {
                        beTag.remove("Items");
                        beTag.remove("Inventory");
                        if (be instanceof BaseContainerBlockEntity) {
                            // 仍保留非库存字段；物品已清空
                        }
                    }
                    bp.blocks.add(new AircraftBlueprint.BlockEntry(
                            x - minX, y - minY, z - minZ, state, beTag));
                }
            }
        }

        if (bp.blocks.isEmpty()) return null;
        bp.blockCount = bp.blocks.size();
        bp.nose = VS2ReflectionHelper.getShipForwardHorizontal(ship);
        bp.rebuildPreview();
        return bp;
    }

    public static boolean deleteCapturedShip(ServerLevel level, Object ship) {
        return VS2ShipOps.deleteShip(level, ship);
    }

    /** 从机头朝向转到库坞朝向所需的水平旋转 */
    public static Rotation rotationBetween(Direction from, Direction to) {
        Direction a = from == null || !from.getAxis().isHorizontal() ? Direction.SOUTH : from;
        Direction b = to == null || !to.getAxis().isHorizontal() ? Direction.SOUTH : to;
        int diff = Math.floorMod(b.get2DDataValue() - a.get2DDataValue(), 4);
        return switch (diff) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public static int sizeXAfter(int sx, int sz, Rotation rot) {
        return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sz : sx;
    }

    public static int sizeZAfter(int sx, int sz, Rotation rot) {
        return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sx : sz;
    }

    public static BlockPos rotateLocal(int x, int y, int z, int sizeX, int sizeZ, Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_90 -> new BlockPos(sizeZ - 1 - z, y, x);
            case CLOCKWISE_180 -> new BlockPos(sizeX - 1 - x, y, sizeZ - 1 - z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, y, sizeX - 1 - x);
            default -> new BlockPos(x, y, z);
        };
    }

    /**
     * 在世界坐标 origin 放出；rot 将机头从蓝图 nose 转到库坞朝向。
     */
    public static Object deploy(ServerLevel level, AircraftBlueprint bp, BlockPos origin, Rotation rot) {
        CreateKineticRedeploy.beginSchematicPaste();
        try {
            return deployUnguarded(level, bp, origin, rot);
        } finally {
            CreateKineticRedeploy.endSchematicPaste();
        }
    }

    private static Object deployUnguarded(ServerLevel level, AircraftBlueprint bp, BlockPos origin, Rotation rot) {
        if (bp == null || bp.blocks.isEmpty() || origin == null) return null;
        if (rot == null) rot = Rotation.NONE;

        int sx = Math.max(1, bp.sizeX);
        int sz = Math.max(1, bp.sizeZ);
        List<BlockPos> placed = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        List<AircraftBlueprint.BlockEntry> entries = new ArrayList<>();

        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            BlockPos local = rotateLocal(e.x(), e.y(), e.z(), sx, sz, rot);
            BlockPos p = origin.offset(local);
            if (!level.isLoaded(p)) return null;
            if (!level.getBlockState(p).isAir() && !level.getBlockState(p).canBeReplaced()) {
                return null;
            }
            placed.add(p);
            states.add(e.state().rotate(rot));
            entries.add(e);
        }

        for (int i = 0; i < placed.size(); i++) {
            BlueprintBlockNbt.placeStateOnly(level, placed.get(i), states.get(i));
        }

        if (placed.isEmpty()) return null;
        BlockPos center = placed.get(placed.size() / 2);
        Object ship = VS2ShipOps.createShipWithBlocks(level, center, placed);
        if (ship == null) {
            for (BlockPos q : placed) {
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
            }
            return null;
        }

        double[] oldCenter = new double[]{bp.sourceCenterX, bp.sourceCenterY, bp.sourceCenterZ};
        for (int i = 0; i < placed.size(); i++) {
            AircraftBlueprint.BlockEntry e = entries.get(i);
            if (e.beTag() == null || e.beTag().isEmpty()) continue;
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, center, placed.get(i));
            BlueprintBlockNbt.loadBeAfterShip(level, yardPos, states.get(i), e.beTag(),
                    ship, bp.sourceShipId, oldCenter, rot);
            BlockEntity be = level.getBlockEntity(yardPos);
            if (be instanceof Clearable c) c.clearContent();
        }
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yard == null) yard = level;
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.reattachShip(yard, ship);
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.scheduleReattach(level.getServer(), yard, ship);
        return ship;
    }

    /**
     * 对战维度放船：预加载区块，允许替换水/可替换方块（扁平海不会因水体失败）。
     * @return null 成功并写出 shipOut[0]；否则返回失败原因
     */
    public static String deployForArena(ServerLevel level, AircraftBlueprint bp, BlockPos origin,
                                        Rotation rot, Object[] shipOut) {
        CreateKineticRedeploy.beginSchematicPaste();
        try {
            return deployForArenaUnguarded(level, bp, origin, rot, shipOut);
        } finally {
            CreateKineticRedeploy.endSchematicPaste();
        }
    }

    private static String deployForArenaUnguarded(ServerLevel level, AircraftBlueprint bp, BlockPos origin,
                                        Rotation rot, Object[] shipOut) {
        if (bp == null || bp.blocks.isEmpty() || origin == null) return "蓝图为空";
        if (rot == null) rot = Rotation.NONE;
        if (shipOut == null || shipOut.length < 1) return "内部错误";

        int sx = Math.max(1, bp.sizeX);
        int sz = Math.max(1, bp.sizeZ);
        List<BlockPos> placed = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        List<AircraftBlueprint.BlockEntry> entries = new ArrayList<>();

        int minCx = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE;
        int minCz = Integer.MAX_VALUE, maxCz = Integer.MIN_VALUE;

        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            BlockPos local = rotateLocal(e.x(), e.y(), e.z(), sx, sz, rot);
            BlockPos p = origin.offset(local);
            placed.add(p);
            states.add(e.state().rotate(rot));
            entries.add(e);
            minCx = Math.min(minCx, p.getX() >> 4);
            maxCx = Math.max(maxCx, p.getX() >> 4);
            minCz = Math.min(minCz, p.getZ() >> 4);
            maxCz = Math.max(maxCz, p.getZ() >> 4);
        }

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                level.getChunk(cx, cz);
            }
        }

        for (BlockPos p : placed) {
            if (!level.isLoaded(p)) return "区块未加载 " + p.getX() + "," + p.getZ();
            BlockState cur = level.getBlockState(p);
            if (!isArenaReplaceable(cur)) {
                return "位置被占用 " + p.toShortString() + " (" + cur.getBlock().getName().getString() + ")";
            }
        }

        for (int i = 0; i < placed.size(); i++) {
            BlueprintBlockNbt.placeStateOnly(level, placed.get(i), states.get(i));
        }

        BlockPos center = placed.get(placed.size() / 2);
        Object ship = VS2ShipOps.createShipWithBlocks(level, center, placed);
        if (ship == null) {
            for (BlockPos q : placed) {
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
            }
            return "VS2 组装船失败（createShipWithBlocks null）";
        }

        double[] oldCenter = new double[]{bp.sourceCenterX, bp.sourceCenterY, bp.sourceCenterZ};
        for (int i = 0; i < placed.size(); i++) {
            AircraftBlueprint.BlockEntry e = entries.get(i);
            if (e.beTag() == null || e.beTag().isEmpty()) continue;
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, center, placed.get(i));
            BlueprintBlockNbt.loadBeAfterShip(level, yardPos, states.get(i), e.beTag(),
                    ship, bp.sourceShipId, oldCenter, rot);
            BlockEntity be = level.getBlockEntity(yardPos);
            if (be instanceof Clearable c) c.clearContent();
        }
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yard == null) yard = level;
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.reattachShip(yard, ship);
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.scheduleReattach(level.getServer(), yard, ship);
        shipOut[0] = ship;
        return null;
    }

    private static boolean isArenaReplaceable(BlockState cur) {
        if (cur.isAir()) return true;
        if (cur.canBeReplaced()) return true;
        if (cur.getBlock() == Blocks.WATER || cur.getBlock() == Blocks.BUBBLE_COLUMN) return true;
        if (cur.getFluidState().isSource() || !cur.getFluidState().isEmpty()) return true;
        return false;
    }

    public static Object deploy(ServerLevel level, AircraftBlueprint bp, BlockPos origin) {
        return deploy(level, bp, origin, Rotation.NONE);
    }

    public static Vec3 bayMinCorner(Vec3 bayCenter, net.minecraft.core.Direction facing,
                                    int length, int width, int height) {
        double halfL = length / 2.0;
        double halfW = width / 2.0;
        return new Vec3(
                bayCenter.x - halfL,
                bayCenter.y - height / 2.0,
                bayCenter.z - halfW
        );
    }
}
