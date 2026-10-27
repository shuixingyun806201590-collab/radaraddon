package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 电磁弹射轨道段（EM-1 P2 新 ID {@code emals_track}）。顶层类。
 * <p>
 * 整块、顶面与甲板齐平：顶面是带中央槽的甲板钢板（梭车在槽里跑），侧面是直线感应电机的定子段。
 * FACING = 弹射方向（放置时玩家面朝方向）。同一直线、同朝向的连续段 = 一条弹射器（8–128 段）；
 * 起点 / 中段 / 末端按前后相邻段自动判定（{@link EmalsTrackPart}），末端 {@link CatapultTuning#BRAKE_ZONE} 段是梭车制动段。
 * 只有**起点段**带方块实体（{@link EmalsTrackBlockEntity} = 弹射器本体）；段的位置变了（前面接上 / 后面拆掉）就跟着增删。
 * 控制台在绑定模式时，空手右键任一段 = 把这条轨道绑到那台控制台（母舰已组装也行）。
 */
public class EmalsTrackBlock extends Block implements IBE<EmalsTrackBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<EmalsTrackPart> PART = EnumProperty.create("part", EmalsTrackPart.class);

	public EmalsTrackBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, EmalsTrackPart.START));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		return partFor(defaultBlockState().setValue(FACING, facing), ctx.getLevel(), ctx.getClickedPos());
	}

	@Override
	public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos,
			BlockPos neighborPos) {
		if (dir.getAxis() != state.getValue(FACING).getAxis()) return state;
		return partFor(state, level, pos);
	}

	/** 前后都看：后面没有同向段 = 起点；后面有、前面没有 = 末端；前后都有 = 中段。 */
	static BlockState partFor(BlockState state, BlockGetter level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		boolean back = sameTrack(level.getBlockState(pos.relative(facing.getOpposite())), facing);
		boolean front = sameTrack(level.getBlockState(pos.relative(facing)), facing);
		EmalsTrackPart part = !back ? EmalsTrackPart.START : front ? EmalsTrackPart.MID : EmalsTrackPart.END;
		return state.setValue(PART, part);
	}

	/** 同一条弹射器的相邻段：同方块、同朝向。 */
	public static boolean sameTrack(BlockState s, Direction facing) {
		return s.getBlock() instanceof EmalsTrackBlock && s.getValue(FACING) == facing;
	}

	/** 只有起点段建方块实体。 */
	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(PART) == EmalsTrackPart.START ? new EmalsTrackBlockEntity(pos, state) : null;
	}

	/** 起点段变成中段 / 末端（后面又接了一段）或被拆掉：撤掉弹射器本体（invalidate 里中止、脱钩）。 */
	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		boolean wasStart = state.getValue(PART) == EmalsTrackPart.START;
		boolean staysStart = newState.getBlock() == this && newState.getValue(PART) == EmalsTrackPart.START;
		if (wasStart && !staysStart) {
			IBE.onRemove(state, level, pos, newState);
			level.removeBlockEntity(pos);
			return;
		}
		super.onRemove(state, level, pos, newState, moving);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		BlockPos controller = EmalsBindMode.take(player.getUUID(), level.dimension(), level.getGameTime());
		if (controller == null) return InteractionResult.PASS;
		BlockPos start = EmalsTrackGeom.startOf(level, pos);
		if (start != null && level.getBlockEntity(controller) instanceof EmalsControllerBlockEntity console) {
			console.bindTo(start, player);
		} else {
			player.displayClientMessage(Component.translatable("radaraddon.emals.bind_failed"), true);
		}
		return InteractionResult.SUCCESS;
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
	public Class<EmalsTrackBlockEntity> getBlockEntityClass() {
		return EmalsTrackBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends EmalsTrackBlockEntity> getBlockEntityType() {
		return RadarAddonMod.EMALS_TRACK_BE.get();
	}
}
