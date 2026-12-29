package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.*;

/** The stand-in on an assembled ring owns outline and collisions. The BE stays at its built cell. */
public abstract class TankStationBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    private final VoxelShape shape;

    protected TankStationBlock(Properties properties,VoxelShape shape) {
        super(properties.sound(SoundType.METAL).noOcclusion().dynamicShape());
        this.shape=shape;
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(TurretRegistry.CARRIED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACING,TurretRegistry.CARRIED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation) {
        return state.setValue(FACING,rotation.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state,Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return TurretFrames.live(level,pos)?Shapes.empty():shape;
    }
}
