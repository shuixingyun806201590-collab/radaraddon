package com.yourname.radaraddon.wreck;

import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ops.ServerOpsSavedData;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.valkyrienskies.core.api.ships.ServerShip;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** AI 船击沉后的海底残骸。 */
public final class AiWreckOps {

	private static final Logger LOG = LoggerFactory.getLogger("radaraddon/wreck");
	private static boolean lootWarned;

	public static final int MAX_BLOCKS = 16000;
	public static final int MAX_ACTIVE = 6;
	public static final int MAX_SITES = 16;
	public static final int PLACE_PER_TICK = 256;
	public static final int SWEEP_PER_TICK = 512;
	/** Cells looked at per tick, loaded or not: unloaded cells used to cost a full list scan every tick. */
	public static final int SWEEP_SCAN_PER_TICK = 2048;
	/** Rotating site cursor so a big unloaded site does not starve the others. */
	private static int sweepCursor = Integer.MAX_VALUE;
	/** Rotating cell cursor inside a site, so a run of unloaded cells cannot hide the loaded ones. */
	private static int cellCursor = Integer.MAX_VALUE;
	public static final long LIFE_TICKS = 144000L;
	private static final long RECENT_TICKS = 400L;
	private static final long WORLD_LIMIT = 10_000_000L;
	private static final int SCAN_CELLS = 8_000_000;

	private static final Long2LongOpenHashMap RECENT = new Long2LongOpenHashMap();
	private static final ArrayDeque<AiWreckJob> JOBS = new ArrayDeque<>();
	private static final String[] CRATE_PATHS = {"caisson", "gearbox", "gearbox_2", "weaponbox"};

	private AiWreckOps() {}

	public static boolean enabled(MinecraftServer server) {
		if (server == null) return false;
		return ServerOpsSavedData.get(server).aiWreckEnabled;
	}

	public static String toggle(MinecraftServer server) {
		ServerOpsSavedData data = ServerOpsSavedData.get(server);
		data.aiWreckEnabled = !data.aiWreckEnabled;
		data.setDirty();
		return data.aiWreckEnabled ? "§aAI残骸：开" : "§eAI残骸：关（已在海底的仍会按时清掉）";
	}

	public static void capture(Object ship, ServerLevel level) {
        if(com.yourname.radaraddon.campaign.CampaignBodies.member(level,com.yourname.radaraddon.vs2.VsPhysics.shipId(ship)))return;
		try {
			captureInner(ship, level);
		} catch (Throwable ignored) {}
	}

	public static void tick(MinecraftServer server) {
		if (server == null) return;
		try {
			flushLight(server);
			placeSome(server);
			sweepSome(server);
			flushFlood();
			keepLamps(server);
			AiWreckFish.tick(server);
		} catch (Throwable ignored) {}
	}

	/** 大于 0 时正在处理加载回调。回调里再加载别的区块会套回来，服务端卡死。 */
	private static int loadDepth;
	/** 这一拍拆掉的柱，拍尾再把水下空气补成水。加载回调里不走这里。 */
	private static final LongOpenHashSet FLOOD_COLS = new LongOpenHashSet();
	private static ServerLevel floodLevel;
	/** 加载回调里改过的格子，下一拍再补光。当时调光照会去等邻块。 */
	private static final LongArrayList LIGHT_AT = new LongArrayList();
	private static final ArrayList<String> LIGHT_DIM = new ArrayList<>();
	private static int lightHead;

	public static void onChunkLoad(ServerLevel level, LevelChunk chunk) {
		if (level == null || chunk == null || loadDepth > 0) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		loadDepth++;
		try {
			long now = level.getServer().overworld().getGameTime();
			String dim = dimKey(level);
			AiWreckSavedData data = AiWreckSavedData.get(level.getServer());
			int cx = chunk.getPos().x;
			int cz = chunk.getPos().z;
			boolean dirty = false;
			for (int s = data.sites.size() - 1; s >= 0; s--) {
				AiWreckSite site = data.sites.get(s);
				if (!dim.equals(site.dim) || now < site.expireGameTime) continue;
				if (site.mayTouchChunk(cx, cz) && clearChunk(chunk, site, cx, cz, SWEEP_PER_TICK)) dirty = true;
				if (site.pos.isEmpty() && !site.placing) {
					data.sites.remove(s);
					dirty = true;
				}
			}
			if (dirty) data.setDirty();
		} catch (Throwable ignored) {
		} finally {
			loadDepth--;
		}
	}

