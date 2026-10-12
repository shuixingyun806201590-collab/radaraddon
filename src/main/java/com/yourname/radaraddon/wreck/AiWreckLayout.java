package com.yourname.radaraddon.wreck;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;

/** 把船体按一个刚体坐到海床上，并排好抽水和箱子隔间。顶层类。 */
public final class AiWreckLayout {

	public static final byte PLANT = 1;
	public static final byte HULL = 2;
	public static final byte FILL = 3;
	public static final byte DRY = 4;
	public static final byte PLUG = 5;
	public static final byte CRATE = 6;
	public static final byte DREDGE = 7;
	public static final byte MAGMA = 8;
	public static final byte LANTERN = 9;
	public static final byte LAMP = 10;

	private static final int LIMIT = 10_000_000;
	private static final int PLANT_CAP = 4096;
	private static final int DRY_CAP = 4096;
	private static final int SPOT_CAP = 1024;
	private static final int NO_FLOOR = Integer.MIN_VALUE;

	public int[] x = new int[0];
	public int[] y = new int[0];
	public int[] z = new int[0];
	public int[] stateId = new int[0];
	public byte[] kind = new byte[0];
	public boolean[] inside = new boolean[0];

	private final IntArrayList bx = new IntArrayList();
	private final IntArrayList by = new IntArrayList();
	private final IntArrayList bz = new IntArrayList();
	private final IntArrayList bst = new IntArrayList();
	private final ByteArrayList bk = new ByteArrayList();
	private final ByteArrayList bin = new ByteArrayList();
	private final Long2IntOpenHashMap dryAt = new Long2IntOpenHashMap();
	private final Long2IntOpenHashMap dredgeAt = new Long2IntOpenHashMap();

	private AiWreckLayout() {
		dryAt.defaultReturnValue(-1);
		dredgeAt.defaultReturnValue(-1);
	}

	public static AiWreckLayout assemble(ServerLevel level, Vec3 world, int keel, double cx, double cz,
			double cos, double sin, IntArrayList sx, IntArrayList sy, IntArrayList sz, IntArrayList sid,
			List<Block> crates, RandomSource random) {
		if (level == null || world == null || sx == null || sx.isEmpty()) return null;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		AiWreckLayout layout = new AiWreckLayout();
		if (!layout.build(level, world, keel, cx, cz, cos, sin, sx, sy, sz, sid, crates, random)) return null;
		return layout;
	}

	public static BlockState dryState(BlockState state) {
		if (state != null && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			state = state.setValue(BlockStateProperties.WATERLOGGED, Boolean.FALSE);
		}
		return state;
	}

