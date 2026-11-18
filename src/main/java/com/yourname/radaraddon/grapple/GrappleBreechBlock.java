package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.RadarAddonMod;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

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

	/**
	 * Loading by hand while assembled: only the hook goes in. CBC's quick-firing breech hands the munition in hand to the
	 * next barrel with tryLoadingBlock and takes one from the stack whatever that answers, so a solid shot or a powder
	 * charge the grapple barrel refused was still lost from the player's hand (B-a review r1 medium 3, B1 round 11). Any
	 * other munition stays in hand and nothing happens; an empty hand, the hook and CBC's tools go to CBC as before.
	 */
	@Override
	public boolean onInteractWhileAssembled(Player player, BlockPos localPos, Direction side, InteractionHand hand, Level level,
			Contraption contraption, BlockEntity be, StructureTemplate.StructureBlockInfo info, PitchOrientedContraptionEntity entity) {
		ItemStack stack = player.getItemInHand(hand);
		Block held = stack.isEmpty() ? null : Block.byItem(stack.getItem());
		if (held instanceof BigCannonMunitionBlock && !GrappleCannons.isHook(held)) {
			if (!level.isClientSide()) player.displayClientMessage(Component.translatable("message.radaraddon.grapple.hook_only"), true);
			return false;
		}
		return super.onInteractWhileAssembled(player, localPos, side, hand, level, contraption, be, info, entity);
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
