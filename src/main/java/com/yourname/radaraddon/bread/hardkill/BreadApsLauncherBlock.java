package com.yourname.radaraddon.bread.hardkill;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;

/**
 * Vehicle APS launcher (aps_type_{1,2,3}_{green,sand}). Bread 2.7.0 states (facing, powered) and properties; switching
 * is tightened to a redstone rising edge, plus sneak + empty hand. It ticks only while powered (no scheduleTick).
 */
public class BreadApsLauncherBlock extends Block implements EntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/** BREAD-B2A-2: rounds left, appearance only (the slot stays the truth); 0..2 for types 1 / 3, 0..4 for type 2. */
	public static final IntegerProperty ROUNDS_2 = IntegerProperty.create("rounds", 0, 2);
	public static final IntegerProperty ROUNDS_4 = IntegerProperty.create("rounds", 0, 4);
	/** createBlockStateDefinition runs inside Block's constructor, before our fields: the capacity is handed over here. */
	private static final ThreadLocal<Integer> BUILDING = new ThreadLocal<>();
	private final BreadApsColor color;
	private final int capacity;
	private final Supplier<? extends BlockEntityType<BreadApsBlockEntity>> entityType;

	public BreadApsLauncherBlock(BreadApsColor color, int capacity, Supplier<? extends BlockEntityType<BreadApsBlockEntity>> entityType) {
		super(properties(capacity));
		BUILDING.remove();
		this.color = color;
		this.capacity = capacity;
		this.entityType = entityType;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false).setValue(roundsProperty(capacity), 0));
	}

	private static BlockBehaviour.Properties properties(int capacity) {
		BUILDING.set(capacity);
		return BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1.0F, 10.0F).noOcclusion().isRedstoneConductor((s, g, p) -> false);
	}

	public static IntegerProperty roundsProperty(int capacity) {
		return capacity > 2 ? ROUNDS_4 : ROUNDS_2;
	}

	public IntegerProperty roundsProperty() {
		return roundsProperty(capacity);
	}

	public BreadApsColor color() {
		return color;
	}

	public int capacity() {
		return capacity;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		Integer cap = BUILDING.get();
		builder.add(FACING, POWERED, roundsProperty(cap == null ? 2 : cap));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(POWERED, false).setValue(roundsProperty(), 0);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new BreadApsBlockEntity(entityType.get(), pos, state);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || !state.getValue(POWERED) || type != entityType.get()) {
			return null;
		}
		return (l, p, s, be) -> BreadApsEngage.tick(l, p, s, (BreadApsBlockEntity) be);
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, level, pos, neighbor, fromPos, moving);
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof BreadApsBlockEntity be)) {
			return;
		}
		int signal = level.getBestNeighborSignal(pos);
		boolean rising = be.signal() == 0 && signal > 0;
		be.setSignal(signal);
		if (rising) {
			toggle(server, pos, state, be, null);
		}
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		boolean ammo = held.is(MianbaosModernwarfareModItems.AP_SAMMO.get());
		boolean toggleBySneak = held.isEmpty() && player.isShiftKeyDown();
		if (!ammo && !toggleBySneak) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof BreadApsBlockEntity be)) {
			return InteractionResult.SUCCESS;
		}
		if (ammo) {
			reload(state, player, held, be);
		} else {
			toggle(server, pos, state, be, player);
		}
		return InteractionResult.CONSUME;
	}

	private void reload(BlockState state, Player player, ItemStack held, BreadApsBlockEntity be) {
		if (state.getValue(POWERED)) {
			player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.reload_off_first"), true);
			return;
		}
		int need = capacity - be.rounds();
		if (need <= 0) {
			player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.full", be.rounds()), true);
			return;
		}
		int take = player.getAbilities().instabuild ? need : Math.min(need, held.getCount());
		be.addRounds(take);
		if (!player.getAbilities().instabuild) {
			held.shrink(take);
		}
		player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.loaded", be.rounds()), true);
	}

	/** On needs rounds and a base of the same colour directly below; off always works. */
	void toggle(ServerLevel level, BlockPos pos, BlockState state, BreadApsBlockEntity be, Player player) {
		if (state.getValue(POWERED)) {
			level.setBlock(pos, state.setValue(POWERED, false), 3);
			BreadApsEngage.play(level, pos, "aps_off", 1.0F);
			return;
		}
		boolean base = level.getBlockState(pos.below()).getBlock() instanceof BreadApsBaseBlock b && b.color() == color;
		if (!base || be.rounds() <= 0) {
			if (player != null) {
				player.displayClientMessage(Component.translatable(base ? "message.radaraddon.bread_aps.no_rounds" : "message.radaraddon.bread_aps.no_base"), true);
			}
			return;
		}
		level.setBlock(pos, state.setValue(POWERED, true), 3);
		BreadApsEngage.play(level, pos, "aps_on", 1.0F);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		if (!state.is(newState.getBlock())) {
			if (level.getBlockEntity(pos) instanceof BreadApsBlockEntity be) {
				Containers.dropContents(level, pos, be);
				level.updateNeighbourForOutputSignal(pos, this);
			}
			super.onRemove(state, level, pos, newState, moving);
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, @javax.annotation.Nullable BlockGetter level, java.util.List<Component> list, net.minecraft.world.item.TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("tooltip.radaraddon.bread_aps"));
	}

	@Override
	public boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof BreadApsBlockEntity be && be.rounds() > 0 ? Math.max(1, 15 * be.rounds() / capacity) : 0;
	}
}
