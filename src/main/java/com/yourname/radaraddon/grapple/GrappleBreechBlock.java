package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

/**
 * GRP-1 winch breech: a CBC quick-firing breech (loads while assembled) of material {@link GrappleMaterial}, plus the
 * pull level {@link #POWER} 0..3 (TetherMath.TMAX_KN), cycled by sneak + empty hand while not assembled. The wrench does
 * nothing: CBC would swap it for a sliding breech and hand out a quick-firing mechanism every time (review r1 item 8).
 * Top-level class.
 */
public class GrappleBreechBlock extends QuickfiringBreechBlock {
	public static final IntegerProperty POWER = IntegerProperty.create("power", 0, 3);

	public GrappleBreechBlock(BlockBehaviour.Properties properties) {
		super(properties, GrappleMaterial.get(), () -> RadarAddonMod.GRAPPLE_BREECH_BLOCK.get());
		this.registerDefaultState(this.defaultBlockState().setValue(POWER, TetherMath.DEFAULT_POWER));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(POWER);
	}

	@Override
	public BlockEntityType<? extends QuickfiringBreechBlockEntity> getBlockEntityType() {
		return RadarAddonMod.GRAPPLE_BREECH_BE.get();
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}

	@SuppressWarnings("deprecation")
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
			if (!level.isClientSide()) {
				int next = (state.getValue(POWER) + 1) % 4;
				level.setBlock(pos, state.setValue(POWER, next), 3);
				player.displayClientMessage(Component.translatable("message.radaraddon.grapple.power", next,
						(int) TetherMath.TMAX_KN[next]), true);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		return super.use(state, level, pos, player, hand, hit);
	}
}
