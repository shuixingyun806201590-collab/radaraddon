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
 *   <li>端轮抬到挡泥板以上时自动拆整排侧裙（{@link TrackPose#fenderDyMax}）；端轮没降回去不许装。</li>
 * </ul>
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

	// ---- TR-3 履带悬挂界面（TrackConfigPacket）：不靠扳手点哪个面 ----

	/** 本排车头格（诱导轮，{@code front}）/ 车尾格（主动轮）端轮 dy / dz 各挪 ddy / ddz px；抬过挡泥板自动拆侧裙。 */
	public static void nudgeEnd(Level level, BlockPos pos, boolean front, int ddy, int ddz, Player player) {
		if (level == null || pos == null || !(level.getBlockState(pos).getBlock() instanceof TrackBlock block)) return;
		List<BlockPos> row = row(level, pos);
		if (row.size() < 2) {
			tell(player, Component.translatable("radaraddon.track.end_only"));
			return;
		}
		TrackBlockEntity be = cell(level, row.get(front ? 0 : row.size() - 1));
		if (be == null) return;
		be.setEnd(be.endDy() + ddy, be.endDz() + ddz);
		if (skirtOn(level, row) && maxDy(level, row) > TrackPose.fenderDyMax(block.kind())) {
			setSkirt(level, row, false);
			tell(player, Component.translatable("radaraddon.track.skirt_auto_off"));
		}
	}

	/** 本排换下一个外形预设（同扳手点外侧面）。 */
	public static void nextPreset(Level level, BlockPos pos, Player player) {
		if (level != null && pos != null && level.getBlockState(pos).getBlock() instanceof TrackBlock block) cyclePreset(level, pos, block.kind(), player);
	}

	/** 本排拆 / 装侧裙（同扳手潜行点外侧面）。 */
	public static void flipSkirt(Level level, BlockPos pos, Player player) {
		BlockState s = level == null || pos == null ? null : level.getBlockState(pos);
		if (s != null && s.getBlock() instanceof TrackBlock block) toggleSkirt(level, pos, s, block.kind(), player);
	}

	/** 本排第 i 格（0 = 车头格）；没有 → null。 */
	public static TrackBlockEntity rowCell(Level level, BlockPos pos, int i) {
		List<BlockPos> row = row(level, pos);
		return i >= 0 && i < row.size() ? cell(level, row.get(i)) : null;
	}

	/** 本排格数。 */
	public static int rowSize(Level level, BlockPos pos) {
		return level != null && pos != null && level.getBlockState(pos).getBlock() instanceof TrackBlock ? row(level, pos).size() : 0;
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

	private static void toggleSkirt(Level level, BlockPos pos, BlockState state, WheelKind kind, Player player) {
		List<BlockPos> row = row(level, pos);
		boolean on = !state.getValue(TrackBlock.SKIRT);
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
