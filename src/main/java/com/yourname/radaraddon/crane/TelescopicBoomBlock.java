package com.yourname.radaraddon.crane;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Telescopic steel boom section (PL-011). FACING is the extension direction. Same-facing sections in a row are one boom;
 * the front one ({@link #TIP}, kept by the block itself) is the hub: inside a turret structure the blocks in front of it
 * become the next level, which slides out by up to N blocks (OrdinanceTelNestOps KIND_BOOM). Must stay a top-level class.
 */
public class TelescopicBoomBlock extends Block implements EntityBlock, IWrenchable {

	public static final DirectionProperty FACING = BlockStateProperties.FACING;
	/** No same-facing section in front: this section is the boom's tip (the hub of the next level). */
	public static final BooleanProperty TIP = BooleanProperty.create("tip");

	public TelescopicBoomBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(3.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TIP, Boolean.TRUE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, TIP);
	}

	public static boolean isBoom(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof TelescopicBoomBlock;
	}

	/** The tip of a boom: the only section that is a hub. */
	public static boolean isTip(@Nullable BlockState state) {
		return isBoom(state) && state.getValue(TIP);
	}

	@Nullable
	public static Direction facingOf(@Nullable BlockState state) {
		return isBoom(state) ? state.getValue(FACING) : null;
	}

	/** {@code ahead} continues a boom facing {@code facing} (same block, same direction). */
	public static boolean continues(Direction facing, @Nullable BlockState ahead) {
		return isBoom(ahead) && ahead.getValue(FACING) == facing;
	}

	private static BlockState withTip(BlockState state, BlockGetter level, BlockPos pos) {
		Direction f = state.getValue(FACING);
		return state.setValue(TIP, !continues(f, level.getBlockState(pos.relative(f))));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getNearestLookingDirection();
		// clicking the end face of a boom extends that boom: take its direction
		BlockState against = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite()));
		if (isBoom(against) && against.getValue(FACING).getAxis() == ctx.getClickedFace().getAxis()) {
			facing = against.getValue(FACING);
		}
		return withTip(defaultBlockState().setValue(FACING, facing), ctx.getLevel(), ctx.getClickedPos());
	}

	@Override
	public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos,
			BlockPos neighborPos) {
		if (dir == state.getValue(FACING)) {
			return state.setValue(TIP, !continues(dir, neighbor));
		}
		return state;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** Wrench a face: the boom extends toward it; wrench the face it already points at: reverse. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		Direction clicked = context.getClickedFace();
		Direction next = state.getValue(FACING) == clicked ? clicked.getOpposite() : clicked;
		if (!level.isClientSide()) {
			level.setBlock(pos, withTip(state.setValue(FACING, next), level, pos), 3);
		}
		return InteractionResult.SUCCESS;
	}

	/** Empty hand: show sections / reach; sneaking: toggle redstone control. */
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (player == null || !player.getItemInHand(hand).isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		Direction f = state.getValue(FACING);
		BlockPos tip = pos;
		for (int i = 0; i < TelescopicBoomMath.MAX_SECTIONS * 2 && continues(f, level.getBlockState(tip.relative(f))); i++) {
			tip = tip.relative(f);
		}
		final BlockPos tipPos = tip;
		int n = TelescopicBoomMath.chainLength(k -> continues(f, level.getBlockState(tipPos.relative(f, -k))));
		boolean redstone = true;
		if (level.getBlockEntity(tipPos) instanceof TelescopicBoomBlockEntity be) {
			if (player.isShiftKeyDown()) {
				be.setRedstone(!be.redstone());
			}
			redstone = be.redstone();
		}
		player.displayClientMessage(Component.translatable("radaraddon.telescopic_boom.status", n,
				(int) TelescopicBoomMath.length(n, 0), (int) TelescopicBoomMath.length(n, n),
				Component.translatable(redstone ? "radaraddon.telescopic_boom.redstone_on"
						: "radaraddon.telescopic_boom.redstone_off")), true);
		return InteractionResult.CONSUME;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.telescopic_boom.tooltip").withStyle(ChatFormatting.GRAY));
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TelescopicBoomBlockEntity(RadarAddonMod.TELESCOPIC_BOOM_BE.get(), pos, state);
	}
}
