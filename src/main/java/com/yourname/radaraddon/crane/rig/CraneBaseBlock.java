package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * RIG-1 crane base (吊机回转座, PL-013 flat crane): build a crane on its top face from blocks (luff hinge, telescopic
 * boom, boom head + hook, glue anywhere); empty-hand right click assembles it into parts, again puts it back. RIG-6: the
 * front (horizontal, toward whoever placed it) takes redstone - a signal there assembles, losing it puts the crane back
 * (as Create Big Cannons' cannon mount); four shaft faces (CraneBaseFaces): the bottom is the base's own Create shaft
 * and slews it like a mechanical bearing facing up (RIG-3), the back luffs, the left extends, the right hoists (those
 * three only read the shaft touching them). Not an OrdinanceTelBlock (the old nesting must not take it for a turret).
 * Top-level class.
 */
public class CraneBaseBlock extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity> {

	/** RIG-6: a redstone signal at the front (the lamp on the model lights up). */
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	public CraneBaseBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(POWERED, Boolean.FALSE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(POWERED);
	}

	/** The front faces whoever placed it (a furnace does); lit if a signal is already there (it does not assemble). */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction front = context.getHorizontalDirection().getOpposite();
		return defaultBlockState().setValue(HORIZONTAL_FACING, front)
				.setValue(POWERED, frontPowered(context.getLevel(), context.getClickedPos(), front));
	}

	/** A redstone signal into the front face (as the cannon mount reads its faces, CannonMountBlock.hasNeighborSignal). */
	static boolean frontPowered(Level level, BlockPos pos, Direction front) {
		return level.getSignal(pos.relative(front), front) > 0;
	}

	/** RIG-6: only the bottom is a Create shaft (the base's one network); the other three faces only read (CraneBaseFaces). */
	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.DOWN;
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return Direction.Axis.Y;
	}

	// ---- RIG-6 redstone, as Create Big Cannons' cannon mount: a neighbour change only schedules a block tick ----

	@Override
	@SuppressWarnings("deprecation")
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
		super.neighborChanged(state, level, pos, block, fromPos, isMoving);
		scheduleCheck(level, pos);
	}

	/** After Create's own handling: the front may have turned (wrench), so the signal is compared once more. */
	@Override
	@SuppressWarnings("deprecation")
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
		super.onPlace(state, level, pos, oldState, isMoving);
		scheduleCheck(level, pos);
	}

	private void scheduleCheck(Level level, BlockPos pos) {
		if (!level.isClientSide() && !level.getBlockTicks().willTickThisTick(pos, this)) {
			level.scheduleTick(pos, this, 0);
		}
	}

	/**
	 * The front's signal against POWERED: changed - the state first (the lamp), then the block entity is asked for it
	 * (assembles / puts back in its own tick, later in this same server tick). Unchanged: nothing.
	 */
	@Override
	@SuppressWarnings("deprecation")
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean powered = frontPowered(level, pos, state.getValue(HORIZONTAL_FACING));
		if (powered == state.getValue(POWERED)) {
			return;
		}
		level.setBlock(pos, state.setValue(POWERED, powered), 3);
		withBlockEntityDo(level, pos, be -> be.requestAssembly(powered));
	}

	/** Redstone dust in front of the front face turns into it (side: from the dust toward this block). */
	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction side) {
		return side != null && side == state.getValue(HORIZONTAL_FACING).getOpposite();
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		// as Create's mechanical bearing: no building rights, nothing; sneaking passes (place blocks against it)
		if (!player.mayBuild()) {
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		if (!player.getItemInHand(hand).isEmpty()) {
			// 11-04 user: "右键没反应" - say why (a block to place or Create's wrench keep their own use, no hint)
			net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
			net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(held.getItem());
			if (hand == InteractionHand.MAIN_HAND && !level.isClientSide() && !(held.getItem() instanceof net.minecraft.world.item.BlockItem)
					&& (id == null || !id.toString().equals("create:wrench"))) {
				player.displayClientMessage(Component.translatable("message.radaraddon.crane_base.empty_hand"), true);
			}
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) {
			// as Create's bearing (assembleNextTick): assembled / put back in the block entity's own tick
			withBlockEntityDo(level, pos, be -> be.requestToggle(sp));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public Class<CraneBaseBlockEntity> getBlockEntityClass() {
		return CraneBaseBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends CraneBaseBlockEntity> getBlockEntityType() {
		return RadarAddonMod.CRANE_BASE_BE.get();
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_base.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
