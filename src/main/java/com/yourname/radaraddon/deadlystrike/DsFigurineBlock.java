package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.ExistingBlockEntities;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 舰船手办座。右键拓印，潜行右键切换固定或旋转，潜行滚轮缩放，潜行左键隐藏底座。 */
public class DsFigurineBlock extends BaseEntityBlock {

	public static final BooleanProperty BASE = BooleanProperty.create("base");

	public DsFigurineBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(BASE, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BASE);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new DsFigurineBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide) {
			return null;
		}
		return createTickerHelper(type, RadarAddonMod.DS_FIGURINE_BE.get(), DsFigurineBlockEntity::tick);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide && player instanceof ServerPlayer sp) {
			BlockEntity be = ExistingBlockEntities.get(level, pos);
			if (!(be instanceof DsFigurineBlockEntity)) {
				be = ExistingBlockEntities.sensorFor(sp, pos);
			}
			// #region agent log
			DsNdjson.log("A", "DsFigurineBlock.use", be instanceof DsFigurineBlockEntity ? "be-hit" : "be-miss",
					"{\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
			// #endregion
			if (be instanceof DsFigurineBlockEntity fig) {
				if (sp.isShiftKeyDown()) {
					fig.displayMode = fig.displayMode == 0 ? 1 : 0;
					fig.setChanged();
					level.sendBlockUpdated(pos, state, state, 3);
					sp.displayClientMessage(Component.literal(fig.displayMode == 0 ? "手办：固定" : "手办：旋转"), true);
					// #region agent log
					DsNdjson.log("F", "DsFigurineBlock.use", "view-mode",
							"{\"mode\":" + fig.displayMode + "}");
					// #endregion
				} else {
					DsFigurineBake.begin(fig, sp);
				}
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		if (!DsFigurinePlaque.hover(stack, tooltip)) {
			tooltip.add(Component.translatable("block.radaraddon.ds_figurine.tooltip"));
		}
	}

	@Override
	public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
		BlockEntity be = builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
		if (be instanceof DsFigurineBlockEntity fig) {
			return List.of(DsFigurinePlaque.item(fig));
		}
		return super.getDrops(state, builder);
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be instanceof DsFigurineBlockEntity fig) {
			return DsFigurinePlaque.item(fig);
		}
		return new ItemStack(this);
	}
}