	public static void onBreak(BlockEvent.BreakEvent event) {
		if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) return;
		BlockState state = event.getState();
		if (state == null) return;
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
		if (id != null && "taov_core".equals(id.getNamespace())
				&& ("counterweight".equals(id.getPath()) || "flammable_critical_area".equals(id.getPath()))) {
			convertCheque(event, state);
			return;
		}
		if (isCrateId(id) && event.getLevel() instanceof ServerLevel sl && openCrate(sl, event.getPos(), true, event.getPlayer())) {
			event.setCanceled(true);
		}
	}

	public static void onUse(PlayerInteractEvent.RightClickBlock event) {
		if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) return;
		if (!(event.getLevel() instanceof ServerLevel sl)) return;
		if (event.getPos() == null) return;
		if (!isCrateId(ForgeRegistries.BLOCKS.getKey(sl.getBlockState(event.getPos()).getBlock()))) return;
		if (openCrate(sl, event.getPos(), true, event.getEntity())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.CONSUME);
		}
	}

	private static void captureInner(Object ship, ServerLevel level) {
		if (ship == null || level == null || level.isClientSide()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		MinecraftServer server = level.getServer();
		if (server == null || !enabled(server)) return;
		if (!isAiShip(ship)) return;
		long shipId = VS2ReflectionHelper.getShipId(ship);
		long now = server.overworld().getGameTime();
		if (shipId != 0L && RECENT.containsKey(shipId) && now - RECENT.get(shipId) < RECENT_TICKS) return;
		Vec3 world = VS2ReflectionHelper.getShipPos(ship);
		if (world == null || !Double.isFinite(world.x) || Math.abs(world.x) >= WORLD_LIMIT
				|| Math.abs(world.z) >= WORLD_LIMIT) {
			return;
		}
		if (!inWater(level, ship, world)) return;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) return;
		int minX = (int) Math.floor(yard.minX);
		int minY = (int) Math.floor(yard.minY);
		int minZ = (int) Math.floor(yard.minZ);
		int maxX = (int) Math.ceil(yard.maxX);
		int maxY = (int) Math.ceil(yard.maxY);
		int maxZ = (int) Math.ceil(yard.maxZ);
		long volume = (long) (maxX - minX) * (long) (maxY - minY) * (long) (maxZ - minZ);
		if (volume <= 0L || volume > SCAN_CELLS) return;
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yardLevel == null || !VS2ReflectionHelper.isLiveMinecraftLevel(yardLevel)) return;

		IntArrayList sx = new IntArrayList();
		IntArrayList sy = new IntArrayList();
		IntArrayList sz = new IntArrayList();
		IntArrayList sid = new IntArrayList();
		double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
		if (Double.isNaN(yaw)) yaw = 0.0;
		int quarter = Math.floorMod((int) Math.round(yaw / (Math.PI / 2.0)), 4);
		scanSolids(yardLevel, minX, minY, minZ, maxX, maxY, maxZ, quarter, sx, sy, sz, sid);
		if (sx.isEmpty()) return;

		int keel = sy.getInt(0);
		double sumX = 0;
		double sumZ = 0;
		for (int i = 0; i < sy.size(); i++) {
			int y = sy.getInt(i);
			if (y < keel) keel = y;
			sumX += sx.getInt(i);
			sumZ += sz.getInt(i);
		}
		double cx = sumX / sx.size() + 0.5;
		double cz = sumZ / sz.size() + 0.5;
		double cos = Math.cos(yaw);
		double sin = Math.sin(yaw);
		AiWreckLayout layout = AiWreckLayout.assemble(level, world, keel, cx, cz, cos, sin, sx, sy, sz, sid,
				crateBlocks(), level.getRandom());
		if (layout == null) return;
		if (shipId != 0L) RECENT.put(shipId, now);

		makeRoom(server, now);
		RandomSource random = level.getRandom();
		int admiral = random.nextFloat() < 0.30f ? 1 : 0;
		int slate = slateCount(random);
		AiWreckSavedData data = AiWreckSavedData.get(server);
		AiWreckSite site = data.begin(dimKey(level), now + LIFE_TICKS, admiral, slate);
		JOBS.add(new AiWreckJob(level, site, layout.x, layout.y, layout.z, layout.stateId, layout.kind, layout.inside));
	}

	private static void scanSolids(ServerLevel yardLevel, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
			int quarter, IntArrayList sx, IntArrayList sy, IntArrayList sz, IntArrayList sid) {
		int c0 = minX >> 4;
		int c1 = (maxX - 1) >> 4;
		int d0 = minZ >> 4;
		int d1 = (maxZ - 1) >> 4;
		for (int cx = c0; cx <= c1 && sx.size() < MAX_BLOCKS; cx++) {
			for (int cz = d0; cz <= d1 && sx.size() < MAX_BLOCKS; cz++) {
				LevelChunk chunk = yardLevel.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				int minSec = chunk.getMinSection();
				int maxSec = chunk.getMaxSection();
				for (int secY = minSec; secY < maxSec && sx.size() < MAX_BLOCKS; secY++) {
					LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(secY));
					if (section == null || section.hasOnlyAir()) continue;
					int y0 = secY << 4;
					for (int ly = 0; ly < 16 && sx.size() < MAX_BLOCKS; ly++) {
						int y = y0 + ly;
						if (y < minY || y >= maxY) continue;
						for (int lx = 0; lx < 16 && sx.size() < MAX_BLOCKS; lx++) {
							int x = (cx << 4) + lx;
							if (x < minX || x >= maxX) continue;
							for (int lz = 0; lz < 16; lz++) {
								if (sx.size() >= MAX_BLOCKS) break;
								int z = (cz << 4) + lz;
								if (z < minZ || z >= maxZ) continue;
								BlockState state = section.getBlockState(lx, ly, lz);
								if (!keep(state)) continue;
								state = AiWreckLayout.dryState(rotateFacing(state, quarter));
								int id = Block.BLOCK_STATE_REGISTRY.getId(state);
								if (id < 0) continue;
								sx.add(x);
								sy.add(y);
								sz.add(z);
								sid.add(id);
							}
						}
					}
				}
			}
		}
	}

	private static boolean keep(BlockState state) {
		if (state == null || state.isAir()) return false;
		FluidState fluid = state.getFluidState();
		if (fluid != null && !fluid.isEmpty()) return false;
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
		if (id != null && "taov_core".equals(id.getNamespace())) {
			String path = id.getPath();
			if ("counterweight".equals(path) || "flammable_critical_area".equals(path)) return true;
			if ("anti_boarding_block".equals(path) || path.startsWith("ai_")) return false;
		}
		return !state.hasBlockEntity();
	}

	private static BlockState rotateFacing(BlockState state, int quarter) {
		if (quarter == 0 || state == null) return state;
		for (Property<?> prop : state.getProperties()) {
			if (!(prop instanceof DirectionProperty dir)) continue;
			if (prop != BlockStateProperties.FACING && prop != BlockStateProperties.HORIZONTAL_FACING
					&& !"facing".equals(prop.getName())) {
				continue;
			}
			net.minecraft.core.Direction face = state.getValue(dir);
			if (!face.getAxis().isHorizontal()) continue;
			net.minecraft.core.Direction turned = face;
			for (int i = 0; i < quarter; i++) turned = turned.getClockWise();
			if (dir.getPossibleValues().contains(turned)) {
				state = state.setValue(dir, turned);
			}
		}
		return state;
	}

	private static int slateCount(RandomSource random) {
		int roll = random.nextInt(100);
		if (roll < 15) return 0;
		if (roll < 50) return 1;
		if (roll < 80) return 2;
		if (roll < 95) return 3;
		return 4;
	}

	private static boolean isCrateId(ResourceLocation id) {
		if (id == null) return false;
		String ns = id.getNamespace();
		if (!"radaraddon".equals(ns) && !"mianbaos_modernwarfare".equals(ns)) return false;
		String path = id.getPath();
		return "caisson".equals(path) || "gearbox".equals(path) || "gearbox_2".equals(path) || "weaponbox".equals(path);
	}

	private static List<Block> crateBlocks() {
		List<Block> list = new ArrayList<>(4);
		for (String path : CRATE_PATHS) {
			Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon", path));
			if (block != null && block != Blocks.AIR) list.add(block);
		}
		return list;
	}

	private static void makeRoom(MinecraftServer server, long now) {
		AiWreckSavedData data = AiWreckSavedData.get(server);
		int active = 0;
		for (AiWreckSite site : data.sites) {
			if (site.expireGameTime > now) active++;
		}
		while (active >= MAX_ACTIVE) {
			AiWreckSite oldest = null;
			for (AiWreckSite site : data.sites) {
				if (site.expireGameTime <= now) continue;
				if (oldest == null || site.expireGameTime < oldest.expireGameTime) oldest = site;
			}
			if (oldest == null) break;
			oldest.expireGameTime = now;
			active--;
			data.setDirty();
		}
		while (data.sites.size() > MAX_SITES) {
			int drop = -1;
			for (int i = 0; i < data.sites.size(); i++) {
				if (!data.sites.get(i).placing) {
					drop = i;
					break;
				}
			}
			if (drop < 0) break;
			data.sites.remove(drop);
			data.setDirty();
		}
	}

	private static void placeSome(MinecraftServer server) {
		int budget = PLACE_PER_TICK;
		AiWreckSavedData data = null;
		while (budget > 0 && !JOBS.isEmpty()) {
			AiWreckJob job = JOBS.peek();
			if (job.level == null || job.level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(job.level)) {
				finishJob(JOBS.poll());
				continue;
			}
			if (data == null) data = AiWreckSavedData.get(server);
			while (budget > 0 && !job.done()) {
				int i = job.cursor++;
				budget--;
				byte kind = job.kind[i];
				if (kind == 0) continue;
				BlockPos pos = new BlockPos(job.x[i], job.y[i], job.z[i]);
				if (!job.level.isLoaded(pos)) continue;
				BlockState cur = job.level.getBlockState(pos);
				if (cur.getBlock() == Blocks.BEDROCK || !canPlace(kind, cur)) continue;
				BlockState raw = Block.stateById(job.stateId[i]);
				if (raw == null) continue;
				BlockState place = kind == AiWreckLayout.LANTERN ? raw : AiWreckLayout.dryState(raw);
				if (place.isAir() && kind != AiWreckLayout.DRY && kind != AiWreckLayout.PLANT
						&& kind != AiWreckLayout.DREDGE) continue;
				job.level.setBlock(pos, place, 2);
				boolean crate = kind == AiWreckLayout.CRATE;
				job.site.add(pos.asLong(), Block.BLOCK_STATE_REGISTRY.getId(place), crate,
						crate && job.inside[i], AiWreckLayout.priorOf(kind, cur));
				if (kind == AiWreckLayout.LAMP) job.site.lamps.add(pos.asLong());
			}
			if (job.done()) finishJob(JOBS.poll());
			if (data != null) data.setDirty();
		}
	}

	private static void finishJob(AiWreckJob job) {
		if (job == null) return;
		job.site.placing = false;
	}

	private static void sweepSome(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		AiWreckSavedData data = AiWreckSavedData.get(server);
		int budget = SWEEP_PER_TICK;
		int scans = SWEEP_SCAN_PER_TICK;
		boolean dirty = false;
		int n = data.sites.size();
		if (n == 0) return;
		int start = Math.floorMod(sweepCursor, n);
		for (int k = 0; k < n && budget > 0 && scans > 0; k++) {
			int s = Math.floorMod(start - k, n);
			if (s >= data.sites.size()) continue;
			sweepCursor = s - 1;
			AiWreckSite site = data.sites.get(s);
			if (site.pos.isEmpty() && !site.placing) {
				data.sites.remove(s);
				dirty = true;
				continue;
			}
			if (now < site.expireGameTime) continue;
			ServerLevel level = levelOf(server, site.dim);
			if (level == null) continue;
			if (VS2ReflectionHelper.isLiveMinecraftLevel(level)) AiWreckFish.dismiss(level, site);
			int size = site.pos.size();
			int off = size == 0 ? 0 : Math.floorMod(cellCursor, size);
			for (int j = 0; j < size && budget > 0; j++) {
				if (--scans <= 0) break;
				int i = Math.floorMod(off - j, size);
				if (i >= site.pos.size()) continue;
				cellCursor = i - 1;
				long packed = site.pos.getLong(i);
				BlockPos pos = BlockPos.of(packed);
				if (!level.isLoaded(pos)) continue;
				budget--;
				eraseCell(level, site, i);
				dirty = true;
			}
			if (site.pos.isEmpty() && !site.placing) {
				data.sites.remove(s);
				dirty = true;
			}
		}
		if (dirty) data.setDirty();
	}

	/** 只用这次加载到的区块。禁止 Level.getBlockState，那会在加载回调里同步等下一个区块。 */
	private static boolean clearChunk(LevelChunk chunk, AiWreckSite site, int cx, int cz, int budget) {
		boolean dirty = false;
		LongOpenHashSet cols = null;
		for (int i = site.pos.size() - 1; i >= 0 && budget > 0; i--) {
			long packed = site.pos.getLong(i);
			int x = BlockPos.getX(packed);
			int z = BlockPos.getZ(packed);
			if ((x >> 4) != cx || (z >> 4) != cz) continue;
			budget--;
			if (!eraseLoaded(chunk, site, i)) continue;
			dirty = true;
			if (cols == null) cols = new LongOpenHashSet();
			cols.add(AiWreckClear.columnKey(x, z));
		}
		if (cols != null) AiWreckClear.floodLoaded(chunk, cols);
		return dirty;
	}

	private static boolean openCrate(ServerLevel level, BlockPos pos, boolean drop, net.minecraft.world.entity.player.Player player) {
		if (pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		AiWreckSavedData data = AiWreckSavedData.get(level.getServer());
		String dim = dimKey(level);
		long packed = pos.asLong();
		for (AiWreckSite site : data.sites) {
			if (!dim.equals(site.dim)) continue;
			int at = site.index.get(packed);
			boolean tagged = site.crates.contains(packed);
			if (at < 0) {
				if (tagged) {
					site.crates.remove(packed);
					data.setDirty();
				}
				continue;
			}
			if (!tagged && !savedCrate(site, at)) continue;
			boolean inside = site.inside.contains(packed);
			if (drop && !dropLoot(level, pos, site, inside, player)) return false;
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			site.removeAt(at);
			data.setDirty();
			return true;
		}
		return false;
	}

	/** 沉船时船上的武器箱会跟船壳一起抄下来，没进 crates 名单，但记下的方块仍是箱子。 */
	private static boolean savedCrate(AiWreckSite site, int at) {
		if (site == null || at < 0 || at >= site.state.size()) return false;
		BlockState saved = Block.stateById(site.state.getInt(at));
		if (saved == null) return false;
		return isCrateId(ForgeRegistries.BLOCKS.getKey(saved.getBlock()));
	}

	private static boolean dropLoot(ServerLevel level, BlockPos pos, AiWreckSite site, boolean inside, net.minecraft.world.entity.player.Player player) {
		try {
			AiWreckLoot.drop(level, pos, site, inside, player);
			return true;
		} catch (Throwable t) {
			if (!lootWarned) {
				lootWarned = true;
				LOG.warn("[radaraddon] wreck crate loot skipped", t);
			}
			return false;
		}
	}

	private static void convertCheque(BlockEvent.BreakEvent event, BlockState state) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		BlockPos pos = event.getPos();
		Player player = event.getPlayer();
		int count = 0;
		if (player != null) {
			List<ItemStack> drops = Block.getDrops(state, level, pos, null, player, player.getMainHandItem());
			for (ItemStack stack : drops) {
				if (stack != null) count += stack.getCount();
			}
		}
		if (count < 1) count = 1;
		event.setCanceled(true);
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		net.minecraft.world.item.Item cheque = ForgeRegistries.ITEMS.getValue(
				new ResourceLocation("taov_core", "emerald_cheque"));
		if (cheque == null || cheque == net.minecraft.world.item.Items.AIR) {
			forget(level, pos);
			return;
		}
		BlockPos dropAt = pos;
		if (player != null) {
			double dx = player.getX() - pos.getX();
			double dy = player.getY() - pos.getY();
			double dz = player.getZ() - pos.getZ();
			if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) dropAt = player.blockPosition();
		}
		while (count > 0) {
			int n = Math.min(64, count);
			Block.popResource(level, dropAt, new ItemStack(cheque, n));
			count -= n;
		}
		com.yourname.radaraddon.deadlystrike.DsFigurineLuckyAura.coreBonus(level, dropAt, player);
		forget(level, pos);
	}

	private static void forget(ServerLevel level, BlockPos pos) {
		AiWreckSavedData data = AiWreckSavedData.get(level.getServer());
		String dim = dimKey(level);
		long packed = pos.asLong();
		boolean dirty = false;
		for (AiWreckSite site : data.sites) {
			if (!dim.equals(site.dim)) continue;
			int at = site.index.get(packed);
			if (at < 0) continue;
			site.removeAt(at);
			dirty = true;
		}
		if (dirty) data.setDirty();
	}

	private static boolean isAiShip(Object ship) {
		try {
			if (!(ship instanceof ServerShip ss)) return false;
			Object board = AIBlockNetwork.getOrCreate(ss).getAttachedData().get(TaovAISpawningUtils.AI_INFO);
			if (!(board instanceof AIVehicleBlackboard bb) || bb.type == null) return false;
			String type = bb.type;
			int colon = type.indexOf(':');
			String path = colon >= 0 ? type.substring(colon + 1) : type;
			return "ship".equals(path);
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean inWater(ServerLevel level, Object ship, Vec3 world) {
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		int y = box == null ? (int) Math.floor(world.y) : (int) Math.floor(box.minY);
		int x = (int) Math.floor(world.x);
		int z = (int) Math.floor(world.z);
		if (wet(level, x, y, z) || wet(level, x, y - 1, z) || wet(level, x, y + 1, z)) return true;
		if (box == null) return false;
		int x0 = (int) Math.floor(box.minX);
		int x1 = (int) Math.floor(box.maxX);
		int z0 = (int) Math.floor(box.minZ);
		int z1 = (int) Math.floor(box.maxZ);
		return wet(level, x0, y, z0) || wet(level, x1, y, z1) || wet(level, x0, y, z1) || wet(level, x1, y, z0);
	}

	private static boolean wet(ServerLevel level, int x, int y, int z) {
		BlockPos pos = new BlockPos(x, y, z);
		if (!level.isLoaded(pos)) return false;
		return level.getFluidState(pos).is(FluidTags.WATER);
	}

	private static void keepLamps(MinecraftServer server) {
		AiWreckSavedData data = AiWreckSavedData.get(server);
		for (int s = 0; s < data.sites.size(); s++) {
			AiWreckSite site = data.sites.get(s);
			if (site.lamps.isEmpty()) continue;
			ServerLevel level = levelOf(server, site.dim);
			if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
			LongIterator lights = site.lamps.iterator();
			while (lights.hasNext()) {
				long packed = lights.nextLong();
				BlockPos pos = BlockPos.of(packed);
				if (!level.isLoaded(pos)) continue;
				BlockState cur = level.getBlockState(pos);
				if (cur.getBlock() != Blocks.REDSTONE_LAMP) continue;
				if (Boolean.TRUE.equals(cur.getValue(BlockStateProperties.LIT))) continue;
				level.setBlock(pos, cur.setValue(BlockStateProperties.LIT, Boolean.TRUE), 2);
			}
		}
	}

	private static boolean canPlace(byte kind, BlockState cur) {
		if (cur == null) return false;
		return switch (kind) {
			case AiWreckLayout.PLANT -> AiWreckLayout.isPlant(cur);
			case AiWreckLayout.HULL -> AiWreckLayout.canHostHull(cur);
			case AiWreckLayout.FILL -> cur.isAir() || !cur.getFluidState().isEmpty() || AiWreckLayout.isPlant(cur);
			case AiWreckLayout.DRY -> cur.getFluidState().is(FluidTags.WATER);
			case AiWreckLayout.PLUG, AiWreckLayout.CRATE -> !AiWreckLayout.isHardSolid(cur);
			case AiWreckLayout.DREDGE -> AiWreckLayout.isSoftSolid(cur) || AiWreckLayout.isBuriedStone(cur);
			case AiWreckLayout.MAGMA -> AiWreckLayout.isSoftSolid(cur);
			case AiWreckLayout.LANTERN -> cur.isAir() || cur.getBlock() == Blocks.WATER;
			case AiWreckLayout.LAMP -> cur.isAir() || AiWreckLayout.isSoftSolid(cur) || AiWreckLayout.isBuriedStone(cur);
			default -> false;
		};
	}

	private static boolean eraseCell(ServerLevel level, AiWreckSite site, int i) {
		long packed = site.pos.getLong(i);
		BlockPos pos = BlockPos.of(packed);
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) return false;
		if (!writeBack(level, chunk, site, i, pos)) return false;
		site.removeAt(i);
		noteFlood(level, pos);
		return true;
	}

	private static boolean eraseLoaded(LevelChunk chunk, AiWreckSite site, int i) {
		long packed = site.pos.getLong(i);
		BlockPos pos = BlockPos.of(packed);
		Level level = chunk.getLevel();
		if (!(level instanceof ServerLevel sl)) return false;
		if (!writeBack(sl, chunk, site, i, pos)) return false;
		site.removeAt(i);
		return true;
	}

	/**
	 * 对不上的船壳、配重、铆板和武器箱也拆掉。已经变回沙子或石头的格子只忘掉，不再挖地。
	 * 先改区块再 setBlock 时，服务端状态已经一样，客户端收不到更新，看起来像指令没清掉。
	 */
	private static boolean writeBack(ServerLevel level, LevelChunk chunk, AiWreckSite site, int i, BlockPos pos) {
		int expect = site.state.getInt(i);
		BlockState cur = chunk.getBlockState(pos);
		int back = i < site.prior.size() ? site.prior.getInt(i) : 0;
		BlockState want = Block.stateById(expect);
		boolean flooded = back != 0 && want != null && want.isAir()
				&& cur.getFluidState().is(FluidTags.WATER);
		boolean shipHere = sameBlock(cur, expect) || flooded;
		if (!shipHere && terrain(cur)) {
			if (loadDepth == 0) {
				try {
					level.getChunkSource().blockChanged(pos);
				} catch (Throwable ignored) {}
			}
			return true;
		}
		BlockState next = finishState(chunk, pos, restored(site, i));
		try {
			if (loadDepth > 0) return paintLoaded(chunk, pos, next);
			if (cur.equals(next)) {
				level.getChunkSource().blockChanged(pos);
				return true;
			}
			level.setBlock(pos, next, Block.UPDATE_CLIENTS);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean terrain(BlockState cur) {
		if (cur == null || cur.isAir()) return true;
		if (cur.getBlock() == Blocks.BEDROCK) return true;
		if (cur.getFluidState().is(FluidTags.WATER)) return true;
		return AiWreckLayout.isPlant(cur) || AiWreckLayout.isSoftSolid(cur) || AiWreckLayout.isBuriedStone(cur);
	}

	private static BlockState finishState(LevelChunk chunk, BlockPos pos, BlockState next) {
		if (next == null || next.isAir()) {
			if (AiWreckClear.submerged(chunk, pos)) return Blocks.WATER.defaultBlockState();
			return Blocks.AIR.defaultBlockState();
		}
		return next;
	}

	private static void noteFlood(ServerLevel level, BlockPos pos) {
		if (loadDepth > 0 || level == null || pos == null) return;
		if (floodLevel != null && floodLevel != level) flushFlood();
		floodLevel = level;
		FLOOD_COLS.add(AiWreckClear.columnKey(pos.getX(), pos.getZ()));
	}

	private static int flushFlood() {
		if (floodLevel == null || FLOOD_COLS.isEmpty()) {
			FLOOD_COLS.clear();
			floodLevel = null;
			return 0;
		}
		ServerLevel level = floodLevel;
		LongOpenHashSet cols = new LongOpenHashSet(FLOOD_COLS);
		FLOOD_COLS.clear();
		floodLevel = null;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
		return AiWreckClear.floodColumns(level, cols);
	}

	/**
	 * 只改这次已经拿到的区块。{@code setBlockState} 会走液体 {@code onPlace}，
	 * {@code getFluidState} 再同步等邻块，主线程卡在加载回调里。
	 */
	static boolean paintLoaded(LevelChunk chunk, BlockPos pos, BlockState state) {
		if (chunk == null || pos == null || state == null) return false;
		Level level = chunk.getLevel();
		if (level != null && level.isOutsideBuildHeight(pos)) return false;
		int y = pos.getY();
		LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
		if (section == null) return false;
		int lx = pos.getX() & 15;
		int ly = y & 15;
		int lz = pos.getZ() & 15;
		BlockState old = section.setBlockState(lx, ly, lz, state);
		if (old == state) return true;
		if (chunk.getBlockEntities().containsKey(pos)) chunk.removeBlockEntity(pos);
		touchHeight(chunk, Heightmap.Types.MOTION_BLOCKING, lx, y, lz, state);
		touchHeight(chunk, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, y, lz, state);
		touchHeight(chunk, Heightmap.Types.OCEAN_FLOOR, lx, y, lz, state);
		touchHeight(chunk, Heightmap.Types.WORLD_SURFACE, lx, y, lz, state);
		chunk.setUnsaved(true);
		if (level instanceof ServerLevel sl) queueLight(sl, pos);
		return true;
	}

	private static void touchHeight(LevelChunk chunk, Heightmap.Types type, int lx, int y, int lz, BlockState state) {
		if (!chunk.hasPrimedHeightmap(type)) return;
		chunk.getOrCreateHeightmapUnprimed(type).update(lx, y, lz, state);
	}

	private static void queueLight(ServerLevel level, BlockPos pos) {
		if (LIGHT_AT.size() - lightHead > 20000) return;
		LIGHT_AT.add(pos.asLong());
		LIGHT_DIM.add(dimKey(level));
	}

	private static void flushLight(MinecraftServer server) {
		int budget = 128;
		int n = LIGHT_AT.size();
		while (budget > 0 && lightHead < n) {
			long packed = LIGHT_AT.getLong(lightHead);
			String dim = LIGHT_DIM.get(lightHead);
			lightHead++;
			budget--;
			ServerLevel level = levelOf(server, dim);
			if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
			BlockPos pos = BlockPos.of(packed);
			if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) continue;
			try {
				level.getChunkSource().getLightEngine().checkBlock(pos);
			} catch (Throwable ignored) {}
		}
		if (lightHead >= LIGHT_AT.size()) {
			LIGHT_AT.clear();
			LIGHT_DIM.clear();
			lightHead = 0;
		} else if (lightHead > 2048) {
			LIGHT_AT.removeElements(0, lightHead);
			LIGHT_DIM.subList(0, lightHead).clear();
			lightHead = 0;
		}
	}

	private static BlockState restored(AiWreckSite site, int i) {
		int back = i < site.prior.size() ? site.prior.getInt(i) : 0;
		BlockState next = back == 0 ? Blocks.AIR.defaultBlockState() : Block.stateById(back);
		return next == null ? Blocks.AIR.defaultBlockState() : next;
	}

	/** 栏杆、墙、栈桥连上邻居后状态号会变，按方块种类认。 */
	private static boolean sameBlock(BlockState cur, int expect) {
		if (cur == null) return false;
		if (Block.BLOCK_STATE_REGISTRY.getId(cur) == expect) return true;
		BlockState want = Block.stateById(expect);
		if (want == null) return false;
		if (want.isAir()) return cur.isAir();
		if (want.getBlock() == Blocks.WATER) {
			return cur.isAir() || cur.getFluidState().is(FluidTags.WATER);
		}
		return cur.getBlock() == want.getBlock();
	}

	/** 马上拆掉已加载区块里的残骸。没加载的格子记成到期，玩家再走进去时拆。 */
	public static String clearNow(MinecraftServer server, ServerLevel focusLevel, BlockPos focus) {
		if (server == null) return "没有服务器";
		while (!JOBS.isEmpty()) finishJob(JOBS.poll());
		AiWreckSavedData data = AiWreckSavedData.get(server);
		LongOpenHashSet cols = new LongOpenHashSet();
		int removed = 0;
		for (int pass = 0; pass < 8; pass++) {
			int before = removed;
			for (int s = data.sites.size() - 1; s >= 0; s--) {
				AiWreckSite site = data.sites.get(s);
				site.placing = false;
				site.expireGameTime = 0L;
				ServerLevel level = levelOf(server, site.dim);
				if (level != null && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
					AiWreckFish.dismiss(level, site);
					for (int i = site.pos.size() - 1; i >= 0; i--) {
						long packed = site.pos.getLong(i);
						BlockPos pos = BlockPos.of(packed);
						if (!level.isLoaded(pos)) continue;
						if (eraseCell(level, site, i)) {
							removed++;
							if (level == focusLevel) cols.add(AiWreckClear.columnKey(pos.getX(), pos.getZ()));
						}
					}
				}
				if (site.pos.isEmpty()) data.sites.remove(s);
			}
			if (removed == before) break;
		}
		int water = flushFlood();
		int waiting = 0;
		for (AiWreckSite site : data.sites) waiting += site.pos.size();
		data.setDirty();
		int debris = 0;
		int plants = 0;
		int thinned = 0;
		if (focusLevel != null && focus != null && VS2ReflectionHelper.isLiveMinecraftLevel(focusLevel)) {
			AiWreckFish.dismissNear(focusLevel, focus, AiWreckClear.RADIUS);
			debris = AiWreckClear.sweep(focusLevel, focus, cols);
			water += AiWreckClear.floodColumns(focusLevel, cols);
			water += AiWreckClear.floodBubbles(focusLevel, focus);
			plants = AiWreckClear.regrow(focusLevel, cols, focus.getY());
			thinned = AiWreckClear.thin(focusLevel, focus);
		}
		int blocks = removed + debris;
		if (blocks == 0 && plants == 0 && thinned == 0 && waiting == 0 && water == 0) return "附近没有残留的残骸";
		String msg = "已拆掉 " + blocks + " 个方块";
		if (water > 0) msg += "，补上 " + water + " 处水";
		if (plants > 0) msg += "，补回 " + plants + " 处水草";
		if (thinned > 0) msg += "，抽掉 " + thinned + " 处过密的水草";
		if (waiting > 0) msg += "。还有 " + waiting + " 个在没加载的区块，靠近后会拆掉";
		return msg;
	}

	private static String dimKey(ServerLevel level) {
		return level.dimension().location().toString();
	}

	static ServerLevel levelOf(MinecraftServer server, String dim) {
		ResourceLocation loc = ResourceLocation.tryParse(dim);
		if (loc == null) return null;
		ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, loc);
		return server.getLevel(key);
	}
}
