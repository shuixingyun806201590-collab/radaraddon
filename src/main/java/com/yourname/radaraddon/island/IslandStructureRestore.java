package com.yourname.radaraddon.island;

import com.mojang.datafixers.util.Either;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * OP 从自然结构 NBT 差分复原 AI 岛：只补缺失/不一致的非空气格，不把模板空气盖到玩家多放的方块上。
 * 分两阶段：先扫再放，少缺则每 tick 约 400 格，缺很多时抬到 1200。
 */
public final class IslandStructureRestore {

	private static final int INSPECT_PER_TICK = 2500;
	private static final int PLACE_FEW = 400;
	private static final int PLACE_MID = 700;
	private static final int PLACE_MANY = 1200;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | 32;
	private static final ResourceLocation HARBOR_OFFICE = new ResourceLocation("taov_core", "harbor_office");

	private static Job job;

	private IslandStructureRestore() {}

	public static void tick(ServerLevel sl) {
		if (job == null || sl == null) return;
		if (job.dim != sl.dimension()) return;
		try {
			job.tick(sl);
		} catch (Throwable t) {
			fail("§c复原中断: " + t.getClass().getSimpleName() + ": " + t.getMessage());
		}
	}

	public static String enqueue(ServerLevel sl, ServerPlayer op, TaovIslandStatsData island) {
		if (sl == null || island == null) return "§c找不到岛屿";
		BlockPos core = island.pos == null ? BlockPos.ZERO : island.pos;
		return enqueue(sl, op, core, Math.max(48, island.range), island.islandStructure);
	}

	public static String enqueue(ServerLevel sl, ServerPlayer op, BlockPos core, int range, String structureRaw) {
		if (sl == null || core == null) return "§c找不到岛屿";
		if (job != null) return "§e已有一座岛正在复原，等它结束再点";
		IslandStructureIndex.Info info = IslandStructureIndex.inspect(sl, structureRaw);
		if (!info.templateReady && info.structure == null) {
			return "§c不是能加载的自然结构蓝图（结构 id=" + nz(structureRaw) + "）。"
					+ " 需要 datapack 里有对应 NBT，例如 warshiparise:sea_pickle_harbor/sea_pickle_harbor";
		}
		List<Piece> pieces = new ArrayList<>();
		StructureStart start = info.structure == null ? null : findStart(sl, info.structure, core, range);
		if (start != null && start.isValid()) {
			collectPieces(sl, start, pieces);
		}
		if (pieces.isEmpty()) {
			Piece fallback = fallbackPiece(sl, info, core);
			if (fallback != null) pieces.add(fallback);
		}
		if (pieces.isEmpty()) {
			return "§c蓝图 NBT 加载失败（" + nz(info.templateId.isBlank() ? info.structureId : info.templateId) + "）";
		}
		job = new Job(sl, op == null ? null : op.getUUID(), core, info, pieces);
		String how = start != null && start.isValid() ? "世界结构件" : "港口对齐";
		return "§a开始复原 " + (info.natural ? "自然结构 " : "蓝图 ")
				+ (info.structureId.isBlank() ? nz(info.templateId) : info.structureId)
				+ "（" + how + "，" + pieces.size() + " 段）。少缺不卡，缺很多会分批稍卡。";
	}

	private static void collectPieces(ServerLevel sl, StructureStart start, List<Piece> out) {
		StructureTemplateManager mgr = sl.getStructureManager();
		for (StructurePiece piece : start.getPieces()) {
			if (!(piece instanceof PoolElementStructurePiece pool)) continue;
			StructureTemplate template = templateOf(pool.getElement(), mgr);
			if (template == null) continue;
			out.add(new Piece(template, pool.getPosition(), pool.getRotation(), Mirror.NONE));
		}
	}

	private static Piece fallbackPiece(ServerLevel sl, IslandStructureIndex.Info info, BlockPos core) {
		StructureTemplate template = IslandStructureIndex.loadTemplate(sl, info.templateId).orElse(null);
		if (template == null) return null;
		List<StructureBlockInfo> blocks = blocksOf(template, sl);
		StructureBlockInfo office = findOffice(blocks);
		Rotation rot = Rotation.NONE;
		BlockPos origin = core;
		if (office != null) {
			BlockState world = sl.getBlockState(core);
			if (facingOf(world) != null && facingOf(office.state()) != null) {
				rot = rotationBetween(facingOf(office.state()), facingOf(world));
			}
			StructurePlaceSettings settings = settings(rot, Mirror.NONE);
			BlockPos rotated = StructureTemplate.calculateRelativePosition(settings, office.pos());
			origin = core.subtract(rotated);
		}
		return new Piece(template, origin, rot, Mirror.NONE);
	}