	public static boolean isPlant(BlockState state) {
		if (state == null || state.isAir()) return false;
		Block block = state.getBlock();
		if (block == Blocks.SEAGRASS || block == Blocks.TALL_SEAGRASS || block == Blocks.KELP
				|| block == Blocks.KELP_PLANT || block == Blocks.SEA_PICKLE) {
			return true;
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
		if (id == null || !"minecraft".equals(id.getNamespace())) return false;
		String path = id.getPath();
		return path.contains("coral_fan") || path.contains("coral_wall_fan");
	}

	public static boolean isSoftSolid(BlockState state) {
		if (state == null || state.isAir() || !state.getFluidState().isEmpty() || isPlant(state)) return false;
		if (state.is(BlockTags.SAND) || state.is(BlockTags.DIRT)) return true;
		Block block = state.getBlock();
		return block == Blocks.GRAVEL || block == Blocks.CLAY || block == Blocks.MUD;
	}

	public static boolean isHardSolid(BlockState state) {
		if (state == null || state.isAir()) return false;
		if (!state.getFluidState().isEmpty()) return false;
		if (isPlant(state) || isSoftSolid(state)) return false;
		return true;
	}

	public static boolean canHostHull(BlockState state) {
		if (state == null || state.getBlock() == Blocks.BEDROCK || state.hasBlockEntity()) return false;
		if (isBuriedStone(state)) return true;
		return !isHardSolid(state);
	}

	/** 海床里的石头。沙子泥土走 {@link #isSoftSolid}。 */
	public static boolean isBuriedStone(BlockState state) {
		if (state == null || state.isAir() || state.hasBlockEntity()) return false;
		if (state.getBlock() == Blocks.BEDROCK || !state.getFluidState().isEmpty()) return false;
		if (isPlant(state) || isSoftSolid(state)) return false;
		if (state.is(BlockTags.BASE_STONE_OVERWORLD)) return true;
		Block block = state.getBlock();
		return block == Blocks.SANDSTONE || block == Blocks.RED_SANDSTONE
				|| block == Blocks.SMOOTH_SANDSTONE || block == Blocks.SMOOTH_RED_SANDSTONE
				|| block == Blocks.CUT_SANDSTONE || block == Blocks.CUT_RED_SANDSTONE
				|| block == Blocks.CHISELED_SANDSTONE || block == Blocks.CHISELED_RED_SANDSTONE
				|| block == Blocks.STONE || block == Blocks.COBBLESTONE || block == Blocks.MOSSY_COBBLESTONE
				|| block == Blocks.DEEPSLATE || block == Blocks.COBBLED_DEEPSLATE
				|| block == Blocks.TUFF || block == Blocks.CALCITE || block == Blocks.SMOOTH_BASALT
				|| block == Blocks.DRIPSTONE_BLOCK;
	}

	/** 0 表示到期拆成空气。软地面、海床石头、水和水草都会记原来的状态。船壳和箱子占掉的水也要记，否则拆完是空气。 */
	public static int priorOf(byte kind, BlockState cur) {
		if (cur == null) return 0;
		if (isPlant(cur) || isSoftSolid(cur) || isBuriedStone(cur)) return Block.BLOCK_STATE_REGISTRY.getId(cur);
		if (cur.getFluidState().is(FluidTags.WATER)) {
			return Block.BLOCK_STATE_REGISTRY.getId(Blocks.WATER.defaultBlockState());
		}
		return 0;
	}

	private boolean build(ServerLevel level, Vec3 world, int keel, double cx, double cz, double cos, double sin,
			IntArrayList sx, IntArrayList sy, IntArrayList sz, IntArrayList sid, List<Block> crates,
			RandomSource random) {
		int n = sx.size();
		IntArrayList tx = new IntArrayList(n);
		IntArrayList tz = new IntArrayList(n);
		IntArrayList rel = new IntArrayList(n);
		IntArrayList st = new IntArrayList(n);
		Long2IntOpenHashMap floorAt = new Long2IntOpenHashMap();
		floorAt.defaultReturnValue(NO_FLOOR);
		IntArrayList samples = new IntArrayList();
		for (int i = 0; i < n; i++) {
			double lx = sx.getInt(i) + 0.5 - cx;
			double lz = sz.getInt(i) + 0.5 - cz;
			int px = (int) Math.floor(world.x + lx * cos - lz * sin);
			int pz = (int) Math.floor(world.z + lx * sin + lz * cos);
			if (Math.abs(px) >= LIMIT || Math.abs(pz) >= LIMIT) continue;
			long col = columnKey(px, pz);
			if (!floorAt.containsKey(col)) {
				int surf = surfaceSolidY(level, px, pz);
				floorAt.put(col, surf);
				if (surf != NO_FLOOR) samples.add(surf);
			}
			tx.add(px);
			tz.add(pz);
			rel.add(sy.getInt(i) - keel);
			st.add(sid.getInt(i));
		}
		if (samples.isEmpty()) return false;
		int[] sorted = samples.toIntArray();
		Arrays.sort(sorted);
		int pick = Math.max(0, (sorted.length * 20) / 100 - 1);
		int keelWorld = sorted[pick];

		IntArrayList hx = new IntArrayList();
		IntArrayList hy = new IntArrayList();
		IntArrayList hz = new IntArrayList();
		IntArrayList hs = new IntArrayList();
		LongOpenHashSet hull = new LongOpenHashSet();
		LongOpenHashSet hullCols = new LongOpenHashSet();
		Long2IntOpenHashMap colMin = new Long2IntOpenHashMap();
		Long2IntOpenHashMap colMax = new Long2IntOpenHashMap();
		colMin.defaultReturnValue(Integer.MAX_VALUE);
		colMax.defaultReturnValue(Integer.MIN_VALUE);
		Int2IntOpenHashMap occlude = new Int2IntOpenHashMap();
		for (int i = 0; i < tx.size(); i++) {
			int px = tx.getInt(i);
			int pz = tz.getInt(i);
			if (floorAt.get(columnKey(px, pz)) == NO_FLOOR) continue;
			int py = keelWorld + rel.getInt(i);
			if (py < level.getMinBuildHeight() || py >= level.getMaxBuildHeight()) continue;
			BlockState cur = read(level, px, py, pz);
			if (!canHostHull(cur)) continue;
			long packed = BlockPos.asLong(px, py, pz);
			if (!hull.add(packed)) continue;
			hx.add(px);
			hy.add(py);
			hz.add(pz);
			hs.add(st.getInt(i));
			long col = columnKey(px, pz);
			hullCols.add(col);
			if (py < colMin.get(col)) colMin.put(col, py);
			if (py > colMax.get(col)) colMax.put(col, py);
			BlockState ship = Block.stateById(st.getInt(i));
			if (ship != null && ship.canOcclude()) occlude.addTo(st.getInt(i), 1);
		}
		if (hull.isEmpty()) return false;

		clearPlants(level, hull, hullCols, floorAt);

		for (int i = 0; i < hx.size(); i++) {
			add(HULL, hx.getInt(i), hy.getInt(i), hz.getInt(i), hs.getInt(i), false);
		}

		int sandId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.SAND.defaultBlockState());
		int airId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.AIR.defaultBlockState());
		LongOpenHashSet planned = new LongOpenHashSet();
		LongOpenHashSet filled = new LongOpenHashSet();
		LongIterator cols = hull.iterator();
		while (cols.hasNext()) {
			long packed = cols.nextLong();
			int px = BlockPos.getX(packed);
			int pz = BlockPos.getZ(packed);
			long col = columnKey(px, pz);
			if (!filled.add(col)) continue;
			int lowest = colMin.get(col);
			int surf = floorAt.get(col);
			if (lowest == Integer.MAX_VALUE || surf == NO_FLOOR || lowest > keelWorld + 1) continue;
			int skinId = sandId;
			BlockState skin = read(level, px, surf, pz);
			if (skin != null && isSoftSolid(skin)) {
				skinId = Block.BLOCK_STATE_REGISTRY.getId(dryState(skin));
			}
			for (int dy = 1; dy <= 3; dy++) {
				int py = lowest - dy;
				if (py <= surf) break;
				BlockState cur = read(level, px, py, pz);
				if (cur == null) break;
				if (!cur.isAir() && cur.getFluidState().isEmpty() && !isPlant(cur)) break;
				add(FILL, px, py, pz, skinId, false);
				planned.add(BlockPos.asLong(px, py, pz));
			}
		}

