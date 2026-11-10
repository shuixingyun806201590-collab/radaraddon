package com.yourname.radaraddon.rappel;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * RP-1 rappel anchor (绳降挂架): hung under a beam / the belly of a helicopter (any VS ship, or a building). Deployed, a
 * rope hangs straight down (world) from its bottom face to the ground or a deck below, at most RappelMath.MAX_LENGTH;
 * players climb it as a crane rope and slide down fast. Right click toggles it; a redstone signal holds it down (the
 * rising / falling edge sets it, like a trapdoor). The rope's state is the block state (synced by vanilla). Top-level class.
 */
public class RappelAnchorBlock extends BaseEntityBlock {

	public static final BooleanProperty DEPLOYED = BooleanProperty.create("deployed");
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/**
	 * Mount plate on top; the hoist (cheeks, drum, motor, axle cap); the fairlead and exit eye under it (the rope leaves
	 * the bottom face's centre). The model: tools/ai/gen_rappel_art.py.
	 */
	private static final VoxelShape SHAPE = Shapes.or(box(1, 14, 1, 15, 16, 15), box(1.4, 4.5, 4, 15.6, 14.5, 12),
			box(5.3, 0, 5.6, 10.7, 4.5, 10.4));

	public RappelAnchorBlock() {
		super(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(DEPLOYED, false).setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(DEPLOYED, POWERED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		boolean powered = ctx.getLevel().hasNeighborSignal(ctx.getClickedPos());
		return defaultBlockState().setValue(POWERED, powered).setValue(DEPLOYED, powered);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!level.isClientSide()) {
			set(level, pos, state.cycle(DEPLOYED));
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moving) {
		if (level.isClientSide()) {
			return;
		}
		boolean powered = level.hasNeighborSignal(pos);
		if (powered != state.getValue(POWERED)) {
			set(level, pos, state.setValue(POWERED, powered).setValue(DEPLOYED, powered));
		}
	}

	private static void set(Level level, BlockPos pos, BlockState next) {
		BlockState was = level.getBlockState(pos);
		level.setBlock(pos, next, Block.UPDATE_ALL);
		if (was.getValue(DEPLOYED) != next.getValue(DEPLOYED)) {
			level.playSound(null, pos, next.getValue(DEPLOYED) ? SoundEvents.LEASH_KNOT_PLACE : SoundEvents.CHAIN_PLACE,
					SoundSource.BLOCKS, 0.8F, next.getValue(DEPLOYED) ? 0.8F : 1.1F);
		}
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RappelAnchorBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return createTickerHelper(type, RappelRegistry.ANCHOR_BE.get(), RappelAnchorBlockEntity::tick);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tip, TooltipFlag flag) {
		tip.add(Component.translatable("radaraddon.rappel_anchor.tooltip").withStyle(net.minecraft.ChatFormatting.GRAY));
		tip.add(Component.translatable("radaraddon.rappel_anchor.tooltip2").withStyle(net.minecraft.ChatFormatting.GRAY));
	}
}
