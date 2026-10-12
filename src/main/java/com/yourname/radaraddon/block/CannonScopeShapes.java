package com.yourname.radaraddon.block;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 现代炮镜的碰撞跟烘焙模型同一套朝向，并加上 {@link RackVisualShift} 的像素平移。
 * 独立顶层类。模型未旋转时贴在南面，方块状态 {@code facing=north} 不再旋转，所以碰撞取朝向的反面。
 */
public final class CannonScopeShapes {

    private static final int SPAN = RackVisualShift.SHIFT_MAX - RackVisualShift.SHIFT_MIN + 1;
    private static final int PER_KIND = 4 * SPAN * SPAN * SPAN;
    private static final VoxelShape[] KIND1 = new VoxelShape[PER_KIND];
    private static final VoxelShape[] KIND2 = new VoxelShape[PER_KIND];

    private static final VoxelShape SHAPE1_SOUTH = Block.box(0, 4.4, 9.9, 16, 15, 16);
    private static final VoxelShape SHAPE1_NORTH = Block.box(0, 4.4, 0, 16, 15, 6.1);
    private static final VoxelShape SHAPE1_WEST = Block.box(0, 4.4, 0, 6.1, 15, 16);
    private static final VoxelShape SHAPE1_EAST = Block.box(9.9, 4.4, 0, 16, 15, 16);

    private static final VoxelShape SHAPE2_SOUTH = Block.box(3.5, 3, 11, 12.5, 15, 16);
    private static final VoxelShape SHAPE2_NORTH = Block.box(3.5, 3, 0, 12.5, 15, 5);
    private static final VoxelShape SHAPE2_WEST = Block.box(0, 3, 3.5, 5, 15, 12.5);
    private static final VoxelShape SHAPE2_EAST = Block.box(11, 3, 3.5, 16, 15, 12.5);

    private CannonScopeShapes() {}

    public static VoxelShape at(int kind, Direction facing, BlockGetter world, BlockPos pos) {
        return shifted(kind, facing, packed(world, pos));
    }

    static int packed(BlockGetter world, BlockPos pos) {
        if (pos == null) return 0;
        int packed = 0;
        if (world instanceof Level level && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            BlockEntity be = ExistingBlockEntities.get(level, pos);
            if (be != null) packed = RackVisualShift.readForge(be);
        }
        if (packed == 0) packed = RackVisualShift.cachedPacked(pos);
        return packed;
    }

    private static VoxelShape shifted(int kind, Direction facing, int packed) {
        int sx = clamp(RackVisualShift.unpackX(packed));
        int sy = clamp(RackVisualShift.unpackY(packed));
        int sz = clamp(RackVisualShift.unpackZ(packed));
        int idx = index(facing, sx, sy, sz);
        VoxelShape[] table = kind == 2 ? KIND2 : KIND1;
        VoxelShape hit = table[idx];
        if (hit != null) return hit;
        VoxelShape base = base(kind, facing);
        if (sx != 0 || sy != 0 || sz != 0) {
            base = base.move(sx / 16.0, sy / 16.0, sz / 16.0);
        }
        table[idx] = base;
        return base;
    }

    private static int index(Direction facing, int sx, int sy, int sz) {
        int ox = sx - RackVisualShift.SHIFT_MIN;
        int oy = sy - RackVisualShift.SHIFT_MIN;
        int oz = sz - RackVisualShift.SHIFT_MIN;
        return ((faceIndex(facing) * SPAN + ox) * SPAN + oy) * SPAN + oz;
    }

    private static int faceIndex(Direction facing) {
        if (facing == Direction.EAST) return 1;
        if (facing == Direction.SOUTH) return 2;
        if (facing == Direction.WEST) return 3;
        return 0;
    }

    private static int clamp(int v) {
        if (v < RackVisualShift.SHIFT_MIN) return RackVisualShift.SHIFT_MIN;
        if (v > RackVisualShift.SHIFT_MAX) return RackVisualShift.SHIFT_MAX;
        return v;
    }

    /** 未旋转模型贴南面；方块状态的 y 旋转是顺时针，碰撞跟视觉走，不跟 facing 正面。 */
    private static VoxelShape base(int kind, Direction facing) {
        Direction side = facing == null ? Direction.SOUTH : facing.getOpposite();
        if (kind == 2) {
            if (side == Direction.NORTH) return SHAPE2_NORTH;
            if (side == Direction.WEST) return SHAPE2_WEST;
            if (side == Direction.EAST) return SHAPE2_EAST;
            return SHAPE2_SOUTH;
        }
        if (side == Direction.NORTH) return SHAPE1_NORTH;
        if (side == Direction.WEST) return SHAPE1_WEST;
        if (side == Direction.EAST) return SHAPE1_EAST;
        return SHAPE1_SOUTH;
    }
}
