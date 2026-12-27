package com.yourname.radaraddon.vehicle.wheel;

import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * GT-1 巨型履带部件的多方块放置 / 拆除（同 {@code LandingLensBlock}）：拿物品点一下，空间够就整个部件一次放下（点的那格 = 根格 part 0，
 * 沿玩家朝向往前、往上、往右铺开），不够就提示放不下；拆任意一格整个部件跟着拆，只有根格掉一个物品（战利品表按 part = 0）。
 * 部件放下 / 拆掉时 {@link #EPOCH} +1，主动轮据此重新识别整条履带（{@link GiantScan}）。
 */
public final class GiantParts {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final IntegerProperty PART = IntegerProperty.create("part", 0, GiantKind.MAX_PARTS - 1);
	/** 任意巨型部件放下 / 拆掉的计数（全服共用；主动轮发现变了就重扫）。 */
	public static final AtomicLong EPOCH = new AtomicLong();

	private GiantParts() {
	}

	/** 部件横向（格号 c 增加的方向）= 朝向的顺时针那侧。 */
	public static Direction lateral(Direction f) {
		return f.getClockWise();
	}

	public static BlockPos partPos(BlockPos root, Direction f, GiantKind k, int part) {
		int[] o = GiantSnap.offset(k, f.getStepX(), f.getStepZ(), part);   // a 沿 f、b 向上、c 沿 lateral(f)（离线测试同一份）
		return root.offset(o[0], o[1], o[2]);
	}

	public static BlockPos rootOf(BlockPos pos, BlockState state, GiantKind k) {
		Direction f = state.getValue(FACING);
		int part = state.getValue(PART);
		return pos.relative(f, -k.a(part)).below(k.b(part)).relative(lateral(f), -k.c(part));
	}

	@Nullable
	public static GiantKind kindOf(BlockState s) {
		Block b = s.getBlock();
		if (b instanceof GiantPartBlock g) return g.kind;
		if (b instanceof GiantKineticPartBlock g) return g.kind;
		return null;
	}

	/**
	 * GT-1 R1 任意一格巨型部件属于哪条成形履带的主动轮主块（只读已加载的方块实体）：主动轮 = 自己轴线 c 0 那头；负重轮 = 主块挂上时记的；
	 * 诱导轮 / 悬挂 = 主块识别时记在根格的（服务端）/ 客户端画面登记表（{@link GiantClientIndex}）。主块的摆法里没有这个部件 = null。
	 */
	@Nullable
	public static GiantSprocketBlockEntity master(Level level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		GiantKind k = kindOf(s);
		if (k == null) return null;
		Direction f = s.getValue(FACING);
		BlockPos root = rootOf(pos, s, k);
		BlockPos m = null;
		if (k == GiantKind.SPROCKET) {
			m = partPos(root, f, k, k.part(1, 1, 0));
		} else if (level.isLoaded(root)) {
			BlockEntity be = level.getBlockEntity(root);
			if (be instanceof GiantRoadBlockEntity rb) m = rb.sprocketPos();
			else if (be instanceof GiantPartBlockEntity pb) m = pb.master();
		}
		if (m == null && level.isClientSide) m = GiantClientIndex.master(root);
		if (m == null || !level.isLoaded(m)) return null;
		if (!(level.getBlockEntity(m) instanceof GiantSprocketBlockEntity sp) || !sp.isMaster()) return null;
		GiantLayout l = sp.layout();
		return l != null && l.contains(root) ? sp : null;
	}

	static boolean isPart(BlockGetter level, BlockPos p, Block block, Direction f, int part) {
		BlockState s = level.getBlockState(p);
		return s.getBlock() == block && s.getValue(FACING) == f && s.getValue(PART) == part;
	}

	@Nullable
	static BlockState placement(BlockPlaceContext ctx, Block block, GiantKind k) {
		Direction f = ctx.getHorizontalDirection();
		Level level = ctx.getLevel();
		BlockPos root = ctx.getClickedPos();
		for (int i = 1; i < k.parts(); i++) {
			BlockPos p = partPos(root, f, k, i);
			if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced(ctx)) {
				Player player = ctx.getPlayer();
				if (player != null && !level.isClientSide) {
					player.displayClientMessage(Component.translatable("radaraddon.track.giant.no_room", k.along, k.up, GiantKind.WIDTH), true);
				}
				return null;
			}
		}
		return block.defaultBlockState().setValue(FACING, f).setValue(PART, 0);
	}

	static void fill(Level level, BlockPos pos, BlockState state, GiantKind k) {
		if (level.isClientSide || state.getValue(PART) != 0) return;
		Direction f = state.getValue(FACING);
		for (int i = 1; i < k.parts(); i++) level.setBlock(partPos(pos, f, k, i), state.setValue(PART, i), Block.UPDATE_ALL);
		EPOCH.incrementAndGet();
	}

	static void onRemove(Block block, GiantKind k, BlockState state, Level level, BlockPos pos, BlockState newState) {
		if (state.is(newState.getBlock()) || level.isClientSide) return;
		EPOCH.incrementAndGet();
		// TAOV 回池逐格清空。只略过本 tick 确实已安排自检的兄弟格，缺格、跨区块和重装仍按原规则判断。
		Direction f = state.getValue(FACING);
		BlockPos root = rootOf(pos, state, k);
		GiantRemovalChecks checks = level instanceof ServerLevel ? GiantRemovalChecks.current(level, level.getGameTime()) : null;
		long candidates = GiantRemovalChecks.siblings(k.parts(), state.getValue(PART));
		if (checks != null) candidates &= ~checks.covered(root.asLong(), block, f);
		long added = 0;
		for (; candidates != 0; candidates &= candidates - 1) {
			int i = Long.numberOfTrailingZeros(candidates);
			BlockPos p = partPos(root, f, k, i);
			if (!level.isLoaded(p) || !isPart(level, p, block, f, i)) continue;
			// 旧检查可能在本 tick 已到期，不把它记为新安排的两 tick 检查。
			if (checks != null && level.getBlockTicks().hasScheduledTick(p, block)) continue;
			level.scheduleTick(p, block, 2);
			added |= 1L << i;
		}
		if (checks != null && added != 0) checks.mark(root.asLong(), block, f, added);
	}

	static void tick(Block block, GiantKind k, BlockState state, ServerLevel level, BlockPos pos) {
		Direction f = state.getValue(FACING);
		BlockPos root = rootOf(pos, state, k);
		for (int i = 0; i < k.parts(); i++) {
			BlockPos p = partPos(root, f, k, i);
			if (!level.isLoaded(p)) {
				level.scheduleTick(pos, block, 20);
				return;
			}
			if (!isPart(level, p, block, f, i)) {
				level.destroyBlock(pos, state.getValue(PART) == 0);   // 部件缺格（被拆）：剩下的跟着拆，只有根格掉落
				return;
			}
		}
	}

	static void playerWillDestroy(Block block, GiantKind k, Level level, BlockPos pos, BlockState state, Player player) {
		// 创造模式拆非根格：根格直接拆、不掉落（不然根格下一 tick 自检拆除时会掉一个）
		if (!level.isClientSide && player.isCreative() && state.getValue(PART) != 0) {
			BlockPos root = rootOf(pos, state, k);
			if (isPart(level, root, block, state.getValue(FACING), 0)) level.removeBlock(root, false);
		}
	}

	/** 镜像：横向翻转（c → WIDTH − 1 − c）。 */
	static BlockState mirror(BlockState state, Mirror mirror, GiantKind k) {
		BlockState s = state.rotate(mirror.getRotation(state.getValue(FACING)));
		if (mirror == Mirror.NONE) return s;
		int part = s.getValue(PART);
		return s.setValue(PART, k.part(k.a(part), k.b(part), GiantKind.WIDTH - 1 - k.c(part)));
	}
}
