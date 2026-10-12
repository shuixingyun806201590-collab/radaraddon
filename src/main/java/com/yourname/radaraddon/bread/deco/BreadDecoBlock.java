package com.yourname.radaraddon.bread.deco;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 面包军火库装饰方块。水平朝向，碰撞盒在构造时算好。 */
public class BreadDecoBlock extends Block {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    private final VoxelShape north;
    private final VoxelShape south;
    private final VoxelShape east;
    private final VoxelShape west;

    public BreadDecoBlock(Properties properties, double[] south, double[] north, double[] east, double[] west) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
        this.south = shape(south);
        this.north = shape(north);
        this.east = shape(east);
        this.west = shape(west);
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, net.minecraft.core.BlockPos pos) {
        return true;
    }

    @Override
    public VoxelShape getVisualShape(BlockState state, BlockGetter world, net.minecraft.core.BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, net.minecraft.core.BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (facing == Direction.NORTH) return this.north;
        if (facing == Direction.EAST) return this.east;
        if (facing == Direction.WEST) return this.west;
        return this.south;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    static VoxelShape shape(double[] boxes) {
        if (boxes == null || boxes.length < 6) return Shapes.block();
        VoxelShape merged = null;
        for (int i = 0; i + 5 < boxes.length; i += 6) {
            double x1 = boxes[i];
            double y1 = boxes[i + 1];
            double z1 = boxes[i + 2];
            double x2 = boxes[i + 3];
            double y2 = boxes[i + 4];
            double z2 = boxes[i + 5];
            if (x1 > x2) { double t = x1; x1 = x2; x2 = t; }
            if (y1 > y2) { double t = y1; y1 = y2; y2 = t; }
            if (z1 > z2) { double t = z1; z1 = z2; z2 = t; }
            if (x2 - x1 < 0.05) x2 = x1 + 0.05;
            if (y2 - y1 < 0.05) y2 = y1 + 0.05;
            if (z2 - z1 < 0.05) z2 = z1 + 0.05;
            VoxelShape part = Block.box(x1, y1, z1, x2, y2, z2);
            merged = merged == null ? part : Shapes.or(merged, part);
        }
        return merged == null ? Shapes.block() : merged;
    }
}
