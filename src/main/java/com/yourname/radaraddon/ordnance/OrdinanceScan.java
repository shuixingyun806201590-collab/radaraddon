package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import com.simibubi.create.content.contraptions.Contraption;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * 扫一整根模块化弹。只读 BlockState，不调 getBlockEntity。
 * 甲板上一字排开、贴面朝向不一致也能认：只要是直线，两头是发动机和弹头，中间油箱* + 四选一中段。
 */
public final class OrdinanceScan {

	public static final int MAX_LEN = 16;

	private OrdinanceScan() {}

	@Nullable
	public static OrdinanceLayout scan(Level level, BlockPos pos) {
		return scanFrom(level, pos);
	}

	@Nullable
	public static OrdinanceLayout scanFrom(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		BlockState st = level.getBlockState(pos);
		if (isLauncher(st)) {
			return scanFromSupport(level, pos, st);
		}
		return assemble(pos, st, (p) -> level.getBlockState(p));
	}

	/** Vehicle discovery/readiness must never acquire chunks, including neighbours considered by a support rail. */
	@Nullable
	public static OrdinanceLayout scanLoadedFrom(Level level, BlockPos pos) {
		if (level == null || pos == null || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return null;
		java.util.function.Function<BlockPos, BlockState> at = p -> level.hasChunkAt(p)
				? level.getBlockState(p) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		BlockState state = at.apply(pos);
		if (!isLauncher(state)) return assemble(pos, state, at);
		Direction into = OrdinancePartBlock.launchAxis(state);
		OrdinanceLayout best = null;
		for (Direction side : Direction.values()) {
			BlockPos neighbour = pos.relative(side);
			OrdinanceLayout next = assemble(neighbour, at.apply(neighbour), at);
			if (next != null && (best == null || next.length() > best.length() || next.length() == best.length() && side == into)) best = next;
		}
		return best;
	}

	/** An unavailable selected part is unavailable; it must not become the first missile elsewhere in this structure. */
	@Nullable
	public static OrdinanceLayout scanContraptionExact(Contraption contraption, BlockPos local) {
		if (contraption == null || local == null || contraption.getBlocks() == null) return null;
		var info = contraption.getBlocks().get(local);
		if (info == null || info.state() == null || OrdinanceKind.of(info.state()) == null) return null;
		return assemble(local, info.state(), p -> {
			var part = contraption.getBlocks().get(p);
			return part == null || part.state() == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : part.state();
		});
	}

	public static boolean isLauncher(@Nullable BlockState state) {
		return state != null && (state.getBlock() instanceof OrdinanceRailBlock
				|| state.getBlock() instanceof OrdinanceBallisticPylonBlock);
	}

	@Nullable
	public static OrdinanceLayout scanFromRail(Level level, BlockPos railPos, @Nullable BlockState railState) {
		return scanFromSupport(level, railPos, railState);
	}

	@Nullable
	public static OrdinanceLayout scanFromSupport(Level level, BlockPos supportPos, @Nullable BlockState supportState) {
		if (level == null || supportPos == null) {
			return null;
		}
		BlockState support = supportState != null ? supportState : level.getBlockState(supportPos);
		if (!isLauncher(support)) {
			return null;
		}
		Direction into = OrdinancePartBlock.launchAxis(support);
		OrdinanceLayout best = null;
		for (Direction d : Direction.values()) {
			OrdinanceLayout next = tryNeighbor(level, supportPos.relative(d));
			if (next == null) {
				continue;
			}
			if (best == null || next.length() > best.length()
					|| (next.length() == best.length() && d == into)) {
				best = next;
			}
		}
		return best;
	}

	@Nullable
	private static OrdinanceLayout tryNeighbor(Level level, BlockPos p) {
		if (OrdinanceKind.of(level.getBlockState(p)) == null) {
			return null;
		}
		return assemble(p, level.getBlockState(p), (q) -> level.getBlockState(q));
	}

	@Nullable
	public static BlockPos findCore(Level level, BlockPos origin) {
		OrdinanceLayout layout = scanFrom(level, origin);
		return layout == null ? null : layout.corePos();
	}

	/** 甲板弹，或已装到 CBC 炮座里的组装件。只读已有 BE。 */
	@Nullable
	public static OrdinanceLayout scanWorldOrMount(Level level, BlockPos pos) {
		OrdinanceLayout world = scanFrom(level, pos);
		if (world != null) {
			return world;
		}
		BlockEntity be = ExistingBlockEntities.get(level, pos);
		if (!CannonScopeAim.isMount(be)) {
			return null;
		}
		var poce = CannonScopeAim.contraptionOf(be);
		if (poce == null || !(poce.getContraption() instanceof MountedOrdinanceContraption mo)) {
			return null;
		}
		return scanContraption(mo, null);
	}

	@Nullable
	public static OrdinanceLayout scanContraption(Contraption contraption, BlockPos local) {
		if (contraption == null || contraption.getBlocks() == null) {
			return null;
		}
		Map<BlockPos, StructureBlockInfo> blocks = contraption.getBlocks();
		BlockPos seed = local;
		StructureBlockInfo seedInfo = seed == null ? null : blocks.get(seed);
		if (seedInfo == null || seedInfo.state() == null || OrdinanceKind.of(seedInfo.state()) == null) {
			seed = null;
			for (var e : blocks.entrySet()) {
				StructureBlockInfo info = e.getValue();
				if (info != null && info.state() != null && OrdinanceKind.isSeekerBlock(info.state().getBlock())) {
					seed = e.getKey();
					seedInfo = info;
					break;
				}
			}
		}
		if (seed == null || seedInfo == null || seedInfo.state() == null) {
			return null;
		}
		final Map<BlockPos, StructureBlockInfo> map = blocks;
		return assemble(seed, seedInfo.state(), (p) -> {
			StructureBlockInfo info = map.get(p);
			return info == null || info.state() == null
					? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
					: info.state();
		});
	}

	@Nullable
	private static OrdinanceLayout assemble(BlockPos origin, BlockState originState,
			java.util.function.Function<BlockPos, BlockState> at) {
		OrdinanceKind originKind = OrdinanceKind.of(originState);
		if (originKind == null) {
			return null;
		}
		OrdinanceLayout along = assembleAlongAttach(origin, originState, originKind, at);
		OrdinanceLayout line = assembleCollinear(origin, at);
		if (along == null) {
			return line;
		}
		if (line == null) {
			return along;
		}
		return line.length() >= along.length() ? line : along;
	}

	@Nullable
	private static OrdinanceLayout assembleAlongAttach(BlockPos origin, BlockState originState,
			OrdinanceKind originKind, java.util.function.Function<BlockPos, BlockState> at) {
		if (!hasAttach(originState)) {
			return null;
		}
		Direction axis = OrdinancePartBlock.launchAxis(originState);
		List<BlockPos> fwdPos = new ArrayList<>();
		List<OrdinanceKind> fwdKind = new ArrayList<>();
		walk(at, origin, axis, fwdPos, fwdKind);
		List<BlockPos> backPos = new ArrayList<>();
		List<OrdinanceKind> backKind = new ArrayList<>();
		walk(at, origin, axis.getOpposite(), backPos, backKind);

		List<BlockPos> fromTail;
		byte[] kinds;
		Direction outAxis = axis;
		if (!fwdKind.isEmpty() && fwdKind.get(fwdKind.size() - 1) == OrdinanceKind.MOTOR
				&& (backKind.isEmpty() || backKind.get(backKind.size() - 1).isNose())) {
			fromTail = new ArrayList<>(backPos.size() + 1 + fwdPos.size());
			kinds = new byte[backPos.size() + 1 + fwdPos.size()];
			int w = 0;
			for (int i = fwdPos.size() - 1; i >= 0; i--) {
				fromTail.add(fwdPos.get(i));
				kinds[w++] = (byte) fwdKind.get(i).ordinal();
			}
			fromTail.add(origin.immutable());
			kinds[w++] = (byte) originKind.ordinal();
			for (int i = 0; i < backPos.size(); i++) {
				fromTail.add(backPos.get(i));
				kinds[w++] = (byte) backKind.get(i).ordinal();
			}
			outAxis = axis.getOpposite();
		} else {
			fromTail = new ArrayList<>(backPos.size() + 1 + fwdPos.size());
			kinds = new byte[backPos.size() + 1 + fwdPos.size()];
			int w = 0;
			for (int i = backPos.size() - 1; i >= 0; i--) {
				fromTail.add(backPos.get(i));
				kinds[w++] = (byte) backKind.get(i).ordinal();
			}
			fromTail.add(origin.immutable());
			kinds[w++] = (byte) originKind.ordinal();
			for (int i = 0; i < fwdPos.size(); i++) {
				fromTail.add(fwdPos.get(i));
				kinds[w++] = (byte) fwdKind.get(i).ordinal();
			}
		}
		return finish(fromTail, kinds, outAxis);
	}

	@Nullable
	private static OrdinanceLayout assembleCollinear(BlockPos origin,
			java.util.function.Function<BlockPos, BlockState> at) {
		List<BlockPos> line = collectLine(origin, at);
		if (line == null || line.size() < 3) {
			return null;
		}
		Direction axis = axisOf(line.get(0), line.get(line.size() - 1));
		OrdinanceLayout hit = finish(line, kindsOf(line, at), axis);
		if (hit != null) {
			return hit;
		}
		List<BlockPos> rev = new ArrayList<>(line);
		Collections.reverse(rev);
		return finish(rev, kindsOf(rev, at), axis.getOpposite());
	}

	@Nullable
	private static List<BlockPos> collectLine(BlockPos origin,
			java.util.function.Function<BlockPos, BlockState> at) {
		ArrayList<BlockPos> found = new ArrayList<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		HashSet<Long> seen = new HashSet<>();
		q.add(origin);
		seen.add(origin.asLong());
		found.add(origin.immutable());
		while (!q.isEmpty() && found.size() <= MAX_LEN) {
			BlockPos p = q.removeFirst();
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (!seen.add(n.asLong())) {
					continue;
				}
				if (OrdinanceKind.of(at.apply(n)) == null) {
					continue;
				}
				found.add(n.immutable());
				q.add(n);
			}
		}
		if (found.size() < 3 || found.size() > MAX_LEN) {
			return null;
		}
		int minX = found.get(0).getX();
		int minY = found.get(0).getY();
		int minZ = found.get(0).getZ();
		int maxX = minX;
		int maxY = minY;
		int maxZ = minZ;
		for (BlockPos p : found) {
			minX = Math.min(minX, p.getX());
			minY = Math.min(minY, p.getY());
			minZ = Math.min(minZ, p.getZ());
			maxX = Math.max(maxX, p.getX());
			maxY = Math.max(maxY, p.getY());
			maxZ = Math.max(maxZ, p.getZ());
		}
		int sx = maxX - minX;
		int sy = maxY - minY;
		int sz = maxZ - minZ;
		int axes = (sx > 0 ? 1 : 0) + (sy > 0 ? 1 : 0) + (sz > 0 ? 1 : 0);
		if (axes != 1 || found.size() != sx + sy + sz + 1) {
			return null;
		}
		final int ax = sx > 0 ? 0 : (sy > 0 ? 1 : 2);
		found.sort((a, b) -> {
			int ca = ax == 0 ? a.getX() : (ax == 1 ? a.getY() : a.getZ());
			int cb = ax == 0 ? b.getX() : (ax == 1 ? b.getY() : b.getZ());
			return Integer.compare(ca, cb);
		});
		return found;
	}

