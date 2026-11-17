package com.yourname.radaraddon.vehicle.tree;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TC-1 碾树的服务端执行（服务端主线程；顶层类）。判定在纯 Java（{@link TreeScan} / {@link TreeFell}），这里只做一次性事件：
 * 把整棵树同一 tick 里从世界拿掉、生成一个 {@link FallingTreeEntity}。不在 tick 里扫描（实体自己每 tick 只查几百个采样格判落地）。
 * <p>
 * 拿掉方块：从上往下；含水树叶（红树林）留下水。<b>树的外表面</b>（有一面邻格不在这棵树里、也不是空气）照常通知邻居（flag 3：邻树树叶
 * 重算到原木的距离后按原版凋落，藤蔓 / 可可果照原版脱落），<b>树里面</b>的格只同步客户端、不做邻居 / 形状更新（flag 2 | 16）——
 * 一棵大树几千格省掉几万次无用的邻居更新（RD-3 第七轮：清树叶不通知邻格会留悬空树冠，所以外表面必须通知）。
 * <p>
 * 预算：每服务端 tick 至多 {@link #FELLS_PER_TICK} 棵、{@link #CELLS_PER_TICK} 格（大片林子一 tick 推不完的下一 tick 再推，车在那之前
 * 被树挡一下）。{@link #allowance} 给判定方（{@code TrackCrushPlan}）用。
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TreeFellService {
	public static final int FELLS_PER_TICK = 4;
	/**
	 * 每 tick 格数预算（真机实测拿方块 + 生成约 0.023 ms / 格：1500 格 ≈ 3.5 ms）。超过后这一 tick 不再给新的树（{@link #allowance} = 0）；
	 * 已经判定好的那棵照推（一 tick 至多超出一棵），不会出现"判定说倒了、执行时不倒"。
	 */
	public static final int CELLS_PER_TICK = 1500;
	/** 树里面的格：只同步客户端（2）+ 不做形状更新（16）。外表面：3（通知邻居 + 同步客户端）。 */
	public static final int FLAGS_INNER = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE, FLAGS_SURFACE = Block.UPDATE_ALL;

	private static long budgetTick = Long.MIN_VALUE;
	private static int fellsThisTick, cellsThisTick;
	/** 统计（日志 / 台架）。 */
	private static long statFells, statCells, statNanos, statSettled;
	/** 分项耗时 ns（性能排查）：识别、拿方块、生成实体 + 声音、实体落地检测、结算掉落；外表面格数。 */
	private static long statScan, statRemove, statSpawn, statLand, statSettle, statSurface, statLoot;

	private TreeFellService() {}

	/** 这一 tick 还能推几棵（{@code tick} = 服务端 tick 号）。 */
	public static synchronized int allowance(long tick) {
		roll(tick);
		return cellsThisTick >= CELLS_PER_TICK ? 0 : Math.max(0, FELLS_PER_TICK - fellsThisTick);
	}

	private static void roll(long tick) {
		if (tick != budgetTick) {
			budgetTick = tick;
			fellsThisTick = 0;
			cellsThisTick = 0;
		}
	}

	/**
	 * 推倒一棵已认出、已判定能倒的树：{@code dir} = 倒向（{@link TreeFell#direction}），{@code push} = 初角速度（{@link TreeFell#omega0}），
	 * {@code beforeBreak} 每格拆前回调（战役疤，可为 null）。返回生成的实体；这一 tick 预算用完 / 形状不对 → null（世界不动）。
	 */
	public static FallingTreeEntity start(ServerLevel level, TreeShape shape, double[] dir, double push, long tick,
			BiConsumer<BlockPos, BlockState> beforeBreak) {
		if (level == null || shape == null || !shape.ok() || dir == null) return null;
		synchronized (TreeFellService.class) {
			roll(tick);
			if (fellsThisTick >= FELLS_PER_TICK) return null;
			fellsThisTick++;
			cellsThisTick += shape.size();
		}
		long t0 = System.nanoTime();
		double[] pv = TreeFell.pivot(shape, dir[0], dir[1]);
		BlockPos origin = BlockPos.containing(pv[0], pv[1], pv[2]);
		int n = shape.size();
		int[] rel = new int[n * 4];
		BlockState[] states = new BlockState[n];
		Set<Long> mine = new HashSet<>(n * 2);
		for (int i = 0; i < n; i++) mine.add(TreeScan.key(shape.cells[i * 4], shape.cells[i * 4 + 1], shape.cells[i * 4 + 2]));
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int i = 0; i < n; i++) {
			int x = shape.cells[i * 4], y = shape.cells[i * 4 + 1], z = shape.cells[i * 4 + 2];
			rel[i * 4] = x - origin.getX();
			rel[i * 4 + 1] = y - origin.getY();
			rel[i * 4 + 2] = z - origin.getZ();
			rel[i * 4 + 3] = shape.cells[i * 4 + 3];
			states[i] = level.getBlockState(p.set(x, y, z));
		}
		// 从上往下拿掉（挂件先于它挂着的那格）
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) order[i] = i;
		java.util.Arrays.sort(order, (a, b) -> Integer.compare(shape.cells[b * 4 + 1], shape.cells[a * 4 + 1]));
		BlockState air = Blocks.AIR.defaultBlockState();
		int surf = 0;
		for (int i : order) {
			int x = shape.cells[i * 4], y = shape.cells[i * 4 + 1], z = shape.cells[i * 4 + 2];
			BlockPos bp = new BlockPos(x, y, z);
			BlockState st = states[i];
			if (beforeBreak != null) beforeBreak.accept(bp, st);
			boolean wet = st.hasProperty(BlockStateProperties.WATERLOGGED) && st.getValue(BlockStateProperties.WATERLOGGED);
			BlockState to = wet ? Blocks.WATER.defaultBlockState() : air;
			boolean outer = surface(level, bp, mine);
			if (outer) surf++;
			level.setBlock(bp, to, outer ? FLAGS_SURFACE : FLAGS_INNER);
		}
		long t1 = System.nanoTime();
		FallingTreeEntity e = FallingTreeEntity.create(level, origin, rel, states, pv[0] - origin.getX(), pv[1] - origin.getY(),
				pv[2] - origin.getZ(), dir[0], dir[1], push);
		level.addFreshEntity(e);
		// 断裂声：树干的破坏声压低音调；树冠沙沙
		BlockState log = e.firstLog(), leaf = e.firstLeaf();
		double sx = shape.cx, sy = shape.baseY + 1.0, sz = shape.cz;
		level.playSound(null, sx, sy, sz, log.getSoundType().getBreakSound(), SoundSource.BLOCKS, 2.0f, 0.55f);
		level.playSound(null, sx, sy, sz, net.minecraft.sounds.SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.7f, 0.6f);
		if (leaf != null) level.playSound(null, sx, shape.topY, sz, leaf.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.2f, 0.7f);
		synchronized (TreeFellService.class) {
			statFells++;
			statCells += n;
			long t2 = System.nanoTime();
			statNanos += t2 - t0;
			statRemove += t1 - t0;
			statSpawn += t2 - t1;
			statSurface += surf;
		}
		return e;
	}

	/** 这一格有一面邻格不在树里、也不是空气（树的外表面）：要通知邻居。 */
	static boolean surface(ServerLevel level, BlockPos bp, Set<Long> mine) {
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (Direction d : Direction.values()) {
			q.setWithOffset(bp, d);
			if (mine.contains(TreeScan.key(q.getX(), q.getY(), q.getZ()))) continue;
			if (!level.getBlockState(q).isAir()) return true;
		}
		return false;
	}

	/**
	 * 一站式（巨型履带推树、台架）：从碰到的那格树干认树、判定、推倒。返回 {@link TreeShape} 状态 / 判定原因（日志），推倒了以 "fell" 开头。
	 * {@code vx / vz} = 接触点速度，{@code px / pz} = 接触点，{@code mass} kg，{@code giant} 巨型档。
	 */
	public static String fellAt(ServerLevel level, BlockPos hit, double vx, double vz, double px, double pz, double mass, boolean giant,
			Predicate<BlockPos> guard, BiConsumer<BlockPos, BlockState> beforeBreak, long tick) {
		if (allowance(tick) <= 0) return "budget";
		long t0 = System.nanoTime();
		TreeShape s = TreeScan.scan(new TreeLevel(level, guard), hit.getX(), hit.getY(), hit.getZ(), giant ? TreeLimits.GIANT : TreeLimits.NORMAL);
		noteScan(System.nanoTime() - t0);
		if (!s.ok()) return TreeShape.statusName(s.status);
		double[] dir = TreeFell.direction(vx, vz, px, pz, s.cx, s.cz);
		if (dir == null) return "no_dir";
		double u = Math.max(0.0, vx * dir[0] + vz * dir[1]);
		double massMax = giant ? 600_000.0 : 60_000.0;
		TreeVerdict v = TreeFell.decide(s, mass, u, massMax, giant ? TreeFell.GIRTH_MAX_GIANT : TreeFell.GIRTH_MAX);
		if (!v.fell()) return v.reason();
		FallingTreeEntity e = start(level, s, dir, TreeFell.omega0(u, TreeFell.minSpeed(s, mass, massMax)), tick, beforeBreak);
		return e == null ? "budget" : "fell " + s.logs + "/" + s.leaves;
	}

	static synchronized void noteSettled(FallingTreeEntity e, long nanos) {
		statSettled++;
		statSettle += nanos;
	}

	public static synchronized void noteScan(long nanos) { statScan += nanos; }

	static synchronized void noteLand(long nanos) { statLand += nanos; }

	static synchronized void noteLoot(long nanos) { statLoot += nanos; }

	/**
	 * 统计 {推倒棵数, 拿掉格数, start 耗时 ns, 已结算棵数, 识别 ns, 拿方块 ns, 生成实体 + 声音 ns, 落地检测 ns, 结算 ns, 外表面格数, 分摊战利品 ns}。
	 */
	public static synchronized long[] stats() {
		return new long[]{statFells, statCells, statNanos, statSettled, statScan, statRemove, statSpawn, statLand, statSettle, statSurface, statLoot};
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		reset();
	}

	/** 停服 / 换存档清掉静态计数。 */
	public static synchronized void reset() {
		budgetTick = Long.MIN_VALUE;
		fellsThisTick = 0;
		cellsThisTick = 0;
		statFells = statCells = statNanos = statSettled = 0;
		statScan = statRemove = statSpawn = statLand = statSettle = statSurface = statLoot = 0;
	}
}
