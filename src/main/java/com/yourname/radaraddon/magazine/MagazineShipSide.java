package com.yourname.radaraddon.magazine;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.item.MagazineBlockItem;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * 打开弹药库时拍一次的船侧投影。顶层类，不挂在界面或 tick 上。
 * 采样只用已加载区块的方块状态，不调用 {@code getBlockEntity}。
 */
public final class MagazineShipSide {

    public static final int MAX_W = 512;
    public static final int MAX_H = 256;
    /** 一格方块拆成几格，半格和斜面才不会被涂成整块。 */
    public static final int SUB = 4;
    public static final int MAX_MOUNTS = 24;
    public static final int MAX_ZONES = 12;
    public static final int MAX_LINES = 32;
    /** 炮管。 */
    public static final int KIND_GUN = 1;
    /** 导弹发射架、垂发、火箭巢。 */
    public static final int KIND_MISSILE = 2;
    /** 机炮、双联。 */
    public static final int KIND_AUTO = 3;

    public boolean absent;
    public long shipId;
    public int minX, minY, minZ, maxX, maxY, maxZ;
    public boolean useX;
    public int step = 1;
    public int sub = 1;
    public int colBias;
    public int rowBias;
    public int w;
    public int h;
    public byte[] bits = new byte[0];

    public int mountCount;
    public int[] mountX = new int[0];
    public int[] mountY = new int[0];
    public int[] mountZ = new int[0];
    public int[] mountBound = new int[0];
    public int[] mountBind = new int[0];

    public int zoneCount;
    public int[] zoneX = new int[0];
    public int[] zoneY = new int[0];
    public int[] zoneZ = new int[0];
    public int[] zoneHp = new int[0];
    public int[] zoneMax = new int[0];
    public int[] zoneHere = new int[0];

    /** 炮管端点、粗细都按这个倍数存，旧档没有键时端点仍是整格。 */
    public static final int LINE_Q = 16;
    public int lineCount;
    public int lineScale = 1;
    public int[] lineX0 = new int[0];
    public int[] lineY0 = new int[0];
    public int[] lineZ0 = new int[0];
    public int[] lineX1 = new int[0];
    public int[] lineY1 = new int[0];
    public int[] lineZ1 = new int[0];
    public int[] lineKind = new int[0];
    public int[] lineBind = new int[0];
    /** 直径，单位是 1/LINE_Q 格。 */
    public int[] lineRad = new int[0];

    private int turretN;
    private int[] turX = new int[0];
    private int[] turY = new int[0];
    private int[] turZ = new int[0];

    /** 组装后从世界上拆走的炮身，按俯仰后的方块坐标铺回同一套格子。 */
    private int movedN;
    private int[] movedX = new int[0];
    private int[] movedY = new int[0];
    private int[] movedZ = new int[0];
    private BlockState[] movedState = new BlockState[0];

    private int noteN;
    private int[] noteX = new int[512];
    private int[] noteY = new int[512];
    private int[] noteZ = new int[512];
    private int[] noteK = new int[512];

    private MagazineShipSide() {}

    public static MagazineShipSide absent() {
        MagazineShipSide side = new MagazineShipSide();
        side.absent = true;
        return side;
    }

