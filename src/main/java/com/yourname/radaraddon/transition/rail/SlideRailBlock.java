package com.yourname.radaraddon.transition.rail;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.transition.ShipToCarriage;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * CVBG-RAIL-1 (user 11-12: "vs实体下方和地面上各有滑轨方块"): the slide rail. One block for both places:
 * <ul>
 *   <li>on a VS ship (its underside): empty-hand use selects that ship for installing ({@link RailSelection});</li>
 *   <li>on the ground: empty-hand use installs the selected ship onto the line of rails it belongs to
 *       ({@link ShipToCarriage});</li>
 *   <li>Create's wrench toggles {@link #END_STOP} (a buffer: a carriage running off this end stops instead of becoming a
 *       ship again) - wrench only, so it is never toggled by mistake.</li>
 * </ul>
 * Shape as the gantry rail (a 12 px bed and a rail along {@link #AXIS}). No block entity. Top-level class.
 * <p>CVBG-RAIL-2 §3.3: {@link #SLOPE} is the rail's wedge ({@link RampShape#stateIndex}; 0 = flat), set by
 * {@link RampShaper} when a rail of the line is placed or removed; a wedge collides as four steps along the rail
 * ({@link RampShape#boxTops}).
 */
public class SlideRailBlock extends Block implements IWrenchable {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	public static final BooleanProperty END_STOP = BooleanProperty.create("end_stop");
	/** RAIL-2 §3.3: 0 = flat, 1..72 = wedge (w, j, dir) by {@link RampShape#stateIndex}. */
	public static final IntegerProperty SLOPE = IntegerProperty.create("slope", 0, RampShape.MAX_STATE);

	private static final VoxelShape BED = Block.box(0, 0, 0, 16, 12, 16);
	private static final VoxelShape ALONG_Z = Shapes.or(BED, Block.box(5, 12, 0, 11, 16, 16));
	private static final VoxelShape ALONG_X = Shapes.or(BED, Block.box(0, 12, 5, 16, 16, 11));
	/** Wedge shapes per [axis X = 0 / Z = 1][slope]: four full-width steps along +u at {@link RampShape#boxTops}. */
	private static final VoxelShape[][] WEDGES = new VoxelShape[2][RampShape.MAX_STATE + 1];

	static {
		for (int s = 1; s <= RampShape.MAX_STATE; s++) {
			double[] tops = RampShape.boxTops(s);
			VoxelShape x = Shapes.empty(), z = Shapes.empty();
			for (int q = 0; q < 4; q++) {
				double top = 16.0 * tops[q];
				x = Shapes.or(x, Block.box(4 * q, 0, 0, 4 * q + 4, top, 16));
				z = Shapes.or(z, Block.box(0, 0, 4 * q, 16, top, 4 * q + 4));
			}
			WEDGES[0][s] = x.optimize();
			WEDGES[1][s] = z.optimize();
		}
	}

	public SlideRailBlock() {
		this(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 10.0F).sound(SoundType.METAL).noOcclusion()
				.pushReaction(PushReaction.BLOCK));
	}

	protected SlideRailBlock(BlockBehaviour.Properties props) {
		super(props);
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(END_STOP, false).setValue(SLOPE, 0));
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		boolean x = state.getValue(AXIS) == Direction.Axis.X;
		int s = state.getValue(SLOPE);
		if (s != 0) {
			return WEDGES[x ? 0 : 1][s];
		}
		return x ? ALONG_X : ALONG_Z;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, END_STOP, SLOPE);
	}

	/** Along where the placing player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
	}

	/** A turned or mirrored rail is flat until its line next re-shapes (RAIL-2 §3.3: the wedge's direction would be wrong). */
	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		BlockState s = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90
				? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
		return rotation == Rotation.NONE ? s : s.setValue(SLOPE, 0);
	}

	@Override
	@SuppressWarnings("deprecation")
	public BlockState mirror(BlockState state, Mirror mirror) {
		return mirror == Mirror.NONE ? state : state.setValue(SLOPE, 0);
	}

	/** RAIL-2 §3.3: a rail placed (or turned into another rail block / axis) re-shapes its line - behind the three guards. */
	@Override
	@SuppressWarnings("deprecation")
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean isMoving) {
		super.onPlace(state, level, pos, old, isMoving);
		RampShaper.onPlaced(state, level, pos, old, isMoving);
	}

	/** RAIL-2 §3.3: a rail removed (or replaced by anything but itself on the same axis) re-shapes from both neighbours. */
	@Override
	@SuppressWarnings("deprecation")
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		super.onRemove(state, level, pos, newState, isMoving);
		RampShaper.onRemoved(state, level, pos, newState, isMoving);
	}

	@Override
	@SuppressWarnings("deprecation")
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		// main hand only, and it must be empty (review low item: an off-hand use with an item in the main hand is not a click)
		if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return InteractionResult.PASS;
		}
		Object ship = VsPhysics.shipAt(sl, pos);
		if (ship != null) {
			RailSelection.select(sp, VsPhysics.shipId(ship), pos);
			sp.displayClientMessage(Component.translatable("radaraddon.slide_rail.selected").withStyle(ChatFormatting.GREEN), true);
		} else {
			ShipToCarriage.install(sp, sl, pos);
		}
		return InteractionResult.CONSUME;
	}

	/** Wrench: toggle the buffer. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		if (!level.isClientSide()) {
			BlockState next = state.cycle(END_STOP);
			level.setBlock(context.getClickedPos(), next, Block.UPDATE_ALL);
			Player p = context.getPlayer();
			if (p != null) {
				p.displayClientMessage(Component.translatable(next.getValue(END_STOP) ? "radaraddon.slide_rail.stop_on"
						: "radaraddon.slide_rail.stop_off"), true);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.slide_rail.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
