package com.yourname.radaraddon.turret;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/**
 * PL-023 turret ring (user 11-18: "自己新造一个炮塔装载器，类似于炮塔吊篮或者座圈，装载器上方的强力胶结构会被判定成炮塔").
 * The turret is built on top of it and glued together; right-click with a wrench or an empty hand activates it (the glued
 * structure becomes one turning part) or stows it (turned back as built, put back as blocks). Sneaking passes, so blocks
 * can be placed against it. Top-level class.
 */
public class TurretRingBlock extends Block implements IBE<TurretRingBlockEntity> {

	public TurretRingBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0F, 12.0F).sound(SoundType.METAL));
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		boolean wrench = AllItems.WRENCH.isIn(held);
		if (!held.isEmpty() && !wrench) {
			if (hand == InteractionHand.MAIN_HAND && !level.isClientSide() && !(held.getItem() instanceof BlockItem)) {
				player.displayClientMessage(Component.translatable("message.radaraddon.turret_ring.how"), true);
			}
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			// done in the block entity's own tick (as Create's bearing: assembleNextTick)
			withBlockEntityDo(level, pos, be -> be.requestToggle(sp));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock())) {
			IBE.onRemove(state, level, pos, newState);
		}
	}

	@Override
	public Class<TurretRingBlockEntity> getBlockEntityClass() {
		return TurretRingBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends TurretRingBlockEntity> getBlockEntityType() {
		return TurretRegistry.RING_BE.get();
	}
}
