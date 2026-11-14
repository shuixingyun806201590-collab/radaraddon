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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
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
 */
public class SlideRailBlock extends Block implements IWrenchable {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	public static final BooleanProperty END_STOP = BooleanProperty.create("end_stop");

	private static final VoxelShape BED = Block.box(0, 0, 0, 16, 12, 16);
	private static final VoxelShape ALONG_Z = Shapes.or(BED, Block.box(5, 12, 0, 11, 16, 16));
	private static final VoxelShape ALONG_X = Shapes.or(BED, Block.box(0, 12, 5, 16, 16, 11));

	public SlideRailBlock() {
		this(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 10.0F).sound(SoundType.METAL).noOcclusion()
				.pushReaction(PushReaction.BLOCK));
	}

	protected SlideRailBlock(BlockBehaviour.Properties props) {
		super(props);
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(END_STOP, false));
	}

	@Override
	@SuppressWarnings("deprecation")
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, END_STOP);
	}

	/** Along where the placing player looks. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90
				? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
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
