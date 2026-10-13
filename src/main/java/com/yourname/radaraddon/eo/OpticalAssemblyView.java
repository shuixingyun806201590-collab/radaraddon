package com.yourname.radaraddon.eo;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.material.FluidState;

/** A complete assembled block map, never Create's FakeLevel. Missing entries are known air. */
final class OpticalAssemblyView implements BlockGetter {
    private final Map<BlockPos,StructureBlockInfo> blocks;
    OpticalAssemblyView(Map<BlockPos,StructureBlockInfo> blocks){this.blocks=blocks;}
    @Override public BlockState getBlockState(BlockPos pos){var info=blocks.get(pos);return info==null?Blocks.AIR.defaultBlockState():info.state();}
    @Override public FluidState getFluidState(BlockPos pos){return getBlockState(pos).getFluidState();}
    @Override public BlockEntity getBlockEntity(BlockPos pos){return null;}
    @Override public int getHeight(){return 60000000;}
    @Override public int getMinBuildHeight(){return -30000000;}
}
