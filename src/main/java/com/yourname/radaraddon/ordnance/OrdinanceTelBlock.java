package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 强力胶转台：六向 FACING 即转轴。朝上/下水平转，贴墙则在竖直面转。
 * 空手短按组装，长按或潜行右键开 GUI。
 */
public class OrdinanceTelBlock extends MechanicalBearingBlock {

	public OrdinanceTelBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(2.5F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
	}

	@Override
	public BlockEntityType<? extends MechanicalBearingBlockEntity> getBlockEntityType() {
		return RadarAddonMod.ORDINANCE_TEL_BE.get();
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (player == null) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (world.getBlockEntity(pos) instanceof OrdinanceTelBlockEntity tel) {
			boolean sneak = player.isShiftKeyDown();
			boolean empty = held.isEmpty();
			boolean holdGui = tel.noteUse(world.getGameTime());
			if (sneak || holdGui) {
				if (!world.isClientSide() && player instanceof ServerPlayer sp) {
					openGui(sp, pos);
				}
				return InteractionResult.sidedSuccess(world.isClientSide());
			}
			if (empty) {
				if (world.isClientSide()) {
					return InteractionResult.SUCCESS;
				}
				tel.requestAssembleToggle();
				return InteractionResult.SUCCESS;
			}
		}
		return InteractionResult.PASS;
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.block.Block block,
			BlockPos fromPos, boolean isMoving) {
		super.neighborChanged(state, level, pos, block, fromPos, isMoving);
		if (level.isClientSide()) {
			return;
		}
		if (level.getBlockEntity(pos) instanceof OrdinanceTelBlockEntity tel) {
			tel.onNeighborSignal(level.getBestNeighborSignal(pos));
		}
	}

	public static void openGui(ServerPlayer sp, BlockPos pos) {
		if (sp == null || pos == null) {
			return;
		}
		if (!(sp.level().getBlockEntity(pos) instanceof OrdinanceTelBlockEntity)) {
			return;
		}
		NetworkHooks.openScreen(sp, new com.yourname.radaraddon.menu.OrdinanceTelMenuProvider(pos), buf -> {
			buf.writeBlockPos(pos);
			buf.writeBoolean(false);
		});
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("block.radaraddon.ordinance_tel.description_0").withStyle(ChatFormatting.GRAY));
		list.add(Component.translatable("block.radaraddon.ordinance_tel.description_1").withStyle(ChatFormatting.DARK_GRAY));
		list.add(Component.translatable("block.radaraddon.ordinance_tel.description_2").withStyle(ChatFormatting.DARK_GRAY));
		list.add(Component.translatable("block.radaraddon.ordinance_tel.description_3").withStyle(ChatFormatting.DARK_GRAY));
		list.add(Component.translatable("block.radaraddon.ordinance_tel.description_kinetic").withStyle(ChatFormatting.GOLD));
	}

	public static Direction axisOf(BlockState state) {
		if (state != null && state.hasProperty(FACING)) {
			return state.getValue(FACING);
		}
		return Direction.UP;
	}
}