	private static byte[] kindsOf(List<BlockPos> line, java.util.function.Function<BlockPos, BlockState> at) {
		byte[] kinds = new byte[line.size()];
		for (int i = 0; i < line.size(); i++) {
			OrdinanceKind k = OrdinanceKind.of(at.apply(line.get(i)));
			kinds[i] = (byte) (k == null ? OrdinanceKind.CHARGE.ordinal() : k.ordinal());
		}
		return kinds;
	}

	private static Direction axisOf(BlockPos from, BlockPos to) {
		int dx = to.getX() - from.getX();
		int dy = to.getY() - from.getY();
		int dz = to.getZ() - from.getZ();
		return Direction.getNearest(dx, dy, dz);
	}

	@Nullable
	private static OrdinanceLayout finish(List<BlockPos> fromTail, byte[] kinds, Direction axis) {
		if (fromTail == null || kinds == null || axis == null || fromTail.isEmpty()
				|| kinds.length != fromTail.size()) {
			return null;
		}
		if (!validStack(kinds)) {
			kinds = reverseBytes(kinds);
			fromTail = reversePos(fromTail);
			axis = axis.getOpposite();
			if (!validStack(kinds)) {
				return null;
			}
		}
		double sx = 0;
		double sy = 0;
		double sz = 0;
		for (BlockPos p : fromTail) {
			sx += p.getX() + 0.5;
			sy += p.getY() + 0.5;
			sz += p.getZ() + 0.5;
		}
		double inv = 1.0 / fromTail.size();
		Vec3 center = new Vec3(sx * inv, sy * inv, sz * inv);
		int charges = 0;
		for (byte b : kinds) {
			if (OrdinanceKind.fromCode(b & 0xFF).isTank()) {
				charges++;
			}
		}
		return new OrdinanceLayout(fromTail, kinds, charges, axis, center);
	}