    public static MagazineShipSide capture(ServerLevel level, MagazineZone zone, BlockPos origin) {
        if (level == null || zone == null || origin == null) return absent();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return absent();
        Object ship;
        try {
            ship = VS2ReflectionHelper.getShipManagingPos(level, origin);
        } catch (Throwable ignored) {
            return absent();
        }
        if (ship == null) return absent();
        AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
        if (box == null) return absent();
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id <= 0L) return absent();
        int x0 = (int) Math.floor(box.minX);
        int y0 = (int) Math.floor(box.minY);
        int z0 = (int) Math.floor(box.minZ);
        int x1 = (int) Math.ceil(box.maxX) - 1;
        int y1 = (int) Math.ceil(box.maxY) - 1;
        int z1 = (int) Math.ceil(box.maxZ) - 1;
        if (x1 < x0 || y1 < y0 || z1 < z0) return absent();
        for (BlockPos p : zone.members) {
            if (p == null) continue;
            x0 = Math.min(x0, p.getX());
            y0 = Math.min(y0, p.getY());
            z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX());
            y1 = Math.max(y1, p.getY());
            z1 = Math.max(z1, p.getZ());
        }
        MagazineShipSide side = new MagazineShipSide();
        side.shipId = id;
        side.lineX0 = new int[MAX_LINES];
        side.lineY0 = new int[MAX_LINES];
        side.lineZ0 = new int[MAX_LINES];
        side.lineX1 = new int[MAX_LINES];
        side.lineY1 = new int[MAX_LINES];
        side.lineZ1 = new int[MAX_LINES];
        side.lineKind = new int[MAX_LINES];
        side.lineBind = new int[MAX_LINES];
        side.lineRad = new int[MAX_LINES];
        side.lineScale = LINE_Q;
        int[] grown = new int[]{x0, y0, z0, x1, y1, z1};
        collectContraptions(level, ship, zone, side, x0, y0, z0, x1, y1, z1, grown);
        x0 = grown[0];
        y0 = grown[1];
        z0 = grown[2];
        x1 = grown[3];
        y1 = grown[4];
        z1 = grown[5];
        side.minX = x0;
        side.minY = y0;
        side.minZ = z0;
        side.maxX = x1;
        side.maxY = y1;
        side.maxZ = z1;
        int spanX = x1 - x0;
        int spanZ = z1 - z0;
        int spanY = y1 - y0;
        side.useX = spanX >= spanZ;
        int spanH = side.useX ? spanX : spanZ;
        side.step = 1;
        int limitW = Math.max(1, MAX_W / SUB);
        int limitH = Math.max(1, MAX_H / SUB);
        while (((spanH / side.step) + 1 > limitW || (spanY / side.step) + 1 > limitH) && side.step < 1024) {
            side.step++;
        }
        side.sub = SUB;
        int blocksW = Math.max(1, Math.min(limitW, (spanH / side.step) + 1));
        int blocksH = Math.max(1, Math.min(limitH, (spanY / side.step) + 1));
        side.w = blocksW * side.sub;
        side.h = blocksH * side.sub;
        side.bits = new byte[(side.w * side.h + 7) / 8];
        IdentityHashMap<Block, Boolean> camo = new IdentityHashMap<>();
        int yLo = Math.max(y0, level.getMinBuildHeight());
        int yHi = Math.min(y1, level.getMaxBuildHeight() - 1);
        if (side.useX) {
            for (int y = yLo; y <= yHi; y += side.step) {
                for (int x = x0; x <= x1; x += side.step) {
                    for (int z = z0; z <= z1; z += side.step) {
                        if (!offer(level, side, x, y, z, camo)) continue;
                        if (blockFull(side, x, y)) break;
                    }
                }
            }
        } else {
            for (int y = yLo; y <= yHi; y += side.step) {
                for (int z = z0; z <= z1; z += side.step) {
                    for (int x = x0; x <= x1; x += side.step) {
                        if (!offer(level, side, x, y, z, camo)) continue;
                        if (blockFull(side, z, y)) break;
                    }
                }
            }
        }
        stampTurrets(side);
        stampMoved(side);
        clusterNotes(side);
        cropToHull(side);
        fillMounts(level, zone, side, x0, y0, z0, x1, y1, z1);
        fillZones(level, zone, side);
        return side;
    }

    private static void fillMounts(ServerLevel level, MagazineZone zone, MagazineShipSide side,
                                   int x0, int y0, int z0, int x1, int y1, int z1) {
        int[] mx = new int[MAX_MOUNTS];
        int[] my = new int[MAX_MOUNTS];
        int[] mz = new int[MAX_MOUNTS];
        int[] bound = new int[MAX_MOUNTS];
        int[] bind = new int[MAX_MOUNTS];
        int[] n = new int[]{0};
        ExistingBlockEntities.forEachBox(level, x0, y0, z0, x1, y1, z1, be -> {
            if (n[0] >= MAX_MOUNTS || be == null) return;
            BlockState state;
            try {
                state = be.getBlockState();
            } catch (Throwable ignored) {
                return;
            }
            if (state == null || !MagazineBlockItem.isBindTarget(state.getBlock())) return;
            BlockPos p = be.getBlockPos();
            long mountShip = side.shipId;
            try {
                Object ship = VS2ReflectionHelper.getShipManagingPos(level, p);
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id > 0L) mountShip = id;
            } catch (Throwable ignored) {
            }
            if (mountShip != side.shipId) return;
            int at = n[0]++;
            mx[at] = p.getX();
            my[at] = p.getY();
            mz[at] = p.getZ();
            bind[at] = -1;
            for (int i = 0; i < zone.mounts.size(); i++) {
                MagazineMountBind b = zone.mounts.get(i);
                if (b.pos != null && b.pos.getX() == p.getX() && b.pos.getY() == p.getY() && b.pos.getZ() == p.getZ()) {
                    bound[at] = 1;
                    bind[at] = i;
                    break;
                }
            }
        });
        side.mountCount = n[0];
        side.mountX = head(mx, n[0]);
        side.mountY = head(my, n[0]);
        side.mountZ = head(mz, n[0]);
        side.mountBound = head(bound, n[0]);
        side.mountBind = head(bind, n[0]);
    }

    private static void fillZones(ServerLevel level, MagazineZone self, MagazineShipSide side) {
        int[] zx = new int[MAX_ZONES];
        int[] zy = new int[MAX_ZONES];
        int[] zz = new int[MAX_ZONES];
        int[] hp = new int[MAX_ZONES];
        int[] max = new int[MAX_ZONES];
        int[] here = new int[MAX_ZONES];
        int[] n = new int[]{0};
        MagazineZones.forEachLive(z -> {
            if (n[0] >= MAX_ZONES || z == null || z.detonated || z.members.isEmpty()) return;
            BlockPos p = z.members.get(0);
            if (p == null) return;
            long id = 0L;
            try {
                Object ship = VS2ReflectionHelper.getShipManagingPos(level, p);
                id = VS2ReflectionHelper.getShipId(ship);
            } catch (Throwable ignored) {
            }
            if (id != side.shipId) return;
            int at = n[0]++;
            zx[at] = p.getX();
            zy[at] = p.getY();
            zz[at] = p.getZ();
            hp[at] = Math.max(0, z.hp);
            max[at] = Math.max(1, z.maxHp);
            here[at] = z == self ? 1 : 0;
        });
        side.zoneCount = n[0];
        side.zoneX = head(zx, n[0]);
        side.zoneY = head(zy, n[0]);
        side.zoneZ = head(zz, n[0]);
        side.zoneHp = head(hp, n[0]);
        side.zoneMax = head(max, n[0]);
        side.zoneHere = head(here, n[0]);
    }

    public int col(int x, int z) {
        int span = useX ? x - minX : z - minZ;
        int block = step <= 0 ? 0 : span / step;
        if (block < 0) block = 0;
        int c = block * Math.max(1, sub) - colBias;
        if (c < 0) return 0;
        if (c >= w) return Math.max(0, w - 1);
        return c;
    }

    public int row(int y) {
        int block = step <= 0 ? 0 : (maxY - y) / step;
        if (block < 0) block = 0;
        int r = block * Math.max(1, sub) - rowBias;
        if (r < 0) return 0;
        if (r >= h) return Math.max(0, h - 1);
        return r;
    }

    /** 不夹到图内，炮口伸出船体时仍按真实位置画。 */
    public float colf(double x, double z) {
        double span = useX ? x - minX : z - minZ;
        double block = step <= 0 ? 0 : span / step;
        return (float) (block * Math.max(1, sub) - colBias);
    }

    public float rowf(double y) {
        double block = step <= 0 ? 0 : (maxY - y) / step;
        return (float) (block * Math.max(1, sub) - rowBias);
    }

    /**
     * 船体是从方块坐标往下铺一整格。连续的炮口高度要加这一格，才和船身落在同一条线上。
     */
    public float hullRow(double y) {
        return rowf(y) + Math.max(1, sub);
    }

    public boolean filled(int c, int r) {
        if (c < 0 || r < 0 || c >= w || r >= h || bits == null) return false;
        int i = r * w + c;
        int byteAt = i >> 3;
        if (byteAt < 0 || byteAt >= bits.length) return false;
        return (bits[byteAt] & (1 << (i & 7))) != 0;
    }

    public void write(CompoundTag tag) {
        tag.putBoolean("ShipAbsent", absent);
        if (absent) return;
        tag.putLong("ShipId", shipId);
        tag.putInt("ShipMinX", minX);
        tag.putInt("ShipMinY", minY);
        tag.putInt("ShipMinZ", minZ);
        tag.putInt("ShipMaxX", maxX);
        tag.putInt("ShipMaxY", maxY);
        tag.putInt("ShipMaxZ", maxZ);
        tag.putBoolean("ShipUseX", useX);
        tag.putInt("ShipStep", step);
        tag.putInt("ShipSub", sub);
        tag.putInt("ShipColBias", colBias);
        tag.putInt("ShipRowBias", rowBias);
        tag.putInt("ShipW", w);
        tag.putInt("ShipH", h);
        tag.putByteArray("ShipBits", bits == null ? new byte[0] : bits);
        tag.putInt("ShipMounts", mountCount);
        tag.putIntArray("SMX", mountX);
        tag.putIntArray("SMY", mountY);
        tag.putIntArray("SMZ", mountZ);
        tag.putIntArray("SMB", mountBound);
        tag.putIntArray("SMI", mountBind);
        tag.putInt("ShipZones", zoneCount);
        tag.putIntArray("SZX", zoneX);
        tag.putIntArray("SZY", zoneY);
        tag.putIntArray("SZZ", zoneZ);
        tag.putIntArray("SZH", zoneHp);
        tag.putIntArray("SZM", zoneMax);
        tag.putIntArray("SZR", zoneHere);
        tag.putInt("ShipLines", lineCount);
        tag.putIntArray("LX0", lineX0);
        tag.putIntArray("LY0", lineY0);
        tag.putIntArray("LZ0", lineZ0);
        tag.putIntArray("LX1", lineX1);
        tag.putIntArray("LY1", lineY1);
        tag.putIntArray("LZ1", lineZ1);
        tag.putIntArray("LK", lineKind);
        tag.putIntArray("LB", lineBind);
        tag.putInt("ShipLineScale", lineScale <= 0 ? 1 : lineScale);
        tag.putIntArray("LR", lineRad == null ? new int[0] : lineRad);
    }

    public static MagazineShipSide read(CompoundTag tag) {
        if (tag == null || !tag.contains("ShipAbsent") && !tag.contains("ShipBits")) return null;
        if (tag.getBoolean("ShipAbsent")) return absent();
        MagazineShipSide side = new MagazineShipSide();
        side.shipId = tag.getLong("ShipId");
        side.minX = tag.getInt("ShipMinX");
        side.minY = tag.getInt("ShipMinY");
        side.minZ = tag.getInt("ShipMinZ");
        side.maxX = tag.getInt("ShipMaxX");
        side.maxY = tag.getInt("ShipMaxY");
        side.maxZ = tag.getInt("ShipMaxZ");
        side.useX = tag.getBoolean("ShipUseX");
        side.step = Math.max(1, tag.getInt("ShipStep"));
        side.sub = Math.max(1, tag.contains("ShipSub") ? tag.getInt("ShipSub") : 1);
        side.colBias = tag.getInt("ShipColBias");
        side.rowBias = tag.getInt("ShipRowBias");
        side.w = Math.max(1, Math.min(MAX_W, tag.getInt("ShipW")));
        side.h = Math.max(1, Math.min(MAX_H, tag.getInt("ShipH")));
        side.bits = tag.getByteArray("ShipBits");
        side.mountCount = Math.max(0, Math.min(MAX_MOUNTS, tag.getInt("ShipMounts")));
        side.mountX = tag.getIntArray("SMX");
        side.mountY = tag.getIntArray("SMY");
        side.mountZ = tag.getIntArray("SMZ");
        side.mountBound = tag.getIntArray("SMB");
        side.mountBind = tag.getIntArray("SMI");
        side.mountCount = trim(side.mountCount, side.mountX, side.mountY, side.mountZ);
        side.zoneCount = Math.max(0, Math.min(MAX_ZONES, tag.getInt("ShipZones")));
        side.zoneX = tag.getIntArray("SZX");
        side.zoneY = tag.getIntArray("SZY");
        side.zoneZ = tag.getIntArray("SZZ");
        side.zoneHp = tag.getIntArray("SZH");
        side.zoneMax = tag.getIntArray("SZM");
        side.zoneHere = tag.getIntArray("SZR");
        side.zoneCount = trim(side.zoneCount, side.zoneX, side.zoneY, side.zoneZ);
        side.lineCount = Math.max(0, Math.min(MAX_LINES, tag.getInt("ShipLines")));
        side.lineX0 = tag.getIntArray("LX0");
        side.lineY0 = tag.getIntArray("LY0");
        side.lineZ0 = tag.getIntArray("LZ0");
        side.lineX1 = tag.getIntArray("LX1");
        side.lineY1 = tag.getIntArray("LY1");
        side.lineZ1 = tag.getIntArray("LZ1");
        side.lineKind = tag.getIntArray("LK");
        side.lineBind = tag.getIntArray("LB");
        side.lineScale = tag.contains("ShipLineScale") ? Math.max(1, tag.getInt("ShipLineScale")) : 1;
        side.lineRad = tag.getIntArray("LR");
        side.lineCount = trim(side.lineCount, side.lineX0, side.lineY0, side.lineZ0);
        return side;
    }

    private static boolean offer(ServerLevel level, MagazineShipSide side, int x, int y, int z,
                                 IdentityHashMap<Block, Boolean> camo) {
        net.minecraft.world.level.chunk.ChunkAccess chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (!(chunk instanceof LevelChunk)) return false;
        BlockState state = chunk.getBlockState(new BlockPos(x, y, z));
        if (state == null || state.isAir()) return false;
        int wk = side.weaponKind(state.getBlock());
        if (wk != 0) side.note(x, y, z, wk);
        int hx = side.useX ? x : z;
        boolean disguise = camo(state.getBlock(), camo);
        if (!disguise && !state.blocksMotion()) return false;
        if (disguise || !fullCube(state)) {
            stampShape(side, state, hx, y);
            return true;
        }
        fillBlock(side, hx, y);
        return true;
    }

    private static boolean fullCube(BlockState state) {
        try {
            return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** 伪装方块的碰撞盒只占半格或斜面，按盒子铺到格子里，不读方块实体。 */
    private static void stampShape(MagazineShipSide side, BlockState state, int hx, int y) {
        VoxelShape shape = null;
        try {
            shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
        } catch (Throwable ignored) {
            shape = null;
        }
        if (shape == null || shape.isEmpty()) {
            fillBlock(side, hx, y);
            return;
        }
        int[] wrote = new int[1];
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            double scale = (x1 > 1.5 || y1 > 1.5 || z1 > 1.5) ? (1.0 / 16.0) : 1.0;
            double u0 = (side.useX ? x0 : z0) * scale;
            double u1 = (side.useX ? x1 : z1) * scale;
            stampLocal(side, hx, y, u0, u1, y0 * scale, y1 * scale);
            wrote[0]++;
        });
        if (wrote[0] == 0) fillBlock(side, hx, y);
    }

    private static void stampLocal(MagazineShipSide side, int hx, int y,
                                   double u0, double u1, double v0, double v1) {
        int n = Math.max(1, side.sub);
        int c0 = originCol(side, hx);
        int r0 = originRow(side, y);
        int ia0 = clamp(u0 * n, n);
        int ia1 = clamp(Math.ceil(u1 * n) - 1.0, n);
        int ir0 = clamp((1.0 - v1) * n, n);
        int ir1 = clamp(Math.ceil((1.0 - v0) * n) - 1.0, n);
        if (ia1 < ia0) {
            int t = ia0;
            ia0 = ia1;
            ia1 = t;
        }
        if (ir1 < ir0) {
            int t = ir0;
            ir0 = ir1;
            ir1 = t;
        }
        for (int dy = ir0; dy <= ir1; dy++) {
            for (int dx = ia0; dx <= ia1; dx++) {
                setBit(side.bits, (r0 + dy) * side.w + (c0 + dx));
            }
        }
    }

    private static int clamp(double v, int n) {
        int i = (int) Math.floor(v);
        if (i < 0) return 0;
        if (i >= n) return n - 1;
        return i;
    }

    private static void fillBlock(MagazineShipSide side, int hx, int y) {
        int n = Math.max(1, side.sub);
        int c0 = originCol(side, hx);
        int r0 = originRow(side, y);
        for (int dy = 0; dy < n; dy++) {
            for (int dx = 0; dx < n; dx++) {
                setBit(side.bits, (r0 + dy) * side.w + (c0 + dx));
            }
        }
    }

    private static boolean blockFull(MagazineShipSide side, int hx, int y) {
        int n = Math.max(1, side.sub);
        int c0 = originCol(side, hx);
        int r0 = originRow(side, y);
        for (int dy = 0; dy < n; dy++) {
            for (int dx = 0; dx < n; dx++) {
                if (!side.filled(c0 + dx, r0 + dy)) return false;
            }
        }
        return true;
    }

    private static int originCol(MagazineShipSide side, int hx) {
        int span = side.useX ? hx - side.minX : hx - side.minZ;
        int block = side.step <= 0 ? 0 : span / side.step;
        if (block < 0) block = 0;
        int blocks = Math.max(1, side.w / Math.max(1, side.sub));
        if (block >= blocks) block = blocks - 1;
        return block * side.sub;
    }

    private static int originRow(MagazineShipSide side, int y) {
        int block = side.step <= 0 ? 0 : (side.maxY - y) / side.step;
        if (block < 0) block = 0;
        int blocks = Math.max(1, side.h / Math.max(1, side.sub));
        if (block >= blocks) block = blocks - 1;
        return block * side.sub;
    }

    private static boolean camo(Block block, IdentityHashMap<Block, Boolean> camo) {
        if (block == null) return false;
        Boolean cached = camo.get(block);
        if (cached != null) return cached;
        boolean yes = false;
        try {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id != null) {
                String ns = id.getNamespace();
                String path = id.getPath();
                if ("copycats".equals(ns) || "copycat".equals(ns) || "copyfoxies".equals(ns)
                        || path.contains("copycat") || path.contains("copyfox") || path.contains("copy_fox")) {
                    yes = true;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!yes) {
            Class<?> type = block.getClass();
            while (type != null && type != Block.class && type != Object.class) {
                if (namedCopycat(type.getName())) {
                    yes = true;
                    break;
                }
                for (Class<?> face : type.getInterfaces()) {
                    if (namedCopycat(face.getName())) {
                        yes = true;
                        break;
                    }
                }
                if (yes) break;
                type = type.getSuperclass();
            }
        }
        camo.put(block, yes);
        return yes;
    }

    /** 和 TAOV {@code CopycatCompact.isCopycat} 一样，认 Copycats 的 ICopycatBlock，Copy Foxies 继承它。 */
    private static boolean namedCopycat(String name) {
        if (name == null) return false;
        return name.contains("ICopycat") || name.contains("Copycat") || name.contains("CopyFox");
    }

    private void note(int x, int y, int z, int kind) {
        if (noteN >= noteX.length) return;
        noteX[noteN] = x;
        noteY[noteN] = y;
        noteZ[noteN] = z;
        noteK[noteN] = kind;
        noteN++;
    }

    private int weaponKind(Block block) {
        if (block == null) return 0;
        if (weaponCache == null) weaponCache = new IdentityHashMap<>();
        Integer cached = weaponCache.get(block);
        if (cached != null) return cached;
        int kind = 0;
        try {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id != null) {
                String ns = id.getNamespace();
                String path = id.getPath();
                if (launcherPath(path)) kind = KIND_MISSILE;
                else if (barrelPath(ns, path)) kind = KIND_GUN;
            }
        } catch (Throwable ignored) {
        }
        weaponCache.put(block, kind);
        return kind;
    }

    private IdentityHashMap<Block, Integer> weaponCache;

    private static boolean launcherPath(String path) {
        return path.contains("launcher") || path.contains("rack") || path.contains("rocketpod")
                || path.contains("ordinance_rail") || path.contains("ordinance_tel")
                || path.contains("ciws") || path.contains("vls")
                || path.contains("antiair") || path.contains("antitank")
                || path.contains("groundmissile");
    }

    private static boolean barrelPath(String ns, String path) {
        if (path.contains("mount") || path.contains("breech") || path.contains("screw")
                || path.contains("shell") || path.contains("cartridge") || path.contains("powder")
                || path.contains("loader") || path.contains("carriage")) {
            return false;
        }
        boolean word = path.contains("barrel") || path.contains("tube") || path.contains("chamber")
                || path.contains("autocannon") || path.contains("machine_gun") || path.contains("built_up");
        if (!word) return false;
        return "createbigcannons".equals(ns) || ns.contains("cbc") || "radaraddon".equals(ns)
                || path.contains("naval") || ns.contains("cannon");
    }

    /** 组装炮的炮身不在世界方块里。沿炮口方向量模型粗细，并用当前俯仰、旋回后的两端去画。 */
    private static void collectContraptions(ServerLevel level, Object ship, MagazineZone zone,
                                            MagazineShipSide side, int x0, int y0, int z0, int x1, int y1, int z1,
                                            int[] box) {
        int[] mx = new int[MAX_MOUNTS];
        int[] my = new int[MAX_MOUNTS];
        int[] mz = new int[MAX_MOUNTS];
        float[] myaw = new float[MAX_MOUNTS];
        int[] mn = new int[]{0};
        BlockEntity[] comps = new BlockEntity[8];
        int[] compN = new int[]{0};
        ExistingBlockEntities.forEachBox(level, x0, y0, z0, x1, y1, z1, be -> {
            if (be == null) return;
            if (be instanceof ICannonAccess access && mn[0] < MAX_MOUNTS) {
                BlockPos p = be.getBlockPos();
                int at = mn[0]++;
                mx[at] = p.getX();
                my[at] = p.getY();
                mz[at] = p.getZ();
                try {
                    myaw[at] = access.taov$getYaw();
                } catch (Throwable ignored) {
                    myaw[at] = 0f;
                }
            }
            if (compN[0] < comps.length && be.getClass().getName().endsWith("CannonCompanionBlockEntity")) {
                comps[compN[0]++] = be;
            }
            if (side.lineCount >= MAX_LINES) return;
            PitchOrientedContraptionEntity poce;
            try {
                poce = CannonScopeAim.contraptionOf(be);
            } catch (Throwable ignored) {
                return;
            }
            if (poce == null || !poce.isAlive()) return;
            Contraption contraption;
            try {
                contraption = poce.getContraption();
            } catch (Throwable ignored) {
                return;
            }
            if (contraption == null || contraption.getBlocks() == null || contraption.getBlocks().isEmpty()) return;
            BlockPos mount = be.getBlockPos();
            addCannon(side, poce, contraption, ship, mount, contraptionKind(contraption), bindOf(zone, mount),
                    box, x0, y0, z0, x1, y1, z1);
        });
        for (int i = 0; i < compN[0]; i++) {
            collectTurret(side, comps[i], ship, mx, my, mz, myaw, mn[0], box, x0, y0, z0, x1, y1, z1);
        }
    }

    /** 同一根炮管的方块在垂直于炮口的两根轴上重合。双联、三联各画一根。 */
    private static void addCannon(MagazineShipSide side, PitchOrientedContraptionEntity poce, Contraption contraption,
                                  Object ship, BlockPos mount, int kind, int bind, int[] box,
                                  int x0, int y0, int z0, int x1, int y1, int z1) {
        Direction axis;
        try {
            axis = poce.getInitialOrientation();
        } catch (Throwable ignored) {
            axis = null;
        }
        if (axis == null) axis = Direction.NORTH;
        Map<BlockPos, StructureBlockInfo> blocks = contraption.getBlocks();
        int slots = 0;
        int[] cu = new int[6];
        int[] cv = new int[6];
        int[] clo = new int[6];
        int[] chi = new int[6];
        BlockPos[] tail = new BlockPos[6];
        BlockPos[] tip = new BlockPos[6];
        BlockState[] tailSt = new BlockState[6];
        BlockState[] tipSt = new BlockState[6];
        double[] dia = new double[6];
        int[] diaN = new int[6];
        BlockPos anyTail = null;
        BlockPos anyTip = null;
        int anyLo = Integer.MAX_VALUE;
        int anyHi = Integer.MIN_VALUE;
        for (Map.Entry<BlockPos, StructureBlockInfo> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            if (p == null) continue;
            int score = p.getX() * axis.getStepX() + p.getY() * axis.getStepY() + p.getZ() * axis.getStepZ();
            if (score < anyLo) {
                anyLo = score;
                anyTail = p;
            }
            if (score > anyHi) {
                anyHi = score;
                anyTip = p;
            }
            StructureBlockInfo info = e.getValue();
            BlockState state = info == null ? null : info.state();
            if (state != null && !state.isAir()) {
                Vec3 yard = toYard(poce, Vec3.atCenterOf(p), ship, mount);
                int bx = (int) Math.floor(yard.x);
                int by = (int) Math.floor(yard.y);
                int bz = (int) Math.floor(yard.z);
                grow(box, bx, by, bz, x0, y0, z0, x1, y1, z1);
                side.addMoved(bx, by, bz, state);
            }
            if (!tubeState(state)) continue;
            int u = perpU(p, axis);
            int v = perpV(p, axis);
            int slot = -1;
            for (int s = 0; s < slots; s++) {
                if (cu[s] == u && cv[s] == v) {
                    slot = s;
                    break;
                }
            }
            if (slot < 0) {
                if (slots >= cu.length) continue;
                slot = slots++;
                cu[slot] = u;
                cv[slot] = v;
                clo[slot] = score;
                chi[slot] = score;
                tail[slot] = p;
                tip[slot] = p;
                tailSt[slot] = state;
                tipSt[slot] = state;
            }
            if (score < clo[slot]) {
                clo[slot] = score;
                tail[slot] = p;
                tailSt[slot] = state;
            }
            if (score > chi[slot]) {
                chi[slot] = score;
                tip[slot] = p;
                tipSt[slot] = state;
            }
            double[] bounds = shapeBox(state);
            if (bounds != null) {
                dia[slot] += diameter(bounds, axis);
                diaN[slot]++;
            }
        }
        if (slots == 0 && anyTail != null && anyTip != null) {
            Vec3 a = toYard(poce, facePoint(anyTail, null, axis, false), ship, mount);
            Vec3 b = toYard(poce, facePoint(anyTip, null, axis, true), ship, mount);
            rememberEnds(box, a, b, x0, y0, z0, x1, y1, z1);
            addLineD(side, a.x, a.y, a.z, b.x, b.y, b.z, kind, bind, kind == KIND_AUTO ? 0.55 : 1.0);
            return;
        }
        for (int s = 0; s < slots && side.lineCount < MAX_LINES; s++) {
            double d = diaN[s] > 0 ? dia[s] / diaN[s] : (kind == KIND_AUTO ? 0.55 : 1.0);
            Vec3 a = toYard(poce, facePoint(tail[s], tailSt[s], axis, false), ship, mount);
            Vec3 b = toYard(poce, facePoint(tip[s], tipSt[s], axis, true), ship, mount);
            rememberEnds(box, a, b, x0, y0, z0, x1, y1, z1);
            addLineD(side, a.x, a.y, a.z, b.x, b.y, b.z, kind, bind, d);
        }
    }

    /** TAOV 炮塔座把炮座周围的方块拆走再按旋回角转。侧面只铺转过之后的格子，不建三维。 */
    private static void collectTurret(MagazineShipSide side, BlockEntity be, Object ship,
                                      int[] mx, int[] my, int[] mz, float[] myaw, int mn, int[] box,
                                      int x0, int y0, int z0, int x1, int y1, int z1) {
        Object raw = field(be, "cannonCompanion");
        if (!(raw instanceof AbstractContraptionEntity ace) || !ace.isAlive()) return;
        Contraption contraption;
        try {
            contraption = ace.getContraption();
        } catch (Throwable ignored) {
            return;
        }
        if (contraption == null || contraption.getBlocks() == null || contraption.getBlocks().isEmpty()) return;
        BlockPos origin = be.getBlockPos();
        float yaw = 0f;
        int best = 36;
        for (int i = 0; i < mn; i++) {
            int dx = mx[i] - origin.getX();
            int dy = my[i] - origin.getY();
            int dz = mz[i] - origin.getZ();
            int d = dx * dx + dy * dy + dz * dz;
            if (d < best) {
                best = d;
                yaw = myaw[i];
            }
        }
        float have = 0f;
        Object ang = field(ace, "angle");
        if (ang instanceof Number n) have = n.floatValue();
        float extra = -yaw - have;
        Object dir = field(ace, "angleDirection");
        Direction axisDir = dir instanceof Direction d ? d : facingOf(be.getBlockState());
        Direction.Axis spin = axisDir.getAxis();
        Vec3 anchor;
        try {
            anchor = ace.getAnchorVec();
        } catch (Throwable ignored) {
            return;
        }
        if (anchor == null) return;
        Vec3 pivot = anchor.add(0.5, 0.5, 0.5);
        int stamped = 0;
        Map<BlockPos, StructureBlockInfo> blocks = contraption.getBlocks();
        for (Map.Entry<BlockPos, StructureBlockInfo> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            if (p == null || stamped >= 1024) break;
            StructureBlockInfo info = e.getValue();
            BlockState state = info == null ? null : info.state();
            if (state == null || state.isAir()) continue;
            Vec3 placed;
            try {
                placed = ace.toGlobalVector(Vec3.atCenterOf(p), 1f);
            } catch (Throwable ignored) {
                continue;
            }
            if (placed == null) continue;
            Vec3 global = placed;
            if (Math.abs(extra) > 0.05f) {
                Vec3 spun = VecHelper.rotate(placed.subtract(pivot), extra, spin);
                global = pivot.add(spun);
            }
            Vec3 yard = toYardVec(global, ship, origin);
            if (yard.distanceToSqr(Vec3.atCenterOf(origin)) > 80.0 * 80.0) continue;
            int bx = (int) Math.floor(yard.x);
            int by = (int) Math.floor(yard.y);
            int bz = (int) Math.floor(yard.z);
            grow(box, bx, by, bz, x0, y0, z0, x1, y1, z1);
            side.addMoved(bx, by, bz, state);
            stamped++;
        }
    }

    private static Object field(Object obj, String name) {
        Class<?> c = obj.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static Direction facingOf(BlockState state) {
        if (state == null) return Direction.UP;
        for (Property<?> prop : state.getProperties()) {
            if (!"facing".equals(prop.getName())) continue;
            Object v = state.getValue(prop);
            if (v instanceof Direction d) return d;
        }
        return Direction.UP;
    }

    private static boolean tubeState(BlockState state) {
        if (state == null) return false;
        ResourceLocation id;
        try {
            id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        } catch (Throwable ignored) {
            return false;
        }
        if (id == null) return false;
        String path = id.getPath();
        if (path.contains("chamber")) return false;
        return barrelPath(id.getNamespace(), path);
    }

    private static int perpU(BlockPos p, Direction axis) {
        if (axis.getAxis() == Direction.Axis.X) return p.getY();
        if (axis.getAxis() == Direction.Axis.Y) return p.getX();
        return p.getX();
    }

    private static int perpV(BlockPos p, Direction axis) {
        if (axis.getAxis() == Direction.Axis.X) return p.getZ();
        if (axis.getAxis() == Direction.Axis.Y) return p.getZ();
        return p.getY();
    }

    /** 碰撞盒有的按 0–16 记，有的按 0–1 记。返回值是一格里的比例。 */
    private static double[] shapeBox(BlockState state) {
        try {
            VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
            if (shape == null || shape.isEmpty()) return null;
            AABB bb = shape.bounds();
            double scale = (bb.maxX > 1.5 || bb.maxY > 1.5 || bb.maxZ > 1.5
                    || bb.minX < -0.01 || bb.minY < -0.01 || bb.minZ < -0.01) ? (1.0 / 16.0) : 1.0;
            return new double[]{
                    bb.minX * scale, bb.minY * scale, bb.minZ * scale,
                    bb.maxX * scale, bb.maxY * scale, bb.maxZ * scale
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static double diameter(double[] b, Direction axis) {
        double dx = b[3] - b[0];
        double dy = b[4] - b[1];
        double dz = b[5] - b[2];
        double d;
        if (axis.getAxis() == Direction.Axis.X) d = Math.max(dy, dz);
        else if (axis.getAxis() == Direction.Axis.Y) d = Math.max(dx, dz);
        else d = Math.max(dx, dy);
        if (d < 0.15) d = 0.15;
        if (d > 2.5) d = 2.5;
        return d;
    }

    private static Vec3 facePoint(BlockPos pos, BlockState state, Direction axis, boolean muzzle) {
        double[] b = state == null ? null : shapeBox(state);
        if (b == null) {
            double s = muzzle ? 0.5 : -0.5;
            return new Vec3(pos.getX() + 0.5 + axis.getStepX() * s,
                    pos.getY() + 0.5 + axis.getStepY() * s,
                    pos.getZ() + 0.5 + axis.getStepZ() * s);
        }
        boolean takeMax = muzzle == (axis.getAxisDirection() == Direction.AxisDirection.POSITIVE);
        double fx;
        double fy;
        double fz;
        if (axis.getAxis() == Direction.Axis.X) {
            fx = takeMax ? b[3] : b[0];
            fy = (b[1] + b[4]) * 0.5;
            fz = (b[2] + b[5]) * 0.5;
        } else if (axis.getAxis() == Direction.Axis.Y) {
            fx = (b[0] + b[3]) * 0.5;
            fy = takeMax ? b[4] : b[1];
            fz = (b[2] + b[5]) * 0.5;
        } else {
            fx = (b[0] + b[3]) * 0.5;
            fy = (b[1] + b[4]) * 0.5;
            fz = takeMax ? b[5] : b[2];
        }
        return new Vec3(pos.getX() + fx, pos.getY() + fy, pos.getZ() + fz);
    }

    private static void rememberEnds(int[] box, Vec3 a, Vec3 b,
                                     int x0, int y0, int z0, int x1, int y1, int z1) {
        grow(box, (int) Math.floor(a.x), (int) Math.floor(a.y), (int) Math.floor(a.z), x0, y0, z0, x1, y1, z1);
        grow(box, (int) Math.ceil(a.x), (int) Math.ceil(a.y), (int) Math.ceil(a.z), x0, y0, z0, x1, y1, z1);
        grow(box, (int) Math.floor(b.x), (int) Math.floor(b.y), (int) Math.floor(b.z), x0, y0, z0, x1, y1, z1);
        grow(box, (int) Math.ceil(b.x), (int) Math.ceil(b.y), (int) Math.ceil(b.z), x0, y0, z0, x1, y1, z1);
    }

    private static int contraptionKind(Contraption contraption) {
        String n = contraption.getClass().getName().toLowerCase();
        if (n.contains("ordinance") || n.contains("missile") || n.contains("rocket") || n.contains("launcher")) {
            return KIND_MISSILE;
        }
        if (n.contains("auto") || n.contains("machine")) return KIND_AUTO;
        return KIND_GUN;
    }

    private static Vec3 toYard(PitchOrientedContraptionEntity poce, Vec3 local, Object ship, BlockPos mount) {
        Vec3 g;
        try {
            g = poce.toGlobalVector(local, 1f);
        } catch (Throwable ignored) {
            return Vec3.atCenterOf(mount);
        }
        if (g == null) return Vec3.atCenterOf(mount);
        if (CannonScopeAttachments.looksShipyard(g) || ship == null) return g;
        if (mount != null && CannonScopeAttachments.looksShipyard(mount.getX(), mount.getZ())) {
            try {
                Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, g.x, g.y, g.z);
                if (yard != null) return yard;
            } catch (Throwable ignored) {
            }
        }
        return g;
    }

    private static Vec3 toYardVec(Vec3 g, Object ship, BlockPos hint) {
        if (g == null) return hint == null ? Vec3.ZERO : Vec3.atCenterOf(hint);
        if (CannonScopeAttachments.looksShipyard(g) || ship == null) return g;
        if (hint != null && CannonScopeAttachments.looksShipyard(hint.getX(), hint.getZ())) {
            try {
                Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, g.x, g.y, g.z);
                if (yard != null) return yard;
            } catch (Throwable ignored) {
            }
        }
        return g;
    }

    private static void grow(int[] box, int x, int y, int z,
                             int x0, int y0, int z0, int x1, int y1, int z1) {
        int cap = 48;
        if (x < x0 - cap) x = x0 - cap;
        if (x > x1 + cap) x = x1 + cap;
        if (y < y0 - cap) y = y0 - cap;
        if (y > y1 + cap) y = y1 + cap;
        if (z < z0 - cap) z = z0 - cap;
        if (z > z1 + cap) z = z1 + cap;
        if (x < box[0]) box[0] = x;
        if (y < box[1]) box[1] = y;
        if (z < box[2]) box[2] = z;
        if (x > box[3]) box[3] = x;
        if (y > box[4]) box[4] = y;
        if (z > box[5]) box[5] = z;
    }

    private static int bindOf(MagazineZone zone, BlockPos mount) {
        if (zone == null || mount == null) return -1;
        for (int i = 0; i < zone.mounts.size(); i++) {
            MagazineMountBind b = zone.mounts.get(i);
            if (b != null && b.pos != null && b.pos.getX() == mount.getX()
                    && b.pos.getY() == mount.getY() && b.pos.getZ() == mount.getZ()) {
                return i;
            }
        }
        return -1;
    }

    private static void addLine(MagazineShipSide side, int x0, int y0, int z0, int x1, int y1, int z1, int kind, int bind) {
        double dia = kind == KIND_AUTO ? 0.55 : kind == KIND_MISSILE ? 0.7 : 1.0;
        addLineD(side, x0 + 0.5, y0 + 0.5, z0 + 0.5, x1 + 0.5, y1 + 0.5, z1 + 0.5, kind, bind, dia);
    }

    private static void addLineD(MagazineShipSide side, double x0, double y0, double z0,
                                 double x1, double y1, double z1, int kind, int bind, double dia) {
        if (side.lineCount >= MAX_LINES) return;
        int i = side.lineCount++;
        int q = LINE_Q;
        side.lineScale = q;
        side.lineX0[i] = (int) Math.round(x0 * q);
        side.lineY0[i] = (int) Math.round(y0 * q);
        side.lineZ0[i] = (int) Math.round(z0 * q);
        side.lineX1[i] = (int) Math.round(x1 * q);
        side.lineY1[i] = (int) Math.round(y1 * q);
        side.lineZ1[i] = (int) Math.round(z1 * q);
        side.lineKind[i] = kind;
        side.lineBind[i] = bind;
        if (side.lineRad != null && i < side.lineRad.length) {
            if (dia < 0.15) dia = 0.15;
            if (dia > 2.5) dia = 2.5;
            side.lineRad[i] = (int) Math.round(dia * q);
        }
    }

    private void addTurret(double x, double y, double z) {
        if (turretN >= 2048) return;
        if (turX.length <= turretN) {
            int n = turX.length <= 0 ? 64 : turX.length * 2;
            if (n > 2048) n = 2048;
            turX = growArr(turX, n);
            turY = growArr(turY, n);
            turZ = growArr(turZ, n);
        }
        int q = LINE_Q;
        turX[turretN] = (int) Math.round(x * q);
        turY[turretN] = (int) Math.round(y * q);
        turZ[turretN] = (int) Math.round(z * q);
        turretN++;
    }

    private void addMoved(int x, int y, int z, BlockState state) {
        if (movedN >= 1024 || state == null || state.isAir()) return;
        if (movedX.length <= movedN) {
            int n = movedX.length <= 0 ? 64 : movedX.length * 2;
            if (n > 1024) n = 1024;
            movedX = growArr(movedX, n);
            movedY = growArr(movedY, n);
            movedZ = growArr(movedZ, n);
            BlockState[] next = new BlockState[n];
            if (movedState != null && movedState.length > 0) {
                System.arraycopy(movedState, 0, next, 0, Math.min(movedState.length, n));
            }
            movedState = next;
        }
        movedX[movedN] = x;
        movedY[movedN] = y;
        movedZ[movedN] = z;
        movedState[movedN] = state;
        movedN++;
    }

    private static int[] growArr(int[] src, int n) {
        int[] d = new int[n];
        if (src != null && src.length > 0) System.arraycopy(src, 0, d, 0, Math.min(src.length, n));
        return d;
    }

    private static void stampTurrets(MagazineShipSide side) {
        int n = side.turretN;
        int q = LINE_Q;
        int cells = Math.max(1, side.sub / Math.max(1, side.step));
        for (int i = 0; i < n; i++) {
            if (i >= side.turX.length || i >= side.turY.length || i >= side.turZ.length) break;
            double x = side.turX[i] / (double) q;
            double y = side.turY[i] / (double) q;
            double z = side.turZ[i] / (double) q;
            float c = side.colf(x, z);
            float r = side.hullRow(y);
            int c0 = (int) Math.floor(c - (cells - 1) * 0.5);
            int r0 = (int) Math.floor(r - (cells - 1) * 0.5);
            for (int dy = 0; dy < cells; dy++) {
                for (int dx = 0; dx < cells; dx++) {
                    int cc = c0 + dx;
                    int rr = r0 + dy;
                    if (cc < 0 || rr < 0 || cc >= side.w || rr >= side.h) continue;
                    setBit(side.bits, rr * side.w + cc);
                }
            }
        }
        side.turretN = 0;
        side.turX = new int[0];
        side.turY = new int[0];
        side.turZ = new int[0];
    }

    /** 和没组装时同一套：整格填满，半格和斜面走碰撞盒。 */
    private static void stampMoved(MagazineShipSide side) {
        int n = side.movedN;
        for (int i = 0; i < n; i++) {
            if (i >= side.movedX.length || i >= side.movedY.length || i >= side.movedZ.length) break;
            int x = side.movedX[i];
            int y = side.movedY[i];
            int z = side.movedZ[i];
            if (x < side.minX || x > side.maxX || y < side.minY || y > side.maxY || z < side.minZ || z > side.maxZ) continue;
            int hx = side.useX ? x : z;
            BlockState state = side.movedState != null && i < side.movedState.length ? side.movedState[i] : null;
            if (state == null || fullCube(state)) fillBlock(side, hx, y);
            else stampShape(side, state, hx, y);
        }
        side.movedN = 0;
        side.movedX = new int[0];
        side.movedY = new int[0];
        side.movedZ = new int[0];
        side.movedState = new BlockState[0];
    }

    private static void stampSegment(MagazineShipSide side, int x0, int y0, int z0, int x1, int y1, int z1) {
        int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
        if (n < 1) {
            if (x0 >= side.minX && x0 <= side.maxX && y0 >= side.minY && y0 <= side.maxY && z0 >= side.minZ && z0 <= side.maxZ) {
                fillBlock(side, side.useX ? x0 : z0, y0);
            }
            return;
        }
        for (int i = 0; i <= n; i++) {
            int x = x0 + (x1 - x0) * i / n;
            int y = y0 + (y1 - y0) * i / n;
            int z = z0 + (z1 - z0) * i / n;
            if (x < side.minX || x > side.maxX || y < side.minY || y > side.maxY || z < side.minZ || z > side.maxZ) continue;
            fillBlock(side, side.useX ? x : z, y);
        }
    }

    private static void clusterNotes(MagazineShipSide side) {
        int n = side.noteN;
        if (n <= 0) {
            side.clearNotes();
            return;
        }
        HashMap<Long, Integer> at = new HashMap<>();
        for (int i = 0; i < n; i++) {
            at.put(BlockPos.asLong(side.noteX[i], side.noteY[i], side.noteZ[i]), i);
        }
        boolean[] used = new boolean[n];
        for (int i = 0; i < n && side.lineCount < MAX_LINES; i++) {
            if (used[i]) continue;
            int kind = side.noteK[i];
            int x = side.noteX[i];
            int y = side.noteY[i];
            int z = side.noteZ[i];
            int axis = 0;
            int best = 0;
            for (int ax = 0; ax < 3; ax++) {
                int len = chain(at, side, kind, x, y, z, ax, -1) + chain(at, side, kind, x, y, z, ax, 1);
                if (len > best) {
                    best = len;
                    axis = ax;
                }
            }
            int[] a = endOf(at, side, used, kind, x, y, z, axis, -1);
            int[] b = endOf(at, side, used, kind, x, y, z, axis, 1);
            used[i] = true;
            addLine(side, a[0], a[1], a[2], b[0], b[1], b[2], kind, -1);
            if (kind == KIND_GUN) {
                stampSegment(side, a[0], a[1], a[2], b[0], b[1], b[2]);
            }
        }
        side.clearNotes();
    }

    private static int chain(Map<Long, Integer> at, MagazineShipSide side, int kind, int x, int y, int z, int axis, int dir) {
        int n = 0;
        int cx = x;
        int cy = y;
        int cz = z;
        for (int i = 0; i < 80; i++) {
            if (axis == 0) cx += dir;
            else if (axis == 1) cy += dir;
            else cz += dir;
            Integer hit = at.get(BlockPos.asLong(cx, cy, cz));
            if (hit == null || side.noteK[hit] != kind) break;
            n++;
        }
        return n;
    }

    private static int[] endOf(Map<Long, Integer> at, MagazineShipSide side, boolean[] used, int kind,
                               int x, int y, int z, int axis, int dir) {
        int cx = x;
        int cy = y;
        int cz = z;
        for (int i = 0; i < 80; i++) {
            int nx = cx;
            int ny = cy;
            int nz = cz;
            if (axis == 0) nx += dir;
            else if (axis == 1) ny += dir;
            else nz += dir;
            Integer hit = at.get(BlockPos.asLong(nx, ny, nz));
            if (hit == null || side.noteK[hit] != kind) break;
            used[hit] = true;
            cx = nx;
            cy = ny;
            cz = nz;
        }
        return new int[]{cx, cy, cz};
    }

    private void clearNotes() {
        noteN = 0;
        noteX = null;
        noteY = null;
        noteZ = null;
        noteK = null;
        weaponCache = null;
    }

    private static void cropToHull(MagazineShipSide side) {
        int c0 = side.w;
        int c1 = -1;
        int r0 = side.h;
        int r1 = -1;
        for (int r = 0; r < side.h; r++) {
            for (int c = 0; c < side.w; c++) {
                if (!side.filled(c, r)) continue;
                if (c < c0) c0 = c;
                if (c > c1) c1 = c;
                if (r < r0) r0 = r;
                if (r > r1) r1 = r;
            }
        }
        if (c1 < c0 || r1 < r0) return;
        int nw = c1 - c0 + 1;
        int nh = r1 - r0 + 1;
        if (nw == side.w && nh == side.h) return;
        byte[] next = new byte[(nw * nh + 7) / 8];
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                if (!side.filled(c, r)) continue;
                int i = (r - r0) * nw + (c - c0);
                int at = i >> 3;
                if (at >= 0 && at < next.length) next[at] |= (byte) (1 << (i & 7));
            }
        }
        side.colBias += c0;
        side.rowBias += r0;
        side.w = nw;
        side.h = nh;
        side.bits = next;
    }

    private static void setBit(byte[] bits, int i) {
        if (i < 0) return;
        int at = i >> 3;
        if (at >= bits.length) return;
        bits[at] |= (byte) (1 << (i & 7));
    }

    private static int[] head(int[] src, int n) {
        int[] out = new int[n];
        if (src != null && n > 0) System.arraycopy(src, 0, out, 0, Math.min(n, src.length));
        return out;
    }

    private static int trim(int count, int[] a, int[] b, int[] c) {
        int n = count;
        if (a != null) n = Math.min(n, a.length);
        if (b != null) n = Math.min(n, b.length);
        if (c != null) n = Math.min(n, c.length);
        return Math.max(0, n);
    }
}
