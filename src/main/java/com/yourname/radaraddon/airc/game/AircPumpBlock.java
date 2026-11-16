package com.yourname.radaraddon.airc.game;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * AIRC: the bilge pump. A full block of a ship's hull with a shaft through it (Create's rotation, in at either end of its
 * axis). While it turns it takes the water out of the chambers that touch its six faces and puts it overboard (the water is
 * simply gone from the ship): the faster it turns the more, and it loads the network it hangs on (see the block entity).
 * It holds water out whichever way it lies and whether it turns or not, so the hull is not read again for either.
 */
public final class AircPumpBlock extends RotatedPillarKineticBlock implements IBE<AircPumpBlockEntity> {
	public AircPumpBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f, 6.0f).requiresCorrectToolForDrops().sound(SoundType.METAL));
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == state.getValue(AXIS);
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(AXIS);
	}

	@Override
	public Class<AircPumpBlockEntity> getBlockEntityClass() {
		return AircPumpBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends AircPumpBlockEntity> getBlockEntityType() {
		return AircRegistry.PUMP_BE.get();
	}

	@Override
	public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AircPumpBlockEntity(AircRegistry.PUMP_BE.get(), pos, state);
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("block.radaraddon.airc_pump.tip").withStyle(ChatFormatting.GRAY));
	}
}
