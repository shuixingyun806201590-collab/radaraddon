package com.yourname.radaraddon.block;

import com.yourname.radaraddon.aam.RackVisualShift;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 现代炮镜的碰撞跟烘焙模型同一套朝向，并加上 {@link RackVisualShift} 的像素平移。
 * 独立顶层类。模型未旋转时贴在南面，方块状态 {@code facing=north} 不再旋转，所以碰撞取朝向的反面。
 */
public final class CannonScopeShapes {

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
        var shift = RackVisualShift.offset(world, pos);
        var shape = base(kind, facing);
        return shift == net.minecraft.world.phys.Vec3.ZERO ? shape : shape.move(shift.x, shift.y, shift.z);
    }

    /** 未旋转模型贴南面；方块状态的 y 旋转是顺时针，碰撞跟视觉走，不跟 facing 正面。 */
    static VoxelShape base(int kind, Direction facing) {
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