		dredgeCabin(level, hull, hullCols, colMin, colMax, keelWorld, planned, airId);
		scatterMagma(level, random, hullCols, floorAt, planned);

		LongArrayList insideSpots = new LongArrayList();
		LongArrayList outsideSpots = new LongArrayList();
		LongArrayList lowestInside = new LongArrayList();
		LongArrayList lanternAt = new LongArrayList();
		LongArrayList lampAt = new LongArrayList();
		LongOpenHashSet spotted = new LongOpenHashSet();
		int insideSeen = 0;
		int outsideSeen = 0;
		int lanternSeen = 0;
		int lampSeen = 0;
		int insideCount = 0;
		int dried = 0;
		LongIterator bodies = hull.iterator();
		while (bodies.hasNext()) {
			long packed = bodies.nextLong();
			int px = BlockPos.getX(packed);
			int py = BlockPos.getY(packed);
			int pz = BlockPos.getZ(packed);
			for (Direction dir : Direction.values()) {
				int nx = px + dir.getStepX();
				int ny = py + dir.getStepY();
				int nz = pz + dir.getStepZ();
				long np = BlockPos.asLong(nx, ny, nz);
				if (hull.contains(np) || !spotted.add(np)) continue;
				int solidN = 0;
				for (Direction around : Direction.values()) {
					if (hull.contains(BlockPos.asLong(nx + around.getStepX(), ny + around.getStepY(), nz + around.getStepZ()))) {
						solidN++;
					}
				}
				if (solidN <= 0) continue;
				BlockState cur = read(level, nx, ny, nz);
				if (cur == null) continue;
				if (solidN >= 4 && dried < DRY_CAP && cur.getFluidState().is(FluidTags.WATER)) {
					dryAt.put(np, bx.size());
					add(DRY, nx, ny, nz, airId, false);
					dried++;
				}
				if (dredgeAt.get(np) < 0 && (isHardSolid(cur) || isSoftSolid(cur))) continue;
				if (solidN >= 4) {
					insideCount++;
					keepLowest(lowestInside, np);
					boolean water = cur.getBlock() == Blocks.WATER;
					boolean hang = hull.contains(BlockPos.asLong(nx, ny + 1, nz));
					boolean stand = hull.contains(BlockPos.asLong(nx, ny - 1, nz));
					if ((hang || stand) && (water || cur.isAir())) {
						lanternSeen++;
						keepSample(lanternAt, np, lanternSeen, 24, random);
					}
					if (!water && (cur.isAir() || dredgeAt.get(np) >= 0)) {
						lampSeen++;
						keepSample(lampAt, np, lampSeen, 24, random);
					}
					insideSeen++;
					keepSpot(insideSpots, np, insideSeen, random);
				} else {
					outsideSeen++;
					keepSpot(outsideSpots, np, outsideSeen, random);
				}
			}
		}

