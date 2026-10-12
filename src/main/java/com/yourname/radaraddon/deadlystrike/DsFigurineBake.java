package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.blueprint.CopycatMaterialNbt;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.UUID;

/**
 * 只读船坞方块。{@code getBlockState} / {@code getChunkNow}，不 {@code getBlockEntity}，
 * 不碰 {@code FullShipIO}、{@code VS2ShipOps}、蓝图出入库。
 * 每格记下外壳方块和伪装材质。客户端用已加载的模型画；没有模型再退回碰撞盒。
 * 超过 {@link #MAX} 时按步长抽稀，坐标仍是原来的格子。
 */
public final class DsFigurineBake {

	private static final IdentityHashMap<Block, Boolean> CAMO = new IdentityHashMap<>();

	public static final int MAX = 16384;
	private static final int BUDGET = 1536;
	private static final int PHASE_COUNT = 1;
	private static final int PHASE_FILL = 2;
	private static final int[] DX = {1, -1, 0, 0, 0, 0};
	private static final int[] DY = {0, 0, 1, -1, 0, 0};
	private static final int[] DZ = {0, 0, 0, 0, 1, -1};
	/** 碰撞盒是整格。梁、板、楼梯为 false。 */
	private static final IdentityHashMap<BlockState, Boolean> FULL_SHAPE = new IdentityHashMap<>();
	/** 不透光整格。半砖、楼梯、栅栏、玻璃、伪装梁都不挡。 */
	private static final IdentityHashMap<BlockState, Boolean> SOLID_COVER = new IdentityHashMap<>();

	private DsFigurineBake() {
	}

