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
 * GAN-2 gantry base (龙门吊行走座, PL-015 gantry crane; user 11-05: "按照这个吊机的设计思路设计龙门吊"): the flat crane's base
 * turned on its side. Placed at the end of a line of heavy rail (CraneRailBlock), one block above it, its front
 * (HORIZONTAL_FACING) along the rail - where the player looks; the gantry is built from the front face (the near leg's
 * foot on the rail in front of it). Same block entity class as the crane base (CraneBaseBlockEntity, own type): the root
 * travels along the front instead of slewing (CraneRigLayout TRAVEL), as far as the rail goes. Faces as seen standing
 * behind it looking along the rail: the back is its own Create shaft (travel, takes stress as a bearing), the left reads
 * the shaft touching it (trolley / slide), the right (hoist). A redstone signal on any face assembles, losing it puts the
 * crane back (the lamp on top); an empty-hand right click works too. Top-level class.
 */
public class CraneGantryBaseBlock extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity> {

	/** A redstone signal on any face (the lamp on top lights up). */
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	public CraneGantryBaseBlock() {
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

	/** The front along the rail: where the placing player looks; lit if a signal is already there (it does not assemble). */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction front = context.getHorizontalDirection();
		return defaultBlockState().setValue(HORIZONTAL_FACING, front)
				.setValue(POWERED, powered(context.getLevel(), context.getClickedPos(), front));
	}

	/**
	 * A redstone signal into any face but the front (review 2: the front holds the gantry's foot - a lever or redstone
	 * block on it would be carried off by the assembly, the signal would go, the crane come back, the signal return...).
	 */
	static boolean powered(Level level, BlockPos pos, Direction front) {
		for (Direction d : Direction.values()) {
			if (d != front && level.getSignal(pos.relative(d), d) > 0) {
				return true;
			}
		}
		return false;
	}

	/** Review 4: while the gantry is assembled the wrench does not turn the base (that would turn the whole travel). */
	@Override
	public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
		CraneBaseBlockEntity be = getBlockEntity(context.getLevel(), context.getClickedPos());
		if (be != null && be.assembled()) {
			return InteractionResult.PASS;
		}
		return super.onWrenched(state, context);
	}

	/** Only the back is a Create shaft (the travel; this base's one network); left and right only read (CraneBaseFaces). */
	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == state.getValue(HORIZONTAL_FACING).getOpposite();
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getAxis();
	}

	// ---- RIG-6 redstone, as Create Big Cannons' cannon mount: a neighbour change only schedules a block tick ----

	@Override
	@SuppressWarnings("deprecation")
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {
		super.neighborChanged(state, level, pos, block, fromPos, isMoving);
		scheduleCheck(level, pos);
	}

	/** After Create's own handling: compared once more (as the crane base). */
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
		boolean powered = powered(level, pos, state.getValue(HORIZONTAL_FACING));
		if (powered == state.getValue(POWERED)) {
			return;
		}
		level.setBlock(pos, state.setValue(POWERED, powered), 3);
		withBlockEntityDo(level, pos, be -> be.requestAssembly(powered));
	}

	/** Redstone dust on any side but the front turns into it (side: from the dust toward this block). */
	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction side) {
		return side != null && side != state.getValue(HORIZONTAL_FACING).getOpposite();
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
		return RadarAddonMod.CRANE_GANTRY_BASE_BE.get();
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_gantry_base.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
