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
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

/**
 * Vehicle APS launcher (aps_type_{1,2,3}_{green,sand}). Bread 2.7.0 states (facing, powered) and properties; switching
 * is tightened to a redstone rising edge, plus sneak + empty hand. Off launchers only reconcile dirty display state.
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
	private final BreadApsKind kind;

	/** {@code kind}: ROTATING (base station, turns its head; all three types since B2A-2 r3) or VEHICLE (fixed cone). */
	public BreadApsLauncherBlock(BreadApsColor color, int capacity, BreadApsKind kind, Supplier<? extends BlockEntityType<BreadApsBlockEntity>> entityType) {
		super(properties(capacity));
		BUILDING.remove();
		this.color = color;
		this.capacity = capacity;
		this.entityType = entityType;
		this.kind = kind;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false).setValue(roundsProperty(capacity), 0));
	}

	private static BlockBehaviour.Properties properties(int capacity) {
		BUILDING.set(capacity);
		return BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1.0F, 10.0F).noOcclusion().dynamicShape().isRedstoneConductor((s, g, p) -> false);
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

	public BreadApsKind kind() {
		return kind;
	}

	/** Drawn by BreadApsHeadRenderer (head turn, and the turret turn when live); a fixed launcher's head just stays at 0. */
	@Override
	public net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
		return net.minecraft.world.level.block.RenderShape.INVISIBLE;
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

	/** B2A-2 3.4: empty on a live turret (the placeholder cell collides); a full cube otherwise, as before. */
	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return com.yourname.radaraddon.turret.TurretFrames.live(level, pos) ? Shapes.empty() : Shapes.block();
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
		if (type != entityType.get()) {
			return null;
		}
		if (level.isClientSide()) {
			// the client turns its own head toward the synced target (no per-tick packets)
			return state.getValue(POWERED) && kind == BreadApsKind.ROTATING ? (l, p, s, be) -> ((BreadApsBlockEntity) be).turnHead() : null;
		}
		return (l, p, s, be) -> {
			BreadApsBlockEntity aps = (BreadApsBlockEntity) be;
			aps.syncRoundsIfNeeded();
			BlockState current = aps.getBlockState();
			if (current.getValue(POWERED)) BreadApsEngage.tick(l, p, current, aps);
		};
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
		if (held.isEmpty() && !player.isShiftKeyDown()) {
			if (!level.isClientSide() && ContraptionWeapons.blockEntity(level, pos) instanceof BreadApsBlockEntity be) {
				status(player, state, be);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		if (!ammo && !toggleBySneak) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel server) || !(ContraptionWeapons.blockEntity(level, pos) instanceof BreadApsBlockEntity be)) {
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
		if (be.sealedMagazine()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.sealed_status", be.rounds(), be.cooldown()), true);
			return;
		}
		if (be.getLevel() instanceof ServerLevel level) {
			com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.active(be, level.getGameTime());
			state = be.getBlockState();
		}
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
		if (com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.active(be, level.getGameTime())) {
			if (player != null) status(player, state, be);
			return;
		}
		state = ContraptionWeapons.state(level, pos);
		if (state.getValue(POWERED)) {
			ContraptionWeapons.setState(level, pos, state.setValue(POWERED, false), 3);
			be.resetHead();
			BreadApsEngage.play(level, pos, "aps_off", 1.0F);
			return;
		}
		if (!BreadApsPower.canStart(be.energy())) {
			BreadApsShipPower.refill(level, pos, be); // 3.3a: try neighbours / ship batteries at once before refusing
		}
		if (!BreadApsPower.canStart(be.energy())) {
			if (player != null) {
				player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.no_power", be.energy(), BreadApsPower.START_MIN), true);
			}
			return;
		}
		boolean base = ContraptionWeapons.state(level, pos.below()).getBlock() instanceof BreadApsBaseBlock b && b.color() == color;
		if (!base || be.rounds() <= 0) {
			if (player != null) {
				player.displayClientMessage(Component.translatable(base ? "message.radaraddon.bread_aps.no_rounds" : "message.radaraddon.bread_aps.no_base"), true);
			}
			return;
		}
		ContraptionWeapons.setState(level, pos, state.setValue(POWERED, true), 3);
		BreadApsEngage.play(level, pos, "aps_on", 1.0F);
	}

	/** Action bar: "power x / 40000 FE, n rounds, on / off". */
	public static void status(Player player, BlockState state, BreadApsBlockEntity be) {
		if (be.sealedMagazine()) {
			player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.sealed_status", be.rounds(), be.cooldown()), true);
			return;
		}
		if (be.getLevel() instanceof ServerLevel level && com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.active(be, level.getGameTime())) {
			player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.ai_status", be.cooldown(), be.rounds(), be.energy()), true);
			return;
		}
		state = be.getBlockState();
		player.displayClientMessage(Component.translatable("message.radaraddon.bread_aps.status", be.energy(), BreadApsPower.CAPACITY, be.rounds(),
				Component.translatable(state.getValue(POWERED) ? "message.radaraddon.bread_aps.on" : "message.radaraddon.bread_aps.off")), true);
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
