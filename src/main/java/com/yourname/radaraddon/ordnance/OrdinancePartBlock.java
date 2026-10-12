package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 弹头 / 中间装药 / 发动机：FaceAttached，允许叠在另一段上（不要求邻面 sturdy）。
 */
public class OrdinancePartBlock extends FaceAttachedHorizontalDirectionalBlock implements IWrenchable {

	private final OrdinanceKind kind;

	public OrdinancePartBlock(OrdinanceKind kind) {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(1.5F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		this.kind = kind;
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(FACE, AttachFace.FLOOR)
				.setValue(OrdinanceLook.LEGACY, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, FACE, OrdinanceLook.LEGACY);
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		InteractionResult result = OrdinanceLook.toggle(state, context);
		if (result.consumesAction() && !context.getLevel().isClientSide()) {
			playRotateSound(context.getLevel(), context.getClickedPos());
		}
		return result;
	}

	@Override
	public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
		return originalState;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState inherit = inheritNeighborPose(ctx, defaultBlockState());
		return inherit != null ? inherit : super.getStateForPlacement(ctx);
	}

	/** 贴着已有弹段放时抄它的 FACE/FACING，避免一根弹里朝向全乱。 */
	@Nullable
	public static BlockState inheritNeighborPose(BlockPlaceContext ctx, BlockState self) {
		if (ctx == null || self == null) {
			return null;
		}
		BlockPos npos = ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite());
		BlockState ns = ctx.getLevel().getBlockState(npos);
		if (OrdinanceKind.of(ns) == null
				|| !ns.hasProperty(FACE)
				|| !ns.hasProperty(FACING)
				|| !self.hasProperty(FACE)
				|| !self.hasProperty(FACING)) {
			return null;
		}
		BlockState posed = self.setValue(FACE, ns.getValue(FACE)).setValue(FACING, ns.getValue(FACING));
		return OrdinanceLook.copyFrom(ns, posed);
	}

	public OrdinanceKind kind() {
		return kind;
	}

	@Override
	public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return true;
	}

	@Override
	public BlockState updateShape(BlockState state, Direction facing, BlockState facingState,
			LevelAccessor level, BlockPos pos, BlockPos facingPos) {
		return state;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return shaft(getConnectedDirection(state));
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) {
		return true;
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
		return 0;
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("block.radaraddon.ordinance_part.description_0"));
		list.add(Component.translatable("block.radaraddon.ordinance_look.wrench"));
		switch (kind) {
			case MOTOR -> list.add(Component.translatable("block.radaraddon.ordinance_thruster.description_1"));
			case CHARGE -> list.add(Component.translatable("block.radaraddon.ordinance_inline_warhead.description_1"));
			case NOSE -> list.add(Component.translatable("block.radaraddon.ordinance_heavy_warhead.description_1"));
			case NOSE_AP -> list.add(Component.translatable("block.radaraddon.ordinance_warhead_ap.description_1"));
			case NOSE_GAS -> list.add(Component.translatable("block.radaraddon.ordinance_warhead_gas.description_1"));
			case NOSE_NUKE -> list.add(Component.translatable("block.radaraddon.ordinance_warhead_nuke.description_1"));
			case NOSE_CLUSTER -> list.add(Component.translatable("block.radaraddon.ordinance_warhead_cluster.description_1"));
			case NOSE_NAPALM -> list.add(Component.translatable("block.radaraddon.ordinance_warhead_napalm.description_1"));
			case GUIDE_SARH -> list.add(Component.translatable("block.radaraddon.ordinance_guide_sarh.description_1"));
			case GUIDE_ARH -> list.add(Component.translatable("block.radaraddon.ordinance_guide_arh.description_1"));
			case GUIDE_LASER -> list.add(Component.translatable("block.radaraddon.ordinance_guide_laser.description_1"));
			case ECM -> list.add(Component.translatable("block.radaraddon.ordinance_ecm.description_1"));
			case FILLER -> list.add(Component.translatable("block.radaraddon.ordinance_charge.description_1"));
			default -> {
			}
		}
	}

	static VoxelShape shaft(Direction axis) {
		return switch (axis) {
			case UP, DOWN -> box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0);
			case NORTH, SOUTH -> box(4.0, 4.0, 0.0, 12.0, 12.0, 16.0);
			default -> box(0.0, 4.0, 4.0, 16.0, 12.0, 12.0);
		};
	}

	/** 子类可调 protected {@code getConnectedDirection}。 */
	public static Direction launchAxis(BlockState state) {
		return getConnectedDirection(state);
	}
}