	private static StructureStart findStart(ServerLevel sl, Structure structure, BlockPos core, int range) {
		try {
			StructureStart at = sl.structureManager().getStructureAt(core, structure);
			if (at != null && at.isValid()) return at;
		} catch (Throwable ignored) {}
		try {
			StructureStart at = sl.structureManager().getStructureWithPieceAt(core, structure);
			if (at != null && at.isValid()) return at;
		} catch (Throwable ignored) {}
		StructureStart best = null;
		int bestDist = Integer.MAX_VALUE;
		int cr = Math.min(20, Math.max(4, range / 16 + 2));
		int cx0 = core.getX() >> 4;
		int cz0 = core.getZ() >> 4;
		for (int dx = -cr; dx <= cr; dx++) {
			for (int dz = -cr; dz <= cr; dz++) {
				net.minecraft.world.level.chunk.LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(sl, cx0 + dx, cz0 + dz);
				if (chunk == null) continue;
				try {
					StructureStart ss = chunk.getStartForStructure(structure);
					if (ss == null || !ss.isValid()) continue;
					BoundingBox box = ss.getBoundingBox();
					if (box.minX() - 24 > core.getX() || core.getX() > box.maxX() + 24
							|| box.minZ() - 24 > core.getZ() || core.getZ() > box.maxZ() + 24) {
						continue;
					}
					int dist = Math.abs(dx) + Math.abs(dz);
					if (dist < bestDist) {
						bestDist = dist;
						best = ss;
					}
				} catch (Throwable ignored) {}
			}
		}
		return best;
	}

	private static StructureTemplate templateOf(StructurePoolElement element, StructureTemplateManager mgr) {
		if (element == null) return null;
		if (element instanceof SinglePoolElement single) {
			try {
				for (Method m : SinglePoolElement.class.getDeclaredMethods()) {
					if (m.getParameterCount() != 1) continue;
					if (!StructureTemplate.class.isAssignableFrom(m.getReturnType())) continue;
					if (!m.getParameterTypes()[0].isAssignableFrom(StructureTemplateManager.class)) continue;
					m.setAccessible(true);
					Object v = m.invoke(single, mgr);
					if (v instanceof StructureTemplate t) return t;
				}
			} catch (Throwable ignored) {}
			try {
				for (Field f : SinglePoolElement.class.getDeclaredFields()) {
					if (!Either.class.isAssignableFrom(f.getType())) continue;
					f.setAccessible(true);
					@SuppressWarnings("unchecked")
					Either<ResourceLocation, StructureTemplate> either =
							(Either<ResourceLocation, StructureTemplate>) f.get(single);
					if (either == null) continue;
					StructureTemplate right = either.right().orElse(null);
					if (right != null) return right;
					ResourceLocation loc = either.left().orElse(null);
					if (loc != null) return mgr.get(loc).orElse(null);
				}
			} catch (Throwable ignored) {}
		}
		return null;
	}