	public static void begin(DsFigurineBlockEntity be, ServerPlayer player) {
		if (be == null || player == null) {
			return;
		}
		ServerLevel level = player.serverLevel();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (be.baking) {
			tell(player, "还在拓印这艘船");
			return;
		}
		long shipId = lookShip(level, player);
		if (shipId == 0L) {
			shipId = VsPhysics.shipId(VsPhysics.shipAt(level, player.blockPosition()));
		}
		if (shipId == 0L) {
			shipId = VsPhysics.shipId(VsPhysics.shipAt(level, be.getBlockPos()));
		}
		if (shipId == 0L) {
			tell(player, "先瞄准一艘已加载的船，或站在船上再点");
			return;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(level, shipId);
		}
		if (ship == null) {
			tell(player, "这艘船现在不在");
			return;
		}
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) {
			tell(player, "这艘船没有船坞快照");
			return;
		}
		int minX = (int) Math.floor(yard.minX);
		int minY = (int) Math.floor(yard.minY);
		int minZ = (int) Math.floor(yard.minZ);
		int maxX = (int) Math.ceil(yard.maxX) - 1;
		int maxY = (int) Math.ceil(yard.maxY) - 1;
		int maxZ = (int) Math.ceil(yard.maxZ) - 1;
		if (maxX < minX) {
			maxX = minX;
		}
		if (maxY < minY) {
			maxY = minY;
		}
		if (maxZ < minZ) {
			maxZ = minZ;
		}
		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;
		if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0 || sizeX > 32767 || sizeY > 32767 || sizeZ > 32767) {
			tell(player, "船坞包围盒异常，手办没拓");
			return;
		}
		int cx0 = minX >> 4;
		int cz0 = minZ >> 4;
		int cx1 = maxX >> 4;
		int cz1 = maxZ >> 4;
		long area = (cx1 - cx0 + 1L) * (cz1 - cz0 + 1L);
		if (area <= 0L || area > 65536L) {
			tell(player, "船坞包围盒异常，手办没拓");
			return;
		}
		be.baking = true;
		be.phase = PHASE_COUNT;
		be.jobShip = shipId;
		be.who = player.getUUID();
		be.minX = minX;
		be.minY = minY;
		be.minZ = minZ;
		be.maxX = maxX;
		be.maxY = maxY;
		be.maxZ = maxZ;
		be.cx0 = cx0;
		be.cz0 = cz0;
		be.cx1 = cx1;
		be.cz1 = cz1;
		be.cx = cx0;
		be.cz = cz0;
		be.cursorReady = false;
		be.surfaceSeen = 0;
		be.walkIndex = 0;
		be.stored = 0;
		be.stride = 1;
		be.dbgChunks = 0;
		be.dbgSolids = 0;
		be.dbgFull = 0;
		be.dbgPart = 0;
		be.dbgBarrel = 0;
		be.dbgSample = null;
		be.boxScratch = new int[DsFigurineShape.MAX_BOX];
		be.accX = null;
		be.accY = null;
		be.accZ = null;
		be.accRgb = null;
		be.accExt = null;
		be.accShell = null;
		be.accMat = null;
		be.palList = null;
		be.palMap = null;
		tell(player, "正在拓印船壳");
		// #region agent log
		DsNdjson.log("A", "DsFigurineBake.begin", "bake-start",
				"{\"ship\":" + shipId + ",\"sx\":" + sizeX + ",\"sy\":" + sizeY + ",\"sz\":" + sizeZ
						+ ",\"area\":" + area + "}");
		// #endregion
	}

	public static void step(DsFigurineBlockEntity be, ServerLevel world) {
		if (be == null || !be.baking || world == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
			return;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(world, be.jobShip);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(world, be.jobShip);
		}
		ServerLevel yard = ship == null ? null : VS2ReflectionHelper.resolveShipyardLevel(ship, world);
		if (yard == null || !VS2ReflectionHelper.isLiveMinecraftLevel(yard)) {
			fail(be, world, "船已经不在了");
			return;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos npos = new BlockPos.MutableBlockPos();
		int checks = 0;
		int guard = 0;
		while (be.baking && checks < BUDGET && guard++ < 200000) {
			if (be.cz > be.cz1) {
				finishPhase(be, world);
				return;
			}
			if (!yard.getChunkSource().hasChunk(be.cx, be.cz)) {
				nextChunk(be);
				checks++;
				continue;
			}
			LevelChunk chunk = yard.getChunkSource().getChunkNow(be.cx, be.cz);
			if (chunk == null) {
				nextChunk(be);
				checks++;
				continue;
			}
			checks += scanChunk(be, yard, chunk, pos, npos, BUDGET - checks);
		}
	}

	private static int scanChunk(DsFigurineBlockEntity be, ServerLevel yard, LevelChunk chunk,
			BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos npos, int budget) {
		int x0 = Math.max(be.minX, be.cx << 4);
		int x1 = Math.min(be.maxX, (be.cx << 4) + 15);
		int z0 = Math.max(be.minZ, be.cz << 4);
		int z1 = Math.min(be.maxZ, (be.cz << 4) + 15);
		if (x0 > x1 || z0 > z1) {
			nextChunk(be);
			return 1;
		}
		if (!be.cursorReady) {
			be.lx = x0;
			be.ly = be.minY;
			be.lz = z0;
			be.cursorReady = true;
			be.dbgChunks++;
		}
		int used = 0;
		while (used < budget) {
			if (be.ly > be.maxY) {
				be.ly = be.minY;
				be.lx++;
				if (be.lx > x1) {
					be.lx = x0;
					be.lz++;
					if (be.lz > z1) {
						nextChunk(be);
						return used + 1;
					}
				}
			}
			pos.set(be.lx, be.ly, be.lz);
			consider(be, yard, chunk, pos, npos);
			be.ly++;
			used++;
		}
		return used;
	}

	private static void consider(DsFigurineBlockEntity be, ServerLevel yard, LevelChunk chunk,
			BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos npos) {
		BlockState st = chunk.getBlockState(pos);
		if (st.isAir()) {
			return;
		}
		if (!st.getFluidState().isEmpty() && !st.canOcclude() && !camo(st.getBlock())) {
			return;
		}
		be.dbgSolids++;
		if (hidesInside(st, chunk, pos) && !exposed(be, yard, chunk, pos, npos)) {
			return;
		}
		if (be.phase == PHASE_COUNT) {
			be.surfaceSeen++;
			return;
		}
		if (be.boxScratch == null) {
			be.boxScratch = new int[DsFigurineShape.MAX_BOX];
		}
		int nbox = DsFigurineShape.boxes(st, pos, be.boxScratch);
		boolean partial = nbox != 1 || be.boxScratch[0] != DsFigurineShape.FULL;
		if (DsFigurineShape.wideDualBarrel(st)) {
			be.dbgBarrel++;
		}
		if (partial) {
			be.dbgPart++;
			if (be.dbgSample == null) {
				ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
				be.dbgSample = id == null ? "" : id.toString();
			}
		} else {
			be.dbgFull++;
		}
		int rx = pos.getX() - be.minX;
		int ry = pos.getY() - be.minY;
		int rz = pos.getZ() - be.minZ;
		int index = be.walkIndex++;
		if (rx < 0 || ry < 0 || rz < 0 || rx > 32767 || ry > 32767 || rz > 32767) {
			return;
		}
		if (be.stride > 1 && (index % be.stride) != 0) {
			return;
		}
		if (be.accX == null || be.accY == null || be.accZ == null || be.accShell == null || be.accMat == null) {
			return;
		}
		if (be.stored >= be.accX.length || be.stored >= be.accY.length || be.stored >= be.accZ.length
				|| be.stored >= be.accShell.length || be.stored >= be.accMat.length) {
			return;
		}
		BlockState mat = materialOf(st, chunk, pos);
		int at = be.stored++;
		be.accX[at] = (short) rx;
		be.accY[at] = (short) ry;
		be.accZ[at] = (short) rz;
		be.accShell[at] = paletteId(be, st);
		be.accMat[at] = paletteId(be, mat == null ? st : mat);
	}

	private static boolean exposed(DsFigurineBlockEntity be, ServerLevel yard, LevelChunk home,
			BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos npos) {
		int px = pos.getX();
		int py = pos.getY();
		int pz = pos.getZ();
		for (int i = 0; i < 6; i++) {
			int nx = px + DX[i];
			int ny = py + DY[i];
			int nz = pz + DZ[i];
			if (nx < be.minX || ny < be.minY || nz < be.minZ || nx > be.maxX || ny > be.maxY || nz > be.maxZ) {
				return true;
			}
			LevelChunk ch = home;
			if ((nx >> 4) != (px >> 4) || (nz >> 4) != (pz >> 4)) {
				ch = yard.getChunkSource().getChunkNow(nx >> 4, nz >> 4);
				if (ch == null) {
					return true;
				}
			}
			npos.set(nx, ny, nz);
			BlockState ns = ch.getBlockState(npos);
			if (ns.isAir() || (!ns.getFluidState().isEmpty() && !ns.canOcclude())) {
				return true;
			}
			if (!covers(ns, ch, npos)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 梁和柱子即使用六个邻居也不丢。只有不透光整格才允许被埋掉。
	 * 填了整块材质的伪装梁仍是梁，不能按材质当成整格。
	 */
	private static boolean hidesInside(BlockState st, LevelChunk chunk, BlockPos pos) {
		if (st == null || keepThin(st)) {
			return false;
		}
		if (camo(st.getBlock())) {
			BlockState mat = materialOf(st, chunk, pos);
			if (mat == null || mat.isAir() || mat.getBlock() == st.getBlock()) {
				return false;
			}
			return solidCover(mat);
		}
		return solidCover(st);
	}

	/** 半砖、楼梯、伪装梁都不挡。整格伪装块要看填进去的材质，不看梁的材质。 */
	private static boolean covers(BlockState st, LevelChunk chunk, BlockPos pos) {
		if (st == null || st.isAir() || !shapeFull(st)) {
			return false;
		}
		if (camo(st.getBlock())) {
			BlockState mat = materialOf(st, chunk, pos);
			if (mat == null || mat.isAir() || mat.getBlock() == st.getBlock()) {
				return false;
			}
			return solidCover(mat);
		}
		return solidCover(st);
	}

	private static boolean keepThin(BlockState st) {
		if (!shapeFull(st)) {
			return true;
		}
		try {
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
			if (id == null) {
				return false;
			}
			String path = id.getPath();
			return path.contains("beam") || path.contains("pillar") || path.contains("column")
					|| path.contains("girder") || path.contains("shaft");
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean shapeFull(BlockState st) {
		if (st == null || st.isAir()) {
			return false;
		}
		Boolean have = FULL_SHAPE.get(st);
		if (have != null) {
			return have;
		}
		boolean full = false;
		try {
			VoxelShape shape = st.getShape(DsFigurineAirReader.IT, BlockPos.ZERO);
			full = shape != null && Block.isShapeFullBlock(shape);
		} catch (Throwable ignored) {
		}
		if (FULL_SHAPE.size() > 4096) {
			FULL_SHAPE.clear();
		}
		FULL_SHAPE.put(st, full);
		return full;
	}

	private static boolean solidCover(BlockState st) {
		if (st == null || st.isAir()) {
			return false;
		}
		Boolean have = SOLID_COVER.get(st);
		if (have != null) {
			return have;
		}
		boolean solid = false;
		try {
			solid = st.canOcclude() && shapeFull(st);
		} catch (Throwable ignored) {
		}
		if (SOLID_COVER.size() > 4096) {
			SOLID_COVER.clear();
		}
		SOLID_COVER.put(st, solid);
		return solid;
	}

	private static BlockState materialOf(BlockState st, LevelChunk chunk, BlockPos pos) {
		if (st == null || !camo(st.getBlock())) {
			return st;
		}
		BlockEntity be = chunk.getBlockEntities().get(pos);
		if (be == null) {
			return st;
		}
		try {
			CompoundTag tag = new CompoundTag();
			CopycatMaterialNbt.stamp(tag, be);
			BlockState mat = CopycatMaterialNbt.primaryOf(CopycatMaterialNbt.parse(tag));
			if (mat != null && !mat.isAir()) {
				return mat;
			}
		} catch (Throwable ignored) {
		}
		return st;
	}

	private static int paletteId(DsFigurineBlockEntity be, BlockState st) {
		if (st == null) {
			st = Blocks.AIR.defaultBlockState();
		}
		if (be.palMap == null || be.palList == null) {
			be.palMap = new HashMap<>();
			be.palList = new ArrayList<>();
		}
		Integer have = be.palMap.get(st);
		if (have != null) {
			return have;
		}
		if (be.palList.size() >= DsFigurineBakePacket.PALETTE_MAX) {
			return 0;
		}
		int id = be.palList.size();
		be.palList.add(st);
		be.palMap.put(st, id);
		return id;
	}

	private static boolean camo(Block block) {
		if (block == null) {
			return false;
		}
		Boolean cached = CAMO.get(block);
		if (cached != null) {
			return cached;
		}
		boolean yes = false;
		try {
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
			if (id != null) {
				String ns = id.getNamespace();
				String path = id.getPath();
				if ("copycats".equals(ns) || "copyfoxies".equals(ns) || "copycat".equals(ns)
						|| path.contains("copycat") || path.contains("copyfox") || path.contains("copy_fox")) {
					yes = true;
				}
			}
		} catch (Throwable ignored) {
		}
		CAMO.put(block, yes);
		return yes;
	}

	private static void nextChunk(DsFigurineBlockEntity be) {
		be.cursorReady = false;
		be.cx++;
		if (be.cx > be.cx1) {
			be.cx = be.cx0;
			be.cz++;
		}
	}

	private static void finishPhase(DsFigurineBlockEntity be, ServerLevel world) {
		// #region agent log
		DsNdjson.log("B", "DsFigurineBake.finishPhase", be.phase == PHASE_COUNT ? "count-done" : "fill-done",
				"{\"phase\":" + be.phase + ",\"surface\":" + be.surfaceSeen + ",\"chunks\":" + be.dbgChunks
						+ ",\"solids\":" + be.dbgSolids + ",\"stored\":" + be.stored + ",\"stride\":" + be.stride + "}");
		// #endregion
		if (be.phase == PHASE_COUNT) {
			if (be.surfaceSeen <= 0) {
				be.baking = false;
				tell(world, be.who, "已加载的船壳是空的，靠近船再点一次");
				return;
			}
			be.stride = be.surfaceSeen <= MAX ? 1 : (be.surfaceSeen + MAX - 1) / MAX;
			int cap = Math.min(be.surfaceSeen, MAX);
			be.accX = new short[cap];
			be.accY = new short[cap];
			be.accZ = new short[cap];
			be.accShell = new int[cap];
			be.accMat = new int[cap];
			be.palList = new ArrayList<>();
			be.palMap = new HashMap<>();
			be.stored = 0;
			be.walkIndex = 0;
			be.cx = be.cx0;
			be.cz = be.cz0;
			be.cursorReady = false;
			be.phase = PHASE_FILL;
			return;
		}
		// #region agent log
		String sample = be.dbgSample == null ? "" : be.dbgSample.replace("\\", "").replace("\"", "");
		DsNdjson.log("H", "DsFigurineBake.finishPhase", "shape",
				"{\"full\":" + be.dbgFull + ",\"part\":" + be.dbgPart + ",\"sample\":\"" + sample + "\"}");
		DsNdjson.log("I", "DsFigurineBake.finishPhase", "barrel",
				"{\"barrel\":" + be.dbgBarrel + "}");
		// #endregion
		publish(be, world);
	}

	private static void publish(DsFigurineBlockEntity be, ServerLevel world) {
		int n = be.stored;
		if (be.accX != null) {
			n = Math.min(n, be.accX.length);
		}
		if (be.accY != null) {
			n = Math.min(n, be.accY.length);
		}
		if (be.accZ != null) {
			n = Math.min(n, be.accZ.length);
		}
		n = Math.max(0, Math.min(n, MAX));
		be.count = n;
		be.spanX = be.maxX - be.minX + 1;
		be.spanY = be.maxY - be.minY + 1;
		be.spanZ = be.maxZ - be.minZ + 1;
		be.xs = new short[n];
		be.ys = new short[n];
		be.zs = new short[n];
		be.rgb = new int[0];
		be.ext = new int[0];
		be.shell = new int[n];
		be.mat = new int[n];
		be.modeled = true;
		if (n > 0 && be.accX != null) {
			System.arraycopy(be.accX, 0, be.xs, 0, n);
			System.arraycopy(be.accY, 0, be.ys, 0, n);
			System.arraycopy(be.accZ, 0, be.zs, 0, n);
			if (be.accShell != null) {
				System.arraycopy(be.accShell, 0, be.shell, 0, Math.min(n, be.accShell.length));
			}
			if (be.accMat != null) {
				System.arraycopy(be.accMat, 0, be.mat, 0, Math.min(n, be.accMat.length));
			}
		}
		int palN = be.palList == null ? 0 : be.palList.size();
		be.palette = new BlockState[palN];
		for (int i = 0; i < palN; i++) {
			BlockState st = be.palList.get(i);
			be.palette[i] = st == null ? Blocks.AIR.defaultBlockState() : st;
		}
		be.sourceShip = be.jobShip;
		be.gen++;
		be.baking = false;
		be.accX = null;
		be.accY = null;
		be.accZ = null;
		be.accRgb = null;
		be.accExt = null;
		be.accShell = null;
		be.accMat = null;
		be.palList = null;
		be.palMap = null;
		captureCrew(be, world);
		ServerPlayer who = player(world, be.who);
		String bonus = DsFigurinePlaque.stamp(be, world, who);
		be.setChanged();
		send(world, who, be);
		String people = be.crewCount > 0 ? "，船上 " + be.crewCount + " 人" : "";
		if (be.stride <= 1) {
			tell(who, "手办完成：" + n + " 格，按方块模型画" + people + bonus);
		} else {
			tell(who, "船壳有 " + be.surfaceSeen + " 格，手办收了 " + n + " 格" + people + bonus);
		}
	}

	static void send(ServerLevel level, ServerPlayer extra, DsFigurineBlockEntity be) {
		if (level == null || be == null || be.getBlockPos() == null) {
			return;
		}
		int total = Math.max(0, be.count);
		int parts = total == 0 ? 1 : (total + DsFigurineBakePacket.PART - 1) / DsFigurineBakePacket.PART;
		for (int part = 0; part < parts; part++) {
			int offset = part * DsFigurineBakePacket.PART;
			int n = total == 0 ? 0 : Math.min(DsFigurineBakePacket.PART, total - offset);
			short[] xs = new short[n];
			short[] ys = new short[n];
			short[] zs = new short[n];
			int[] shell = new int[n];
			int[] mat = new int[n];
			for (int i = 0; i < n; i++) {
				xs[i] = be.xs[offset + i];
				ys[i] = be.ys[offset + i];
				zs[i] = be.zs[offset + i];
				shell[i] = be.shell != null && offset + i < be.shell.length ? be.shell[offset + i] : 0;
				mat[i] = be.mat != null && offset + i < be.mat.length ? be.mat[offset + i] : shell[i];
			}
			BlockState[] pal = part == 0 && be.palette != null ? be.palette : new BlockState[0];
			int crew = part == 0 ? be.crewCount : 0;
			DsFigurineBakePacket pkt = new DsFigurineBakePacket(
					be.getBlockPos(), be.sourceShip, be.gen, part, parts,
					be.spanX, be.spanY, be.spanZ, total, offset, xs, ys, zs, shell, mat, pal, n,
					crew, be.crewMost, be.crewLeast, be.crewX, be.crewY, be.crewZ, be.crewYaw);
			DsFigurineChannel.sendTracking(level, be.getBlockPos(), pkt);
			if (extra != null) {
				DsFigurineChannel.sendToClient(extra, pkt);
			}
		}
	}

	private static void fail(DsFigurineBlockEntity be, ServerLevel world, String msg) {
		be.baking = false;
		tell(world, be.who, msg);
	}

	private static long lookShip(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 to = eye.add(player.getLookAngle().scale(96.0));
		WorldShipRayHit hit = WorldShipRayClip.clip(level, eye, to, 0L);
		if (hit == null || hit.miss() || hit.kind() != WorldShipRayKind.SHIP || hit.shipId() == 0L) {
			return 0L;
		}
		return hit.shipId();
	}

	public static void save(DsFigurineBlockEntity be, CompoundTag tag) {
		tag.putInt("gen", be.gen);
		tag.putByte("view", (byte) (be.displayMode == 0 ? 0 : 1));
		tag.putShort("zoom", (short) DsFigurineZoomPacket.clamp(be.zoom));
		tag.putShort("yaw", (short) DsFigurineYawPacket.wrap(be.yawDeg));
		tag.putByte("nx", (byte) be.nudgeX);
		tag.putByte("ny", (byte) be.nudgeY);
		tag.putByte("nz", (byte) be.nudgeZ);
		DsFigurinePlaque.write(be, tag);
		if (be.modeled) {
			saveModel(be, tag);
			return;
		}
		tag.putByte("grain", (byte) DsFigurineShape.UNIT);
		tag.putLong("ship", be.sourceShip);
		tag.putInt("sx", be.spanX);
		tag.putInt("sy", be.spanY);
		tag.putInt("sz", be.spanZ);
		int n = Math.max(0, Math.min(be.count, MAX));
		if (be.xs == null || be.ys == null || be.zs == null || be.rgb == null) {
			n = 0;
		} else {
			n = Math.min(n, Math.min(be.xs.length, Math.min(be.ys.length, Math.min(be.zs.length, be.rgb.length))));
		}
		byte[] raw = new byte[n * 13];
		int p = 0;
		for (int i = 0; i < n; i++) {
			putShort(raw, p, be.xs[i]);
			p += 2;
			putShort(raw, p, be.ys[i]);
			p += 2;
			putShort(raw, p, be.zs[i]);
			p += 2;
			int c = be.rgb[i];
			raw[p++] = (byte) (c >> 16);
			raw[p++] = (byte) (c >> 8);
			raw[p++] = (byte) c;
			int e = be.ext != null && i < be.ext.length ? be.ext[i] : DsFigurineShape.FULL;
			raw[p++] = (byte) (e >> 24);
			raw[p++] = (byte) (e >> 16);
			raw[p++] = (byte) (e >> 8);
			raw[p++] = (byte) e;
		}
		tag.putByteArray("vox", raw);
	}

	private static void saveModel(DsFigurineBlockEntity be, CompoundTag tag) {
		tag.putByte("kind", (byte) 1);
		tag.putLong("ship", be.sourceShip);
		tag.putInt("sx", be.spanX);
		tag.putInt("sy", be.spanY);
		tag.putInt("sz", be.spanZ);
		ListTag pal = new ListTag();
		BlockState[] states = be.palette == null ? new BlockState[0] : be.palette;
		int palN = Math.min(states.length, DsFigurineBakePacket.PALETTE_MAX);
		for (int i = 0; i < palN; i++) {
			BlockState st = states[i] == null ? Blocks.AIR.defaultBlockState() : states[i];
			try {
				pal.add(NbtUtils.writeBlockState(st));
			} catch (Throwable ignored) {
				pal.add(NbtUtils.writeBlockState(Blocks.AIR.defaultBlockState()));
			}
		}
		tag.put("pal", pal);
		int n = Math.max(0, Math.min(be.count, MAX));
		if (be.xs == null || be.ys == null || be.zs == null || be.shell == null || be.mat == null) {
			n = 0;
		} else {
			n = Math.min(n, Math.min(be.xs.length, Math.min(be.ys.length, Math.min(be.zs.length,
					Math.min(be.shell.length, be.mat.length)))));
		}
		byte[] raw = new byte[n * 10];
		int p = 0;
		for (int i = 0; i < n; i++) {
			putShort(raw, p, be.xs[i]);
			p += 2;
			putShort(raw, p, be.ys[i]);
			p += 2;
			putShort(raw, p, be.zs[i]);
			p += 2;
			putShort(raw, p, (short) be.shell[i]);
			p += 2;
			putShort(raw, p, (short) be.mat[i]);
			p += 2;
		}
		tag.putByteArray("vox", raw);
		ListTag crew = new ListTag();
		int cn = Math.min(be.crewCount, DsFigurineBakePacket.CREW_MAX);
		for (int i = 0; i < cn; i++) {
			if (be.crewMost == null || i >= be.crewMost.length || be.crewLeast == null || i >= be.crewLeast.length) {
				break;
			}
			CompoundTag one = new CompoundTag();
			one.putLong("m", be.crewMost[i]);
			one.putLong("l", be.crewLeast[i]);
			one.putFloat("x", be.crewX != null && i < be.crewX.length ? be.crewX[i] : 0f);
			one.putFloat("y", be.crewY != null && i < be.crewY.length ? be.crewY[i] : 0f);
			one.putFloat("z", be.crewZ != null && i < be.crewZ.length ? be.crewZ[i] : 0f);
			one.putFloat("yaw", be.crewYaw != null && i < be.crewYaw.length ? be.crewYaw[i] : 0f);
			crew.add(one);
		}
		tag.put("crew", crew);
	}

	private static void captureCrew(DsFigurineBlockEntity be, ServerLevel world) {
		be.crewCount = 0;
		be.crewMost = new long[0];
		be.crewLeast = new long[0];
		be.crewX = new float[0];
		be.crewY = new float[0];
		be.crewZ = new float[0];
		be.crewYaw = new float[0];
		if (world == null || world.getServer() == null) {
			return;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipById(world, be.jobShip);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(world, be.jobShip);
		}
		if (ship == null) {
			return;
		}
		float shipYaw = 0f;
		Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
		if (fwd != null && (Math.abs(fwd.x) > 1.0E-4 || Math.abs(fwd.z) > 1.0E-4)) {
			shipYaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
		}
		int cap = DsFigurineBakePacket.CREW_MAX;
		long[] most = new long[cap];
		long[] least = new long[cap];
		float[] xs = new float[cap];
		float[] ys = new float[cap];
		float[] zs = new float[cap];
		float[] yaw = new float[cap];
		int n = 0;
		for (ServerPlayer player : world.players()) {
			if (n >= cap || player == null || player.isSpectator()) {
				continue;
			}
			if (VsPhysics.shipId(VsPhysics.shipAt(world, player.blockPosition())) != be.jobShip) {
				continue;
			}
			Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, player.getX(), player.getY(), player.getZ());
			if (yard == null) {
				continue;
			}
			float rx = (float) (yard.x - be.minX);
			float ry = (float) (yard.y - be.minY);
			float rz = (float) (yard.z - be.minZ);
			if (rx < -4f || ry < -4f || rz < -4f || rx > be.spanX + 4f || ry > be.spanY + 4f || rz > be.spanZ + 4f) {
				continue;
			}
			most[n] = player.getUUID().getMostSignificantBits();
			least[n] = player.getUUID().getLeastSignificantBits();
			xs[n] = rx;
			ys[n] = ry;
			zs[n] = rz;
			yaw[n] = Mth.wrapDegrees(player.getYRot() - shipYaw);
			n++;
		}
		be.crewCount = n;
		be.crewMost = most;
		be.crewLeast = least;
		be.crewX = xs;
		be.crewY = ys;
		be.crewZ = zs;
		be.crewYaw = yaw;
		// #region agent log
		DsNdjson.log("L", "DsFigurineBake.captureCrew", "crew", "{\"n\":" + n + "}");
		// #endregion
	}

	public static void load(DsFigurineBlockEntity be, CompoundTag tag) {
		be.gen = tag.getInt("gen");
		be.displayMode = tag.getByte("view") == 1 ? 1 : 0;
		be.zoom = tag.contains("zoom") ? DsFigurineZoomPacket.clamp(tag.getShort("zoom")) : DsFigurineZoomPacket.NORMAL;
		be.yawDeg = tag.contains("yaw") ? DsFigurineYawPacket.wrap(tag.getShort("yaw")) : 0;
		be.nudgeX = DsFigurineTune.clampPx(tag.getByte("nx"));
		be.nudgeY = DsFigurineTune.clampPx(tag.getByte("ny"));
		be.nudgeZ = DsFigurineTune.clampPx(tag.getByte("nz"));
		DsFigurinePlaque.read(be, tag);
		be.sourceShip = tag.getLong("ship");
		be.spanX = tag.getInt("sx");
		be.spanY = tag.getInt("sy");
		be.spanZ = tag.getInt("sz");
		if (tag.getByte("kind") == 1) {
			loadModel(be, tag);
			DsFigurineLuckyIndex.sync(be);
			return;
		}
		be.modeled = false;
		be.palette = new BlockState[0];
		be.shell = new int[0];
		be.mat = new int[0];
		be.crewCount = 0;
		be.crewMost = new long[0];
		be.crewLeast = new long[0];
		be.crewX = new float[0];
		be.crewY = new float[0];
		be.crewZ = new float[0];
		be.crewYaw = new float[0];
		byte[] raw = tag.getByteArray("vox");
		boolean fine = tag.getByte("grain") == DsFigurineShape.UNIT;
		int stride = fine ? 13 : 9;
		int n = raw.length / stride;
		if (n > MAX) {
			n = MAX;
		}
		be.count = n;
		be.xs = new short[n];
		be.ys = new short[n];
		be.zs = new short[n];
		be.rgb = new int[n];
		be.ext = new int[n];
		int p = 0;
		for (int i = 0; i < n; i++) {
			be.xs[i] = getShort(raw, p);
			p += 2;
			be.ys[i] = getShort(raw, p);
			p += 2;
			be.zs[i] = getShort(raw, p);
			p += 2;
			int r = raw[p++] & 255;
			int g = raw[p++] & 255;
			int b = raw[p++] & 255;
			be.rgb[i] = (r << 16) | (g << 8) | b;
			if (fine) {
				int e = ((raw[p++] & 255) << 24) | ((raw[p++] & 255) << 16) | ((raw[p++] & 255) << 8) | (raw[p++] & 255);
				be.ext[i] = e == 0 ? DsFigurineShape.FULL : e;
			} else {
				be.ext[i] = DsFigurineShape.FULL;
			}
		}
		be.revision++;
		DsFigurineLuckyIndex.sync(be);
	}

	private static void loadModel(DsFigurineBlockEntity be, CompoundTag tag) {
		ListTag pal = tag.getList("pal", Tag.TAG_COMPOUND);
		int palN = Math.min(pal.size(), DsFigurineBakePacket.PALETTE_MAX);
		be.palette = new BlockState[palN];
		for (int i = 0; i < palN; i++) {
			try {
				BlockState st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), pal.getCompound(i));
				be.palette[i] = st == null ? Blocks.AIR.defaultBlockState() : st;
			} catch (Throwable ignored) {
				be.palette[i] = Blocks.AIR.defaultBlockState();
			}
		}
		byte[] raw = tag.getByteArray("vox");
		int n = raw.length / 10;
		if (n > MAX) {
			n = MAX;
		}
		be.count = n;
		be.xs = new short[n];
		be.ys = new short[n];
		be.zs = new short[n];
		be.shell = new int[n];
		be.mat = new int[n];
		be.rgb = new int[0];
		be.ext = new int[0];
		be.modeled = true;
		int p = 0;
		for (int i = 0; i < n; i++) {
			be.xs[i] = getShort(raw, p);
			p += 2;
			be.ys[i] = getShort(raw, p);
			p += 2;
			be.zs[i] = getShort(raw, p);
			p += 2;
			be.shell[i] = getShort(raw, p) & 65535;
			p += 2;
			be.mat[i] = getShort(raw, p) & 65535;
			p += 2;
		}
		ListTag crew = tag.getList("crew", Tag.TAG_COMPOUND);
		int cn = Math.min(crew.size(), DsFigurineBakePacket.CREW_MAX);
		be.crewCount = cn;
		be.crewMost = new long[cn];
		be.crewLeast = new long[cn];
		be.crewX = new float[cn];
		be.crewY = new float[cn];
		be.crewZ = new float[cn];
		be.crewYaw = new float[cn];
		for (int i = 0; i < cn; i++) {
			CompoundTag one = crew.getCompound(i);
			be.crewMost[i] = one.getLong("m");
			be.crewLeast[i] = one.getLong("l");
			be.crewX[i] = one.getFloat("x");
			be.crewY[i] = one.getFloat("y");
			be.crewZ[i] = one.getFloat("z");
			be.crewYaw[i] = one.getFloat("yaw");
		}
		be.revision++;
	}

	private static void putShort(byte[] raw, int p, short v) {
		raw[p] = (byte) (v >> 8);
		raw[p + 1] = (byte) v;
	}

	private static short getShort(byte[] raw, int p) {
		return (short) (((raw[p] & 255) << 8) | (raw[p + 1] & 255));
	}

	private static void tell(ServerLevel level, UUID who, String msg) {
		tell(player(level, who), msg);
	}

	private static ServerPlayer player(ServerLevel level, UUID who) {
		if (level == null || who == null || level.getServer() == null) {
			return null;
		}
		return level.getServer().getPlayerList().getPlayer(who);
	}

	private static void tell(ServerPlayer player, String msg) {
		// #region agent log
		DsNdjson.log("A", "DsFigurineBake.tell", msg == null ? "" : msg, "{}");
		// #endregion
		if (player != null && msg != null && !msg.isEmpty()) {
			player.displayClientMessage(Component.literal(msg), true);
		}
	}
}
