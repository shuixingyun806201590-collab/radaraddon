package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * TR-2 扳手左键调履带（服务端；同挂架武器的扳手点面微调，见 {@code TrackWrenchEvents}）。顶层类。
 * <ul>
 *   <li>端格（车头格 = 诱导轮，车尾格 = 主动轮）：点顶面 = 上移 1 px，点朝外的端面 = 向外 1 px；潜行反向；</li>
 *   <li>任意一格点外侧面：整排换预设外形（默认 → 前伸 → 马克菱形 → 默认），潜行 = 整排拆 / 装侧裙；</li>
 *   <li>TR-6 F 中间格点顶面：整排悬挂在扭杆独立 / 平衡肘双轮转向架（{@link TrackBogie}）之间切换；</li>
 *   <li>TU-1 A 中间格点底面：整排负重轮下移 1 px，潜行上移 1 px（{@link #setRowDrop}；端轮留在方块上）；按住左键连着调同端轮微调；</li>
 *   <li>端轮抬到挡泥板以上时自动拆整排侧裙（{@link TrackPose#fenderDyMax}）；端轮没降回去不许装。</li>
 * </ul>
 * TU-1 A {@link #setRowDrop}：整排负重轮下移（扳手 / 以后别的界面共用）。
 */
public final class TrackAdjust {
	private TrackAdjust() {}

	public static boolean apply(Level level, BlockPos pos, Direction face, Player player) {
		if (level == null || pos == null || face == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof TrackBlock block) || !(level.getBlockEntity(pos) instanceof TrackBlockEntity be)) return false;
		WheelKind kind = block.kind();
		boolean sneak = player != null && player.isShiftKeyDown();
		if (face == CarTireBlock.outboard(state)) {
			if (sneak) toggleSkirt(level, pos, state, kind, player);
			else cyclePreset(level, pos, kind, player);
			return true;
		}
		int type = TrackPose.cellType(state.getValue(TrackBlock.FRONT), state.getValue(TrackBlock.BACK));
		if (type == TrackPose.MID && face == Direction.UP) {
			toggleBogie(level, pos, be, player);
			return true;
		}
		if (type == TrackPose.MID && face == Direction.DOWN) {
			stepRowDrop(level, pos, be, sneak ? -1 : 1, player);
			return true;
		}
		if (type != TrackPose.FRONT_END && type != TrackPose.REAR_END) {
			tell(player, Component.translatable("radaraddon.track.end_only"));
			return false;
		}
		Direction f = state.getValue(TrackBlock.FACING);
		Direction out = type == TrackPose.FRONT_END ? f : f.getOpposite();
		int step = sneak ? -1 : 1, dy = be.endDy(), dz = be.endDz();
		if (face == Direction.UP) dy += step;
		else if (face == Direction.DOWN) dy -= step;
		else if (face == out) dz += step;
		else if (face == out.getOpposite()) dz -= step;
		else {
			tell(player, Component.translatable("radaraddon.track.end_only"));
			return false;
		}
		be.setEnd(dy, dz);
		List<BlockPos> row = row(level, pos);
		if (skirtOn(level, row) && maxDy(level, row) > TrackPose.fenderDyMax(kind)) {
			setSkirt(level, row, false);
			tell(player, Component.translatable("radaraddon.track.skirt_auto_off"));
			return true;
		}
		tell(player, Component.translatable("radaraddon.track.adjust",
				Component.translatable(type == TrackPose.FRONT_END ? "radaraddon.track.idler" : "radaraddon.track.sprocket"),
				be.endDy(), be.endDz(), String.format(java.util.Locale.ROOT, "%.1f", TrackPose.climbBlocks(kind, type == TrackPose.FRONT_END, be.endDy()))));
		return true;
	}

	/** 整排换下一个预设：两端端轮一起设；马克（端轮高过挡泥板）自动拆侧裙，回到默认自动装回。 */
	private static void cyclePreset(Level level, BlockPos pos, WheelKind kind, Player player) {
		List<BlockPos> row = row(level, pos);
		TrackBlockEntity front = cell(level, row.get(0)), rear = cell(level, row.get(row.size() - 1));
		if (row.size() < 2 || front == null || rear == null) {
			tell(player, Component.translatable("radaraddon.track.end_only"));
			return;
		}
		int[][] presets = TrackPose.presets(kind);
		int cur = -1;
		for (int i = 0; i < presets.length; i++) {
			if (front.endDy() == presets[i][0] && front.endDz() == presets[i][1] && rear.endDy() == presets[i][0] && rear.endDz() == presets[i][1]) cur = i;
		}
		int next = (cur + 1) % presets.length;
		front.setEnd(presets[next][0], presets[next][1]);
		rear.setEnd(presets[next][0], presets[next][1]);
		boolean fits = presets[next][0] <= TrackPose.fenderDyMax(kind);
		if (!fits || next == 0) setSkirt(level, row, fits);
		tell(player, Component.translatable("radaraddon.track.preset", Component.translatable("radaraddon.track.preset." + next)));
	}

	/**
	 * TU-1 A 服务端：{@code pos} 所在那一排履带的负重轮整排下移 {@code px}（夹在 {@link TrackPose#DROP_MIN}..{@link TrackPose#DROP_MAX}）：每格都设
	 * （{@link TrackBlockEntity#setDrop}：存盘、同步、唤醒车，同 {@link #toggleBogie} 的写法）。不是活世界 / 不是履带格 → 什么都不做。
	 */
	public static void setRowDrop(Level level, BlockPos pos, int px) {
		if (level == null || pos == null || level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (!(level.getBlockState(pos).getBlock() instanceof TrackBlock)) return;
		int v = TrackPose.clampDrop(px);
		for (BlockPos p : row(level, pos)) {
			TrackBlockEntity t = cell(level, p);
			if (t != null) t.setDrop(v);
		}
	}

	/** TU-1 A 扳手点中间格底面：整排负重轮下移 {@code step} px（到头夹住并提示）；回显下移量（px / 格）。 */
	private static void stepRowDrop(Level level, BlockPos pos, TrackBlockEntity be, int step, Player player) {
		int want = be.dropPx() + step, v = TrackPose.clampDrop(want);
		setRowDrop(level, pos, v);
		String blocks = String.format(java.util.Locale.ROOT, "%.2f", v / 16.0);
		tell(player, want != v ? Component.translatable("radaraddon.track.drop_limit", v, blocks, TrackPose.DROP_MIN, TrackPose.DROP_MAX)
				: Component.translatable("radaraddon.track.drop", v, blocks));
	}

	/** TR-6 F 整排换悬挂样式（每格都记，{@link TrackBlockEntity#setBogie}）：扭杆独立 ↔ 平衡肘；回显能配成几组。交错负重轮履带不切。 */
	private static void toggleBogie(Level level, BlockPos pos, TrackBlockEntity be, Player player) {
		// IL-1 交错负重轮履带 / CH-1 克里斯蒂悬挂履带 / VV-1 谢尔曼 VVSS（整排就是平衡肘）：方块就是那种悬挂，不切
		if (level.getBlockState(pos).getBlock() instanceof TrackBlock tb && tb.style() != TrackStyle.STANDARD) {
			tell(player, Component.translatable(tb.interleave() || tb.ibig() ? "radaraddon.track.bogie.interleave" : tb.vvss() ? "radaraddon.track.bogie.vvss"
					: "radaraddon.track.bogie.christie"));
			return;
		}
		List<BlockPos> row = row(level, pos);
		boolean on = !be.rowBogie();
		for (BlockPos p : row) {
			TrackBlockEntity t = cell(level, p);
			if (t != null) t.setBogie(on);
		}
		int pairs = TrackBogie.pairs(row.size());
		tell(player, Component.translatable(!on ? "radaraddon.track.bogie.off" : pairs > 0 ? "radaraddon.track.bogie.on" : "radaraddon.track.bogie.none", pairs));
	}

	private static void toggleSkirt(Level level, BlockPos pos, BlockState state, WheelKind kind, Player player) {
		// VV-1 谢尔曼 VVSS / IB-1 大号交错：没有安装板 / 侧裙（用户「其实也不需要内侧的那个板子」「大号的轮都不要内侧的板子」），skirt 恒 false
		if (state.getBlock() instanceof TrackBlock tb && tb.noSkirt()) {
			tell(player, Component.translatable(tb.ibig() ? "radaraddon.track.skirt_ib" : "radaraddon.track.skirt_vvss"));
			return;
		}
		List<BlockPos> row = row(level, pos);
		boolean on = !state.getValue(TrackBlock.SKIRT);
		// BE-1 装着大端轮的排不装侧裙（大轮高过挡泥板）
		if (on && !row.isEmpty() && (bigAt(level, row.get(0)) || bigAt(level, row.get(row.size() - 1)))) {
			tell(player, Component.translatable("radaraddon.track.skirt_big"));
			return;
		}
		int lim = TrackPose.fenderDyMax(kind);
		if (on && maxDy(level, row) > lim) {
			tell(player, Component.translatable("radaraddon.track.skirt_blocked", lim));
			return;
		}
		setSkirt(level, row, on);
		tell(player, Component.translatable(on ? "radaraddon.track.skirt_on" : "radaraddon.track.skirt_off"));
	}

	/** 本格所在整排，车头格在前（最多各向 64 格）。 */
	static List<BlockPos> row(Level level, BlockPos pos) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos p = pos;
		BlockState s = level.getBlockState(p);
		for (int i = 0; i < 64 && s.getValue(TrackBlock.BACK); i++) {
			BlockPos q = p.relative(s.getValue(TrackBlock.FACING).getOpposite());
			BlockState t = level.getBlockState(q);
			if (!(t.getBlock() instanceof TrackBlock)) break;
			p = q;
			s = t;
		}
		out.add(p);
		for (int i = 0; i < 64 && s.getValue(TrackBlock.FRONT); i++) {
			BlockPos q = p.relative(s.getValue(TrackBlock.FACING));
			BlockState t = level.getBlockState(q);
			if (!(t.getBlock() instanceof TrackBlock)) break;
			p = q;
			s = t;
			out.add(0, p);
		}
		return out;
	}

	private static TrackBlockEntity cell(Level level, BlockPos p) {
		BlockEntity be = level.getBlockEntity(p);
		return be instanceof TrackBlockEntity t ? t : null;
	}

	private static int maxDy(Level level, List<BlockPos> row) {
		int m = Integer.MIN_VALUE;
		for (BlockPos p : List.of(row.get(0), row.get(row.size() - 1))) {
			TrackBlockEntity t = cell(level, p);
			if (t != null && row.size() > 1) m = Math.max(m, t.endDy());
		}
		return m == Integer.MIN_VALUE ? 0 : m;
	}

	private static boolean skirtOn(Level level, List<BlockPos> row) {
		BlockState s = level.getBlockState(row.get(0));
		return s.getBlock() instanceof TrackBlock && s.getValue(TrackBlock.SKIRT);
	}

	private static boolean bigAt(Level level, BlockPos p) {
		return level.getBlockEntity(p) instanceof TrackBlockEntity t && t.bigCode() != TrackBigEnd.NONE;
	}

	/** BE-1 装上大端轮时整排拆侧裙（大轮高过挡泥板）。 */
	static void setRowSkirt(Level level, List<BlockPos> row, boolean on) {
		setSkirt(level, row, on);
	}

	private static void setSkirt(Level level, List<BlockPos> row, boolean on) {
		for (BlockPos p : row) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof TrackBlock && s.getValue(TrackBlock.SKIRT) != on) level.setBlock(p, s.setValue(TrackBlock.SKIRT, on), 3);
		}
	}

	private static void tell(Player player, Component msg) {
		if (player != null) player.displayClientMessage(msg, true);
	}
}
