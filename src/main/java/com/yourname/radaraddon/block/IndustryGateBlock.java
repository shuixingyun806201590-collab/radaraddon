package com.yourname.radaraddon.block;

import com.yourname.radaraddon.industry.IndustryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 港口传送门：右键进出公共工业维。 */
public class IndustryGateBlock extends Block {

	public IndustryGateBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_CYAN)
				.strength(3.5f, 6.0f)
				.sound(SoundType.STONE));
	}

	@Override
	public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level,
			@NotNull BlockPos pos, @NotNull Player player,
			@NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
		String msg = IndustryOps.toggle(sp);
		sp.displayClientMessage(Component.literal(msg), false);
		return InteractionResult.CONSUME;
	}

	@Override
	public void appendHoverText(@NotNull ItemStack stack, @Nullable BlockGetter level,
			@NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
		tooltip.add(Component.translatable("block.radaraddon.industry_gate.tooltip"));
	}
}
