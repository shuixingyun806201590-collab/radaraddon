package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * PC-6: the anchor line cable (伞兵钢索) under a C-47's cabin roof (the training film: "hook up" - the static line's snap
 * on the cable, the safety pin in). Placed along the way the placer looks ({@link #AXIS}); a row of them is one cable.
 * Empty hand, wearing the T-5 pack: hook up / unhook; empty hand while sneaking: reel in the used static lines hanging
 * out of the door; anything in hand: nothing (vanilla skips this on a sneak with an item, so the hint says "empty
 * hand"). A thin bar over the head; a player walks under it. Top-level class.
 */
public class StaticLineCableBlock extends BaseEntityBlock {

	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	/** The cable's height in its block (the snap rides on it). */
	public static final double CABLE_Y = 13.9 / 16.0;
	private static final VoxelShape ALONG_X = box(0, 13, 6, 16, 16, 10), ALONG_Z = box(6, 13, 0, 10, 16, 16);

	public StaticLineCableBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0F, 6.0F).sound(SoundType.CHAIN).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(AXIS);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		if (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90) {
			return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
		}
		return state;
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(level.getBlockEntity(pos) instanceof StaticLineCableBlockEntity cable) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			boolean any = cable.reelIn();
			tell(sp, any ? "radaraddon.static_line.reeled" : "radaraddon.static_line.nothing_to_reel", ChatFormatting.GRAY);
			if (any) {
				level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
			}
			return InteractionResult.CONSUME;
		}
		if (!ParachutePacks.worn(player)) {
			tell(sp, "radaraddon.static_line.need_pack", ChatFormatting.YELLOW);
			return InteractionResult.CONSUME;
		}
		if (player.isPassenger()) {
			tell(sp, "radaraddon.static_line.seated", ChatFormatting.YELLOW);
			return InteractionResult.CONSUME;
		}
		if (StaticLineHooks.onSameCable(sp, level, pos)) {
			StaticLineHooks.unhook(sp, "radaraddon.static_line.unhooked_by_hand");
			level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.8F, 1.1F);
			return InteractionResult.CONSUME;
		}
		StaticLineHooks.hook(sp, cable);
		level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.9F, 0.8F);
		return InteractionResult.CONSUME;
	}

	static void tell(ServerPlayer p, String key, ChatFormatting style) {
		p.displayClientMessage(Component.translatable(key).withStyle(style), true);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new StaticLineCableBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, ParachuteRegistry.STATIC_LINE_CABLE_BE.get(), StaticLineCableBlockEntity::serverTick);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("block.radaraddon.static_line_cable.tip1").withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("block.radaraddon.static_line_cable.tip2").withStyle(ChatFormatting.GRAY));
	}
}