	private static boolean hasAttach(BlockState st) {
		return st.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)
				&& st.hasProperty(HorizontalDirectionalBlock.FACING);
	}

	static boolean validStack(byte[] kinds) {
		if (kinds == null || kinds.length < 3 || kinds.length > MAX_LEN) {
			return false;
		}
		if (OrdinanceKind.fromCode(kinds[0] & 0xFF) != OrdinanceKind.MOTOR) {
			return false;
		}
		if (!OrdinanceKind.fromCode(kinds[kinds.length - 1] & 0xFF).isNose()) {
			return false;
		}
		int guides = 0;
		int ecm = 0;
		for (int i = 1; i < kinds.length - 1; i++) {
			OrdinanceKind k = OrdinanceKind.fromCode(kinds[i] & 0xFF);
			if (k == OrdinanceKind.ECM) {
				ecm++;
			} else if (k.isGuide()) {
				guides++;
			} else if (!k.isTank() && !k.isFiller()) {
				return false;
			}
		}
		return ecm <= 1 && (guides == 1 || (guides == 0 && ecm == 1));
	}

	private static byte[] reverseBytes(byte[] src) {
		byte[] out = new byte[src.length];
		for (int i = 0; i < src.length; i++) {
			out[i] = src[src.length - 1 - i];
		}
		return out;
	}

	private static List<BlockPos> reversePos(List<BlockPos> src) {
		ArrayList<BlockPos> out = new ArrayList<>(src.size());
		for (int i = src.size() - 1; i >= 0; i--) {
			out.add(src.get(i));
		}
		return out;
	}

	private static void walk(java.util.function.Function<BlockPos, BlockState> at, BlockPos origin, Direction dir,
			List<BlockPos> posOut, List<OrdinanceKind> kindOut) {
		BlockPos p = origin.relative(dir);
		for (int i = 0; i < MAX_LEN; i++) {
			OrdinanceKind k = OrdinanceKind.of(at.apply(p));
			if (k == null) {
				break;
			}
			posOut.add(p.immutable());
			kindOut.add(k);
			p = p.relative(dir);
		}
	}
}
