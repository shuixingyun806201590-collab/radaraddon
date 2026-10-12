package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.yourname.radaraddon.bread.procedures.Groundmissile1chennelProcedure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * 模块化药心：与 {@code ordinance_guide_arh} 同一段主动制导中段。
 */
public class OrdinanceCoreBlock extends FaceAttachedHorizontalDirectionalBlock implements EntityBlock, IWrenchable {

	public static final String NBT_RS = "ord_rs";

	public OrdinanceCoreBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(1.5F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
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
		BlockState inherit = OrdinancePartBlock.inheritNeighborPose(ctx, defaultBlockState());
		return inherit != null ? inherit : super.getStateForPlacement(ctx);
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
		return OrdinancePartBlock.shaft(getConnectedDirection(state));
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
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState state, Level world, BlockPos pos, net.minecraft.world.level.block.Block neighbor,
			BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
		pulseRedstone(world, pos);
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (OrdinanceLook.heldWrench(player)) {
			return InteractionResult.PASS;
		}
		handleSetter(world, pos, player, hand);
		return InteractionResult.SUCCESS;
	}

	/** 红石上升沿：四段中段共用。 */
	public static void pulseRedstone(Level world, BlockPos pos) {
		if (world == null || pos == null || world.isClientSide() || !(world instanceof ServerLevel sl)) {
			return;
		}
		boolean powered = world.getBestNeighborSignal(pos) > 0;
		BlockEntity be = world.getBlockEntity(pos);
		CompoundTag tag = be != null ? be.getPersistentData() : null;
		boolean was = tag != null && tag.getBoolean(NBT_RS);
		if (tag != null) {
			tag.putBoolean(NBT_RS, powered);
			be.setChanged();
		}
		if (powered && !was) {
			OrdinanceLayout layout = OrdinanceScan.scanFrom(sl, pos);
			BlockPos fireAt = layout != null && layout.corePos() != null ? layout.corePos() : pos;
			OrdinanceLaunch.tryFire(sl, fireAt);
		}
	}

	/** 坐标/频道设置器：四段中段共用。 */
	public static void handleSetter(Level world, BlockPos pos, Player player, InteractionHand hand) {
		if (world == null || pos == null || player == null) {
			return;
		}
		Groundmissile1chennelProcedure.execute(world, pos.getX(), pos.getY(), pos.getZ(), player);
		BlockEntity be = world.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		be.setChanged();
		if (!world.isClientSide() && player.getItemInHand(hand).isEmpty()) {
			CompoundTag tag = be.getPersistentData();
			if (tag.getBoolean("\u5750\u6807\u6A21\u5F0F")) {
				player.displayClientMessage(Component.literal("GPS "
						+ (int) tag.getDouble("target_x") + " "
						+ (int) tag.getDouble("target_y") + " "
						+ (int) tag.getDouble("target_z")), true);
			} else if (tag.getBoolean("\u9501\u5B9A\u6A21\u5F0F")) {
				player.displayClientMessage(Component.literal("CH " + tag.getString("\u9891\u9053")), true);
			} else {
				player.displayClientMessage(Component.translatable("block.radaraddon.ordinance_core.unaimed"), true);
			}
		}
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new OrdinanceCoreBlockEntity(pos, state);
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("block.radaraddon.ordinance_core.description_0"));
		list.add(Component.translatable("block.radaraddon.ordinance_core.description_1"));
		list.add(Component.translatable("block.radaraddon.ordinance_core.description_2"));
		list.add(Component.translatable("block.radaraddon.ordinance_look.wrench"));
	}
}