		LongArrayList deepSpots = deepestCabin(lowestInside);
		if (crates != null && !crates.isEmpty()) {
			int total = Math.max(4, Math.min(24, hull.size() / 400));
			int rareWant = Math.min(4, deepSpots.size());
			int plugId = plugState(occlude, sandId);
			int placedRare = takeSpots(level, random, crates, deepSpots, rareWant, true, plugId, hull, planned);
			LongOpenHashSet deepSet = new LongOpenHashSet();
			for (int i = 0; i < deepSpots.size(); i++) deepSet.add(deepSpots.getLong(i));
			LongArrayList upperInside = new LongArrayList();
			for (int i = 0; i < insideSpots.size(); i++) {
				long spot = insideSpots.getLong(i);
				if (!deepSet.contains(spot)) upperInside.add(spot);
			}
			int insideWant = Math.max(0, total * 3 / 4 - placedRare);
			int placedInside = takeSpots(level, random, crates, upperInside, insideWant, false, plugId, hull, planned);
			int outsideWant = Math.max(0, total - placedRare - placedInside);
			takeSpots(level, random, crates, outsideSpots, outsideWant, false, plugId, hull, planned);
		}
		scatterLights(level, hull, planned, lanternAt, lampAt, insideCount, random);
		return copyOut();
	}

	private int takeSpots(ServerLevel level, RandomSource random, List<Block> crates, LongArrayList spots,
			int want, boolean insideCrate, int plugId, LongOpenHashSet hull, LongOpenHashSet planned) {
		int n = spots.size();
		int placed = 0;
		for (int i = 0; i < n && placed < want; i++) {
			int j = i + (n - i <= 1 ? 0 : random.nextInt(n - i));
			long a = spots.getLong(i);
			long b = spots.getLong(j);
			spots.set(i, b);
			spots.set(j, a);
			if (tryPlace(level, random, crates, BlockPos.getX(b), BlockPos.getY(b), BlockPos.getZ(b),
					insideCrate, plugId, hull, planned)) {
				placed++;
			}
		}
		return placed;
	}

	private boolean tryPlace(ServerLevel level, RandomSource random, List<Block> crates, int x, int y, int z,
			boolean insideCrate, int plugId, LongOpenHashSet hull, LongOpenHashSet planned) {
		if (Math.abs(x) >= LIMIT || Math.abs(z) >= LIMIT) return false;
		long here = BlockPos.asLong(x, y, z);
		if (hull.contains(here) || planned.contains(here)) return false;
		BlockState cur = read(level, x, y, z);
		if (cur == null) return false;
		if (dredgeAt.get(here) < 0 && (isHardSolid(cur) || isSoftSolid(cur))) return false;
		int[] nx = new int[6];
		int[] ny = new int[6];
		int[] nz = new int[6];
		int plugs = 0;
		for (Direction dir : Direction.values()) {
			int px = x + dir.getStepX();
			int py = y + dir.getStepY();
			int pz = z + dir.getStepZ();
			long np = BlockPos.asLong(px, py, pz);
			if (hull.contains(np) || planned.contains(np)) continue;
			BlockState neighbor = read(level, px, py, pz);
			if (neighbor == null) return false;
			if (dredgeAt.get(np) >= 0 && isBuriedStone(neighbor)) continue;
			if (!needsSeal(neighbor, insideCrate)) continue;
			if (isHardSolid(neighbor)) return false;
			nx[plugs] = px;
			ny[plugs] = py;
			nz[plugs] = pz;
			plugs++;
		}
		for (int i = 0; i < plugs; i++) {
			long np = BlockPos.asLong(nx[i], ny[i], nz[i]);
			skipDry(np);
			skipDredge(np);
			add(PLUG, nx[i], ny[i], nz[i], plugId, false);
			planned.add(np);
		}
		skipDry(here);
		if (!isBuriedStone(cur)) skipDredge(here);
		Block block = crates.get(random.nextInt(crates.size()));
		int crateId = Block.BLOCK_STATE_REGISTRY.getId(dryState(block.defaultBlockState()));
		add(CRATE, x, y, z, crateId, insideCrate);
		planned.add(here);
		return true;
	}

	private static boolean needsSeal(BlockState state, boolean insideCrate) {
		if (state.isAir()) return !insideCrate;
		if (isPlant(state)) return true;
		if (!state.getFluidState().isEmpty()) return true;
		return state.hasProperty(BlockStateProperties.WATERLOGGED)
				&& Boolean.TRUE.equals(state.getValue(BlockStateProperties.WATERLOGGED));
	}

	private static void keepSpot(LongArrayList spots, long packed, int seen, RandomSource random) {
		keepSample(spots, packed, seen, SPOT_CAP, random);
	}

	private static void keepSample(LongArrayList spots, long packed, int seen, int cap, RandomSource random) {
		if (spots.size() < cap) {
			spots.add(packed);
			return;
		}
		int j = random.nextInt(seen);
		if (j < cap) spots.set(j, packed);
	}

	/** 记下船舱里最低的一批格子，后面从这里判断最深舱。 */
	private static void keepLowest(LongArrayList spots, long packed) {
		int cap = 48;
		int y = BlockPos.getY(packed);
		if (spots.size() < cap) {
			spots.add(packed);
			return;
		}
		int worst = 0;
		int worstY = BlockPos.getY(spots.getLong(0));
		for (int i = 1; i < spots.size(); i++) {
			int iy = BlockPos.getY(spots.getLong(i));
			if (iy > worstY) {
				worstY = iy;
				worst = i;
			}
		}
		if (y < worstY) spots.set(worst, packed);
	}

	/** 最深船舱：先取最低一层。这一层不够 4 格时，每次再向上 2 格，最多抬 8 格。 */
	private static LongArrayList deepestCabin(LongArrayList lowest) {
		LongArrayList band = new LongArrayList();
		if (lowest == null || lowest.isEmpty()) return band;
		int floor = Integer.MAX_VALUE;
		for (int i = 0; i < lowest.size(); i++) {
			floor = Math.min(floor, BlockPos.getY(lowest.getLong(i)));
		}
		int slack = 0;
		while (slack <= 8) {
			band.clear();
			int limit = floor + slack;
			for (int i = 0; i < lowest.size(); i++) {
				long packed = lowest.getLong(i);
				if (BlockPos.getY(packed) <= limit) band.add(packed);
			}
			if (band.size() >= 4 || slack == 8) break;
			slack += 2;
		}
		return band;
	}

	private void scatterLights(ServerLevel level, LongOpenHashSet hull, LongOpenHashSet planned,
			LongArrayList lanternAt, LongArrayList lampAt, int insideCount, RandomSource random) {
		if (insideCount <= 0) return;
		int lanternWant = insideCount >= 80 ? 2 : 1;
		int lampWant = insideCount >= 200 ? 2 : 1;
		placeLanterns(level, hull, planned, lanternAt, lanternWant, random);
		placeLamps(level, planned, lampAt, lampWant, random);
	}

	private void placeLanterns(ServerLevel level, LongOpenHashSet hull, LongOpenHashSet planned,
			LongArrayList spots, int want, RandomSource random) {
		int placed = 0;
		for (int pass = 0; pass < 2 && placed < want; pass++) {
			int n = spots.size();
			for (int i = 0; i < n && placed < want; i++) {
				int j = i + (n - i <= 1 ? 0 : random.nextInt(n - i));
				long a = spots.getLong(i);
				long b = spots.getLong(j);
				spots.set(i, b);
				spots.set(j, a);
				if (planned.contains(b)) continue;
				int x = BlockPos.getX(b);
				int y = BlockPos.getY(b);
				int z = BlockPos.getZ(b);
				BlockState cur = read(level, x, y, z);
				if (cur == null) continue;
				boolean water = cur.getBlock() == Blocks.WATER;
				if (pass == 0 && !water) continue;
				if (!water && !cur.isAir()) continue;
				boolean hang = hull.contains(BlockPos.asLong(x, y + 1, z));
				boolean stand = hull.contains(BlockPos.asLong(x, y - 1, z));
				if (!hang && !stand) continue;
				if (water) skipDry(b);
				BlockState lantern = Blocks.LANTERN.defaultBlockState()
						.setValue(BlockStateProperties.HANGING, hang)
						.setValue(BlockStateProperties.WATERLOGGED, water);
				add(LANTERN, x, y, z, Block.BLOCK_STATE_REGISTRY.getId(lantern), false);
				planned.add(b);
				placed++;
			}
		}
	}

	private void placeLamps(ServerLevel level, LongOpenHashSet planned, LongArrayList spots, int want,
			RandomSource random) {
		int placed = 0;
		int n = spots.size();
		for (int i = 0; i < n && placed < want; i++) {
			int j = i + (n - i <= 1 ? 0 : random.nextInt(n - i));
			long a = spots.getLong(i);
			long b = spots.getLong(j);
			spots.set(i, b);
			spots.set(j, a);
			if (planned.contains(b)) continue;
			int x = BlockPos.getX(b);
			int y = BlockPos.getY(b);
			int z = BlockPos.getZ(b);
			BlockState cur = read(level, x, y, z);
			if (cur == null || cur.getFluidState().is(FluidTags.WATER)) continue;
			if (!(cur.isAir() || isSoftSolid(cur) || isBuriedStone(cur))) continue;
			if (isSoftSolid(cur) || isBuriedStone(cur)) skipDredge(b);
			BlockState lamp = Blocks.REDSTONE_LAMP.defaultBlockState().setValue(BlockStateProperties.LIT, Boolean.TRUE);
			add(LAMP, x, y, z, Block.BLOCK_STATE_REGISTRY.getId(lamp), false);
			planned.add(b);
			placed++;
		}
	}

	private static int plugState(Int2IntOpenHashMap occlude, int sandId) {
		int best = sandId;
		int bestN = 0;
		for (Int2IntMap.Entry entry : occlude.int2IntEntrySet()) {
			if (entry.getIntValue() > bestN) {
				bestN = entry.getIntValue();
				best = entry.getIntKey();
			}
		}
		return best;
	}

	private void skipDry(long packed) {
		int at = dryAt.get(packed);
		if (at >= 0 && at < bk.size() && bk.getByte(at) == DRY) bk.set(at, (byte) 0);
	}

	private void skipDredge(long packed) {
		int at = dredgeAt.get(packed);
		if (at >= 0 && at < bk.size() && bk.getByte(at) == DREDGE) bk.set(at, (byte) 0);
	}

	private void add(byte kind, int x, int y, int z, int state, boolean insideCrate) {
		bx.add(x);
		by.add(y);
		bz.add(z);
		bst.add(state);
		bk.add(kind);
		bin.add((byte) (insideCrate ? 1 : 0));
	}

	private boolean copyOut() {
		int n = 0;
		for (int i = 0; i < bk.size(); i++) {
			if (bk.getByte(i) != 0) n++;
		}
		if (n == 0) return false;
		x = new int[n];
		y = new int[n];
		z = new int[n];
		stateId = new int[n];
		kind = new byte[n];
		inside = new boolean[n];
		int w = 0;
		for (int i = 0; i < bk.size(); i++) {
			byte k = bk.getByte(i);
			if (k == 0) continue;
			x[w] = bx.getInt(i);
			y[w] = by.getInt(i);
			z[w] = bz.getInt(i);
			stateId[w] = bst.getInt(i);
			kind[w] = k;
			inside[w] = bin.getByte(i) != 0;
			w++;
		}
		return true;
	}

	private static int surfaceSolidY(ServerLevel level, int x, int z) {
		if (Math.abs(x) >= LIMIT || Math.abs(z) >= LIMIT) return NO_FLOOR;
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return NO_FLOOR;
		int h = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
		if (h < level.getMinBuildHeight() || h >= level.getMaxBuildHeight()) return NO_FLOOR;
		BlockState at = chunk.getBlockState(new BlockPos(x, h, z));
		if (at.isAir() || !at.getFluidState().isEmpty() || isPlant(at)) return h - 1;
		return h;
	}

	private static BlockState read(ServerLevel level, int x, int y, int z) {
		if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return null;
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return null;
		return chunk.getBlockState(new BlockPos(x, y, z));
	}

	private static long columnKey(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	private static int colX(long col) {
		return (int) (col >> 32);
	}

	private static int colZ(long col) {
		return (int) col;
	}

	/** 只清船体压到的水草，边缘再随机咬掉几簇，不削成方框。 */
	private void clearPlants(ServerLevel level, LongOpenHashSet hull, LongOpenHashSet hullCols,
			Long2IntOpenHashMap floorAt) {
		int plants = 0;
		LongOpenHashSet done = new LongOpenHashSet();
		LongIterator it = hullCols.iterator();
		while (it.hasNext() && plants < PLANT_CAP) {
			long col = it.nextLong();
			plants = clearPlantColumn(level, hull, colX(col), colZ(col), floorAt, plants, 4);
			int x = colX(col);
			int z = colZ(col);
			for (int dx = -1; dx <= 1 && plants < PLANT_CAP; dx++) {
				for (int dz = -1; dz <= 1 && plants < PLANT_CAP; dz++) {
					if (dx == 0 && dz == 0) continue;
					int nx = x + dx;
					int nz = z + dz;
					long nc = columnKey(nx, nz);
					if (hullCols.contains(nc) || !done.add(nc)) continue;
					if (!frayEdge(nx, nz)) continue;
					plants = clearPlantColumn(level, hull, nx, nz, floorAt, plants, 2);
				}
			}
		}
	}

	private int clearPlantColumn(ServerLevel level, LongOpenHashSet hull, int px, int pz,
			Long2IntOpenHashMap floorAt, int plants, int height) {
		if (plants >= PLANT_CAP) return plants;
		long col = columnKey(px, pz);
		int surf = floorAt.containsKey(col) ? floorAt.get(col) : surfaceSolidY(level, px, pz);
		if (surf == NO_FLOOR) return plants;
		int py = surf;
		BlockState top = read(level, px, py, pz);
		if (top == null || !isPlant(top)) py = surf + 1;
		for (int step = 0; step < height && plants < PLANT_CAP; step++) {
			if (py < level.getMinBuildHeight() || py >= level.getMaxBuildHeight()) break;
			long packed = BlockPos.asLong(px, py, pz);
			if (hull.contains(packed)) {
				py++;
				continue;
			}
			BlockState cur = read(level, px, py, pz);
			if (cur == null || !isPlant(cur)) break;
			BlockState repl = cur.getFluidState().is(FluidTags.WATER)
					? Blocks.WATER.defaultBlockState()
					: Blocks.AIR.defaultBlockState();
			add(PLANT, px, py, pz, Block.BLOCK_STATE_REGISTRY.getId(repl), false);
			plants++;
			py++;
		}
		return plants;
	}

	/** 大约四成的边缘格子才清，边界是碎的。 */
	private static boolean frayEdge(int x, int z) {
		int h = (x * 73428767) ^ (z * 912931);
		return (h & 7) < 3;
	}

	/** 船舱里高出龙骨的沙子和石头挖成空气。龙骨那一层留着当地板。 */
	private void dredgeCabin(ServerLevel level, LongOpenHashSet hull, LongOpenHashSet hullCols,
			Long2IntOpenHashMap colMin, Long2IntOpenHashMap colMax, int keelWorld,
			LongOpenHashSet planned, int airId) {
		LongArrayList queue = new LongArrayList();
		LongOpenHashSet seen = new LongOpenHashSet();
		LongIterator cols = hullCols.iterator();
		while (cols.hasNext() && seen.size() < 32768) {
			long col = cols.nextLong();
			int px = colX(col);
			int pz = colZ(col);
			int low = colMin.get(col);
			int high = colMax.get(col);
			for (int py = keelWorld + 1; py < high && seen.size() < 32768; py++) {
				long packed = BlockPos.asLong(px, py, pz);
				if (hull.contains(packed) || planned.contains(packed) || seen.contains(packed)) continue;
				BlockState cur = read(level, px, py, pz);
				if (cur == null || !isCabinFill(cur)) continue;
				boolean between = py > low && py < high;
				if (!between && sideHull(hull, px, py, pz) < 2) continue;
				seen.add(packed);
				queue.add(packed);
			}
		}
		int head = 0;
		while (head < queue.size() && seen.size() < 32768) {
			long packed = queue.getLong(head++);
			int px = BlockPos.getX(packed);
			int py = BlockPos.getY(packed);
			int pz = BlockPos.getZ(packed);
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				int nx = px + dir.getStepX();
				int nz = pz + dir.getStepZ();
				long ncol = columnKey(nx, nz);
				if (!hullCols.contains(ncol)) continue;
				int nHigh = colMax.get(ncol);
				if (py <= keelWorld || py >= nHigh) continue;
				long np = BlockPos.asLong(nx, py, nz);
				if (hull.contains(np) || planned.contains(np) || seen.contains(np)) continue;
				BlockState cur = read(level, nx, py, nz);
				if (cur == null || !isCabinFill(cur)) continue;
				seen.add(np);
				queue.add(np);
			}
		}
		LongIterator dig = seen.iterator();
		while (dig.hasNext()) {
			long packed = dig.nextLong();
			int x = BlockPos.getX(packed);
			int y = BlockPos.getY(packed);
			int z = BlockPos.getZ(packed);
			dredgeAt.put(packed, bx.size());
			add(DREDGE, x, y, z, airId, false);
		}
	}

	private static boolean isCabinFill(BlockState state) {
		return isSoftSolid(state) || isBuriedStone(state);
	}

	private static int sideHull(LongOpenHashSet hull, int x, int y, int z) {
		int n = 0;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			if (hull.contains(BlockPos.asLong(x + dir.getStepX(), y, z + dir.getStepZ()))) n++;
		}
		return n;
	}

	private void scatterMagma(ServerLevel level, RandomSource random, LongOpenHashSet hullCols,
			Long2IntOpenHashMap floorAt, LongOpenHashSet planned) {
		LongArrayList ring = new LongArrayList();
		LongOpenHashSet ringSeen = new LongOpenHashSet();
		int seen = 0;
		LongIterator cols = hullCols.iterator();
		while (cols.hasNext()) {
			long col = cols.nextLong();
			int x = colX(col);
			int z = colZ(col);
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					int cheb = Math.max(Math.abs(dx), Math.abs(dz));
					if (cheb < 1 || cheb > 2) continue;
					int nx = x + dx;
					int nz = z + dz;
					if (Math.abs(nx) >= LIMIT || Math.abs(nz) >= LIMIT) continue;
					long nc = columnKey(nx, nz);
					if (hullCols.contains(nc) || !ringSeen.add(nc)) continue;
					seen++;
					if (ring.size() < 48) ring.add(nc);
					else {
						int j = random.nextInt(seen);
						if (j < 48) ring.set(j, nc);
					}
				}
			}
		}
		if (ring.isEmpty()) return;
		int want = 6 + random.nextInt(7);
		int magmaId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.MAGMA_BLOCK.defaultBlockState());
		int n = ring.size();
		int placed = 0;
		for (int i = 0; i < n && placed < want; i++) {
			int j = i + (n - i <= 1 ? 0 : random.nextInt(n - i));
			long a = ring.getLong(i);
			long b = ring.getLong(j);
			ring.set(i, b);
			ring.set(j, a);
			int px = colX(b);
			int pz = colZ(b);
			int surf = floorAt.containsKey(b) ? floorAt.get(b) : surfaceSolidY(level, px, pz);
			if (surf == NO_FLOOR) continue;
			long packed = BlockPos.asLong(px, surf, pz);
			if (planned.contains(packed)) continue;
			BlockState cur = read(level, px, surf, pz);
			if (cur == null || !isSoftSolid(cur)) continue;
			add(MAGMA, px, surf, pz, magmaId, false);
			planned.add(packed);
			placed++;
		}
	}
}
