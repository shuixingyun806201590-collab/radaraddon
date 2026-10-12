package com.yourname.radaraddon.block;

import com.yourname.radaraddon.block.entity.AiDenyZoneBlockEntity;
import com.yourname.radaraddon.harbor.AiDenyZoneStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

public class AiDenyZoneBlock extends BaseEntityBlock {

	public AiDenyZoneBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_LIGHT_BLUE)
				.strength(2.5F, 1200.0F)
				.requiresCorrectToolForDrops());
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AiDenyZoneBlockEntity(pos, state);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (!level.isClientSide && player instanceof ServerPlayer sp) {
			BlockEntity be = level.getBlockEntity(pos);
			if (be instanceof AiDenyZoneBlockEntity zone) {
				NetworkHooks.openScreen(sp, zone, buf -> {
					buf.writeBlockPos(pos);
					buf.writeVarInt(zone.getRadius());
					buf.writeBoolean(zone.isEnabled());
				});
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
			AiDenyZoneStorage.get(sl).remove(pos);
		}
		super.onRemove(state, level, pos, newState, isMoving);
	}
}