	static List<StructureBlockInfo> blocksOf(StructureTemplate template, ServerLevel sl) {
		List<StructureBlockInfo> pal = palettes(template);
		if (pal != null) return pal;
		CompoundTag nbt = template.save(new CompoundTag());
		ListTag palette = nbt.getList("palette", Tag.TAG_COMPOUND);
		ListTag blocks = nbt.getList("blocks", Tag.TAG_COMPOUND);
		HolderGetter<Block> lookup = sl.holderLookup(Registries.BLOCK);
		List<BlockState> states = new ArrayList<>(palette.size());
		for (int i = 0; i < palette.size(); i++) {
			states.add(NbtUtils.readBlockState(lookup, palette.getCompound(i)));
		}
		List<StructureBlockInfo> out = new ArrayList<>(blocks.size());
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompound(i);
			ListTag pos = b.getList("pos", Tag.TAG_INT);
			BlockPos p = new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
			int si = b.getInt("state");
			if (si < 0 || si >= states.size()) continue;
			CompoundTag be = b.contains("nbt") ? b.getCompound("nbt") : null;
			out.add(new StructureBlockInfo(p, states.get(si), be));
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private static List<StructureBlockInfo> palettes(StructureTemplate template) {
		try {
			Field f = null;
			for (String n : new String[] {"palettes", "f_74676_"}) {
				try {
					f = StructureTemplate.class.getDeclaredField(n);
					break;
				} catch (NoSuchFieldException ignored) {}
			}
			if (f == null) return null;
			f.setAccessible(true);
			List<?> list = (List<?>) f.get(template);
			if (list == null || list.isEmpty()) return null;
			Object pal0 = list.get(0);
			for (Method m : pal0.getClass().getMethods()) {
				if (m.getParameterCount() != 0) continue;
				if (!List.class.isAssignableFrom(m.getReturnType())) continue;
				if (!"blocks".equals(m.getName()) && !"m_74687_".equals(m.getName())) continue;
				Object blocks = m.invoke(pal0);
				if (blocks instanceof List<?> raw && !raw.isEmpty() && raw.get(0) instanceof StructureBlockInfo) {
					return (List<StructureBlockInfo>) blocks;
				}
			}
		} catch (Throwable ignored) {}
		return null;
	}

	private static StructureBlockInfo findOffice(List<StructureBlockInfo> blocks) {
		for (StructureBlockInfo info : blocks) {
			if (info == null || info.state() == null) continue;
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(info.state().getBlock());
			if (HARBOR_OFFICE.equals(id)) return info;
		}
		return null;
	}

	private static Direction facingOf(BlockState state) {
		if (state == null || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return null;
		return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
	}

	private static Rotation rotationBetween(Direction from, Direction to) {
		if (from == null || to == null) return Rotation.NONE;
		int delta = (to.get2DDataValue() - from.get2DDataValue()) & 3;
		return switch (delta) {
			case 1 -> Rotation.CLOCKWISE_90;
			case 2 -> Rotation.CLOCKWISE_180;
			case 3 -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	private static StructurePlaceSettings settings(Rotation rot, Mirror mirror) {
		return new StructurePlaceSettings()
				.setRotation(rot == null ? Rotation.NONE : rot)
				.setMirror(mirror == null ? Mirror.NONE : mirror)
				.setIgnoreEntities(true)
				.setKnownShape(true);
	}

	private static boolean skipTemplate(BlockState state) {
		if (state == null || state.isAir()) return true;
		Block b = state.getBlock();
		return b instanceof JigsawBlock || b == Blocks.STRUCTURE_BLOCK || b == Blocks.STRUCTURE_VOID
				|| b == Blocks.JIGSAW;
	}

	/** 服务端停止：丢弃进行中的复原，避免单人切档后把上一个世界的结构放进新世界。 */
	public static void clear() {
		job = null;
	}

	private static void fail(String msg) {
		Job j = job;
		job = null;
		if (j != null) j.tell(msg);
	}

	private static String nz(String s) {
		return s == null || s.isBlank() ? "?" : s;
	}

	private static final class Piece {
		final StructureTemplate template;
		final BlockPos origin;
		final Rotation rotation;
		final Mirror mirror;
		List<StructureBlockInfo> cached;

		Piece(StructureTemplate template, BlockPos origin, Rotation rotation, Mirror mirror) {
			this.template = template;
			this.origin = origin;
			this.rotation = rotation;
			this.mirror = mirror;
		}

		List<StructureBlockInfo> blocks(ServerLevel sl) {
			if (cached == null) cached = blocksOf(template, sl);
			return cached;
		}
	}

	private static final class Place {
		final BlockPos pos;
		final BlockState state;
		final CompoundTag nbt;

		Place(BlockPos pos, BlockState state, CompoundTag nbt) {
			this.pos = pos;
			this.state = state;
			this.nbt = nbt;
		}
	}

	private static final class Job {
		final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
		final UUID op;
		final BlockPos core;
		final IslandStructureIndex.Info info;
		final List<Piece> pieces;
		int pieceIdx;
		int blockIdx;
		boolean collecting = true;
		boolean announced;
		int inspected;
		int skipped;
		int placed;
		final Deque<Place> queue = new ArrayDeque<>();

		Job(ServerLevel sl, UUID op, BlockPos core, IslandStructureIndex.Info info, List<Piece> pieces) {
			this.dim = sl.dimension();
			this.op = op;
			this.core = core;
			this.info = info;
			this.pieces = pieces;
		}

		void tick(ServerLevel sl) {
			if (collecting) {
				inspect(sl, INSPECT_PER_TICK);
				if (collecting) return;
				if (!announced) {
					announced = true;
					if (queue.isEmpty()) {
						tell("§a蓝图已与世界一致，无需复原（扫了 " + inspected + " 格）");
						job = null;
						return;
					}
					tell("§a需复原 " + queue.size() + " 格（已扫 " + inspected + "，跳过 " + skipped
							+ "）。分批放置中。");
				}
			}
			int budget = queue.size() > 8000 ? PLACE_MANY : queue.size() > 2500 ? PLACE_MID : PLACE_FEW;
			int n = 0;
			while (n < budget && !queue.isEmpty()) {
				Place p = queue.pollFirst();
				if (p == null) break;
				if (!placeOne(sl, p)) skipped++;
				else placed++;
				n++;
			}
			if (queue.isEmpty()) {
				tell("§a蓝图复原完成：写入 " + placed + " 格，跳过 " + skipped
						+ "（已一致 / 船体 / 空气）");
				job = null;
			}
		}

		private void inspect(ServerLevel sl, int budget) {
			int used = 0;
			while (used < budget && pieceIdx < pieces.size()) {
				Piece piece = pieces.get(pieceIdx);
				List<StructureBlockInfo> blocks = piece.blocks(sl);
				StructurePlaceSettings settings = settings(piece.rotation, piece.mirror);
				while (used < budget && blockIdx < blocks.size()) {
					StructureBlockInfo block = blocks.get(blockIdx++);
					used++;
					inspected++;
					if (block == null || skipTemplate(block.state())) {
						skipped++;
						continue;
					}
					BlockState wanted = block.state().mirror(piece.mirror).rotate(piece.rotation);
					BlockPos wp = StructureTemplate.calculateRelativePosition(settings, block.pos()).offset(piece.origin);
					if (!sl.isInWorldBounds(wp)) {
						skipped++;
						continue;
					}
					if (!com.yourname.radaraddon.world.LoadedBlocks.chunkLoaded(sl, wp.getX() >> 4, wp.getZ() >> 4)) {
						sl.getChunk(wp.getX() >> 4, wp.getZ() >> 4);
					}
					try {
						if (VS2ReflectionHelper.getShipManagingPos(sl, wp) != null) {
							skipped++;
							continue;
						}
					} catch (Throwable ignored) {}
					BlockState world = sl.getBlockState(wp);
					if (world.getBlock() == wanted.getBlock() && world.equals(wanted)) {
						skipped++;
						continue;
					}
					CompoundTag nbt = block.nbt() == null ? null : block.nbt().copy();
					queue.addLast(new Place(wp.immutable(), wanted, nbt));
				}
				if (blockIdx >= blocks.size()) {
					pieceIdx++;
					blockIdx = 0;
				}
			}
			if (pieceIdx >= pieces.size()) collecting = false;
		}

		private static boolean placeOne(ServerLevel sl, Place p) {
			try {
				if (VS2ReflectionHelper.getShipManagingPos(sl, p.pos) != null) return false;
			} catch (Throwable ignored) {}
			if (!com.yourname.radaraddon.world.LoadedBlocks.chunkLoaded(sl, p.pos.getX() >> 4, p.pos.getZ() >> 4)) {
				sl.getChunk(p.pos.getX() >> 4, p.pos.getZ() >> 4);
			}
			boolean ok = sl.setBlock(p.pos, p.state, FLAGS);
			if (p.nbt != null && !p.nbt.isEmpty()) {
				BlockEntity be = sl.getBlockEntity(p.pos);
				if (be != null) {
					CompoundTag tag = p.nbt.copy();
					tag.putInt("x", p.pos.getX());
					tag.putInt("y", p.pos.getY());
					tag.putInt("z", p.pos.getZ());
					try {
						be.load(tag);
						be.setChanged();
					} catch (Throwable ignored) {}
				}
			}
			return ok;
		}

		void tell(String msg) {
			if (op == null || msg == null) return;
			try {
				var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
				if (server == null) return;
				ServerPlayer p = server.getPlayerList().getPlayer(op);
				if (p != null) p.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), false);
			} catch (Throwable ignored) {}
		}
	}
}
