package com.yourname.radaraddon.ai.ship.core;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

/**
 * {@code radaraddon:ship_ai_core} (SH-2, user 10-27 "集成成一个方块"): one block in place of TAOV's naval_navigator + ai_helm. FACING is
 * the bow (placed facing away from the player, like TAOV's helm). A campaign warship carrying it is sailed by the ship AI, which drives the
 * hull through VsHelmInducer (TAOV's helm physics, ported); no TAOV AI block is needed. SH-3 (user 10-29 "玩家放上就能当 AI 舰"): a core a
 * player places belongs to that player (ShipCoreBlockEntity.owner) and the ship AI takes any VS hull it sits on (ShipDriver); right-click
 * opens its screen (ShipCoreMenu: order, rules of engagement, status; only the owner or an operator may change it). Top-level class.
 */
public class ShipCoreBlock extends HorizontalDirectionalBlock implements EntityBlock {
	public ShipCoreBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(5f, 12f).sound(SoundType.METAL));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public BlockState rotate(BlockState s, Rotation r) {
		return s.setValue(FACING, r.rotate(s.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState s, Mirror m) {
		return s.rotate(m.getRotation(s.getValue(FACING)));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, java.util.List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.ship_ai_core.tooltip"));
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level.isClientSide || !(placer instanceof ServerPlayer sp)) return;
		if (level.getBlockEntity(pos) instanceof ShipCoreBlockEntity core) core.setOwner(sp.getUUID());
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof ShipCoreBlockEntity)) return InteractionResult.PASS;
		NetworkHooks.openScreen(sp, new com.yourname.radaraddon.menu.ShipCoreMenuProvider(pos), new com.yourname.radaraddon.menu.ShipCoreMenuData(pos));
		return InteractionResult.CONSUME;
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ShipCoreBlockEntity(pos, state);
	}
}
