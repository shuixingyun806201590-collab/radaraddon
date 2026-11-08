package com.yourname.radaraddon.ops;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.industry.IndustryDim;
import com.yourname.radaraddon.network.OpsMapHot;
import com.yourname.radaraddon.network.OpsMapSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * TAOV 刷怪加速、掉落物进回收站、按 NBT/类型清实体。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ServerOpsControl {

	public static final int PERM = 2;
	private static final Set<UUID> MAP_WATCHERS = new HashSet<>();
	private static final List<OpsMapHot> HOT = new ArrayList<>();
	private static final int HOT_CAP = 24;

	private ServerOpsControl() {}

	public static boolean isOp(ServerPlayer p) {
		return p != null && p.hasPermissions(PERM);
	}

	public static ServerOpsSavedData data(MinecraftServer server) {
		return ServerOpsSavedData.get(server);
	}

	public static int aiBoost(MinecraftServer server) {
		return server == null ? 100 : ServerOpsSavedData.clampBoost(data(server).aiSpawnBoost);
	}

	public static int effectiveGenerationGap(int base) {
		MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
		int boost = aiBoost(s);
		if (boost <= 100) return base;
		return Math.max(200, (int) ((long) base * 100L / boost));
	}

	public static int effectivePlayersPerAi(int base) {
		MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
		int boost = aiBoost(s);
		if (boost <= 100) return Math.max(1, base);
		return Math.max(1, (int) Math.ceil(base * 100.0 / boost));
	}

	public static boolean allowVanillaMobSpawn(MinecraftServer server, MobSpawnType type) {
		if (type == MobSpawnType.SPAWN_EGG || type == MobSpawnType.COMMAND
				|| type == MobSpawnType.SPAWNER || type == MobSpawnType.DISPENSER
				|| type == MobSpawnType.BUCKET || type == MobSpawnType.CONVERSION
				|| type == MobSpawnType.EVENT) {
			return true;
		}
		int pct = data(server).vanillaSpawnPercent;
		if (pct >= 100) return true;
		if (pct <= 0) return false;
		return ThreadLocalRandom.current().nextInt(100) < pct;
	}

	public static List<OpsMapHot> hotChunks() {
		return List.copyOf(HOT);
	}

	public static void watchMap(ServerPlayer p, boolean on) {
		if (p == null) return;
		if (on) MAP_WATCHERS.add(p.getUUID());
		else MAP_WATCHERS.remove(p.getUUID());
	}

	public static void syncTo(ServerPlayer p, boolean open) {
		if (p == null || !isOp(p)) return;
		RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p),
				OpsMapSyncPacket.of(p.getServer(), open, true));
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onMobPos(MobSpawnEvent.PositionCheck event) {
		if (IndustryDim.is(event.getLevel())) {
			event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
			return;
		}
		MinecraftServer server = event.getLevel().getServer();
		if (server == null) return;
		if (allowVanillaMobSpawn(server, event.getSpawnType())) return;
		event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onMobSpawn(MobSpawnEvent.FinalizeSpawn event) {
		if (IndustryDim.is(event.getLevel())) {
			event.setSpawnCancelled(true);
			event.setCanceled(true);
			return;
		}
		MinecraftServer server = event.getLevel().getServer();
		if (server == null) return;
		if (allowVanillaMobSpawn(server, event.getSpawnType())) return;
		event.setSpawnCancelled(true);
		event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		MinecraftServer server = event.getServer();
		int tc = server.getTickCount();
		ServerOpsSavedData d = data(server);
		if (tc % 20 == 0) {
			int gone = d.pruneSweepItems(System.currentTimeMillis());
			if (gone > 0) d.setDirty();
		}
		boolean autoSweep = d.autoClearItems || d.autoClearMobs;
		if (autoSweep && tc % 40 == 0) {
			boolean over = false;
			int items = 0;
			int mobs = 0;
			for (ServerLevel level : server.getAllLevels()) {
				int[] c = countWorld(level, d);
				items += c[0];
				mobs += c[1];
			}
			if (d.autoClearItems && items > d.itemWorldCap) over = true;
			if (d.autoClearMobs && mobs > d.mobWorldCap) over = true;
			long now = System.currentTimeMillis();
			if (over || now - d.lastSweepAtMs >= d.sweepIntervalTicks * 50L) {
				int nItem = 0;
				int nMob = 0;
				for (ServerLevel level : server.getAllLevels()) {
					if (d.autoClearItems) nItem += sweepItems(level, d, false);
					if (d.autoClearMobs) nMob += sweepMobs(level, d, false);
				}
				d.lastSweepAtMs = now;
				d.setDirty();
				if (nItem + nMob > 0) {
					RadarAddonMod.LOGGER.info("[ops] sweep items={} mobs={} over={}", nItem, nMob, over);
				}
			}
		}
		if (!MAP_WATCHERS.isEmpty() && tc % Math.max(40, d.hotScanIntervalTicks) == 0) {
			scanHot(server);
			pushWatchers(server, false);
		}
	}

	public static int sweepItems(ServerLevel level, ServerOpsSavedData d, boolean force) {
		List<ItemEntity> items = new ArrayList<>();
		for (var e : level.getAllEntities()) {
			if (e instanceof ItemEntity ie && ie.isAlive() && !ie.getItem().isEmpty()) items.add(ie);
		}
		if (items.isEmpty()) return 0;
		Map<Long, Integer> perChunk = new HashMap<>();
		for (ItemEntity ie : items) {
			perChunk.merge(ChunkPos.asLong(ie.chunkPosition().x, ie.chunkPosition().z), 1, Integer::sum);
		}
		items.sort(Comparator.comparingInt(ItemEntity::getAge).reversed());
		int minAge = Math.max(40, force ? Math.min(100, d.itemMinAgeTicks) : d.itemMinAgeTicks);
		int remaining = items.size();
		int worldTarget = remaining > d.itemWorldCap
				? Math.max(d.itemWorldCap * 9 / 10, d.itemWorldCap - 16)
				: d.itemWorldCap;
		long now = System.currentTimeMillis();
		int n = 0;
		for (ItemEntity ie : items) {
			if (!ie.isAlive() || ie.hasCustomName()) continue;
			ItemStack stack = ie.getItem();
			if (stack.isEmpty()) continue;
			int age = ie.getAge();
			if (age < minAge) continue;
			if (!force && nearPlayer(level, ie.getX(), ie.getZ(), 6.0)) continue;
			long key = ChunkPos.asLong(ie.chunkPosition().x, ie.chunkPosition().z);
			int inChunk = perChunk.getOrDefault(key, 0);
			boolean expired = age >= d.itemMaxAgeTicks;
			boolean worldOver = remaining > worldTarget;
			boolean chunkOver = inChunk > d.itemChunkCap;
			if (!expired && !worldOver && !chunkOver && !force) continue;
			depositItem(d, stack, now);
			ie.discard();
			remaining--;
			perChunk.put(key, Math.max(0, inChunk - 1));
			n++;
		}
		return n;
	}

	public static int sweepMobs(ServerLevel level, ServerOpsSavedData d, boolean force) {
		List<Mob> mobs = new ArrayList<>();
		for (var e : level.getAllEntities()) {
			if (e instanceof Mob mob && mob.isAlive()) mobs.add(mob);
		}
		if (mobs.isEmpty()) return 0;
		int match = 0;
		for (Mob mob : mobs) {
			if (eligibleMob(mob, level, false) && matchesMob(mob, d.mobFilters)) match++;
		}
		mobs.sort(Comparator.comparingInt((Mob m) -> m.tickCount).reversed());
		int minAge = Math.max(40, force ? Math.min(100, d.mobMinAgeTicks) : d.mobMinAgeTicks);
		int remaining = match;
		int target = remaining > d.mobWorldCap
				? Math.max(d.mobWorldCap * 9 / 10, d.mobWorldCap - 8)
				: d.mobWorldCap;
		int n = 0;
		for (Mob mob : mobs) {
			if (!eligibleMob(mob, level, force)) continue;
			if (!matchesMob(mob, d.mobFilters)) continue;
			if (mob.tickCount < minAge) continue;
			boolean expired = mob.tickCount >= Math.max(d.itemMaxAgeTicks, 2400);
			boolean over = remaining > target;
			if (!expired && !over && !force) continue;
			mob.discard();
			remaining--;
			n++;
		}
		return n;
	}

	private static boolean eligibleMob(Mob mob, ServerLevel level, boolean force) {
		if (mob == null || level == null || !mob.isAlive()) return false;
		if (mob.hasCustomName() || mob.isPersistenceRequired() || mob.isVehicle() || mob.isPassenger()) {
			return false;
		}
		if (!force && nearPlayer(level, mob.getX(), mob.getZ(), 96.0)) return false;
		return true;
	}

	/** @deprecated use {@link #sweepItems} */
	public static int clearItems(ServerLevel level, ServerOpsSavedData d, boolean force) {
		return sweepItems(level, d, force);
	}

	/** @deprecated use {@link #sweepMobs} */
	public static int clearFarMobs(ServerLevel level, boolean force) {
		return sweepMobs(level, data(level.getServer()), force);
	}

	public static boolean matchesMob(Mob mob, List<String> filters) {
		if (filters == null || filters.isEmpty()) {
			return !mob.getType().getCategory().isFriendly();
		}
		for (String f : filters) {
			if (matchOne(mob, f)) return true;
		}
		return false;
	}

	private static boolean matchOne(Mob mob, String filter) {
		if (filter == null) return false;
		String f = filter.trim();
		if (f.isEmpty()) return false;
		ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
		String sid = id == null ? "" : id.toString();
		String path = id == null ? "" : id.getPath();
		int brace = f.indexOf('{');
		String typePart = (brace < 0 ? f : f.substring(0, brace)).trim();
		String nbtPart = brace < 0 ? null : f.substring(brace).trim();
		if (!typePart.isEmpty()) {
			boolean typeOk = sid.equalsIgnoreCase(typePart) || path.equalsIgnoreCase(typePart)
					|| sid.equalsIgnoreCase("minecraft:" + typePart);
			if (!typeOk && nbtPart == null) {
				typeOk = sid.toLowerCase().contains(typePart.toLowerCase());
			}
			if (!typeOk) return false;
		}
		if (nbtPart == null || nbtPart.isEmpty()) return true;
		try {
			CompoundTag want = TagParser.parseTag(nbtPart);
			CompoundTag have = mob.saveWithoutId(new CompoundTag());
			return nbtContains(have, want);
		} catch (Exception e) {
			return false;
		}
	}

	private static boolean nbtContains(CompoundTag have, CompoundTag want) {
		for (String k : want.getAllKeys()) {
			if (!have.contains(k)) return false;
			var a = have.get(k);
			var b = want.get(k);
			if (a instanceof CompoundTag ca && b instanceof CompoundTag cb) {
				if (!nbtContains(ca, cb)) return false;
			} else if (a == null || !a.equals(b)) {
				return false;
			}
		}
		return true;
	}

	private static void depositItem(ServerOpsSavedData d, ItemStack stack, long now) {
		d.pruneSweepItems(now);
		while (d.sweepItems.size() >= ServerOpsSavedData.BIN_CAP) {
			d.sweepItems.remove(d.sweepItems.size() - 1);
		}
		d.sweepItems.add(0, RecycleSweepItem.of(stack.copy(), now));
		d.setDirty();
	}

	public static String claimSweepItem(ServerPlayer player, UUID id) {
		if (player == null || id == null) return "§c无效";
		ServerOpsSavedData d = data(player.getServer());
		d.pruneSweepItems(System.currentTimeMillis());
		RecycleSweepItem rec = d.findSweep(id);
		if (rec == null) return "§c掉落物不存在或已过期";
		ItemStack stack = rec.toStack();
		if (stack.isEmpty()) {
			d.removeSweep(id);
			return "§c物品已损坏";
		}
		d.removeSweep(id);
		if (!player.addItem(stack) && !stack.isEmpty()) {
			player.drop(stack, false);
		}
		return "§a已取出 " + rec.name + " ×" + rec.count;
	}

	public static int setAiBoost(MinecraftServer server, int pct) {
		ServerOpsSavedData d = data(server);
		d.aiSpawnBoost = ServerOpsSavedData.clampBoost(pct);
		d.setDirty();
		return d.aiSpawnBoost;
	}

	public static int setVanillaPercent(MinecraftServer server, int pct) {
		ServerOpsSavedData d = data(server);
		d.vanillaSpawnPercent = ServerOpsSavedData.clampPct(pct);
		d.setDirty();
		return d.vanillaSpawnPercent;
	}

	public static boolean toggleAutoItems(MinecraftServer server) {
		ServerOpsSavedData d = data(server);
		d.autoClearItems = !d.autoClearItems;
		d.setDirty();
		return d.autoClearItems;
	}

	public static boolean toggleAutoMobs(MinecraftServer server) {
		ServerOpsSavedData d = data(server);
		d.autoClearMobs = !d.autoClearMobs;
		d.setDirty();
		return d.autoClearMobs;
	}

	public static int setIntervalSec(MinecraftServer server, int sec) {
		ServerOpsSavedData d = data(server);
		d.sweepIntervalTicks = Math.max(200, Math.min(12000, sec * 20));
		d.setDirty();
		return d.sweepIntervalTicks / 20;
	}

	public static int setItemCap(MinecraftServer server, int cap) {
		ServerOpsSavedData d = data(server);
		d.itemWorldCap = Math.max(16, Math.min(2000, cap));
		d.setDirty();
		return d.itemWorldCap;
	}

	public static int setMobCap(MinecraftServer server, int cap) {
		ServerOpsSavedData d = data(server);
		d.mobWorldCap = Math.max(8, Math.min(500, cap));
		d.setDirty();
		return d.mobWorldCap;
	}

	public static String addMobFilter(MinecraftServer server, String raw) {
		if (raw == null) return "§c空";
		String s = raw.trim();
		if (s.isEmpty()) return "§c空规则";
		if (s.length() > 96) s = s.substring(0, 96);
		ServerOpsSavedData d = data(server);
		if (d.mobFilters.size() >= 24) return "§c规则已满（24）";
		if (d.mobFilters.contains(s)) return "§e已存在";
		d.mobFilters.add(s);
		d.setDirty();
		return "§a已加清扫规则: " + s;
	}

	public static String removeMobFilter(MinecraftServer server, String raw) {
		ServerOpsSavedData d = data(server);
		if (raw != null && !raw.isBlank()) {
			boolean ok = d.mobFilters.remove(raw.trim());
			if (ok) {
				d.setDirty();
				return "§e已删 " + raw.trim();
			}
		}
		if (!d.mobFilters.isEmpty()) {
			String last = d.mobFilters.remove(d.mobFilters.size() - 1);
			d.setDirty();
			return "§e已删 " + last;
		}
		return "§7没有规则（空=清敌对）";
	}

	private static int[] countWorld(ServerLevel level, ServerOpsSavedData d) {
		int items = 0;
		int mobs = 0;
		for (var e : level.getAllEntities()) {
			if (e instanceof ItemEntity ie && ie.isAlive()) items++;
			else if (e instanceof Mob mob && mob.isAlive() && matchesMob(mob, d.mobFilters)) mobs++;
		}
		return new int[]{items, mobs};
	}

	/** 透视回波总闸。缺数据时视为开。 */
	public static boolean echoSightEnabled(MinecraftServer server) {
		ServerOpsSavedData d = data(server);
		return d == null || d.echoSightEnabled;
	}

	public static String setEchoSight(MinecraftServer server, boolean on) {
		ServerOpsSavedData d = data(server);
		if (d == null) return "§c没有存档";
		d.echoSightEnabled = on;
		d.setDirty();
		return on
				? "§a[vsphys] 回波透视：开  · 玩家 /radarsight mode echo"
				: "§e[vsphys] 回波透视：关（搜索雷达仍在，普通玩家也开不了回波图）";
	}

	public static OpsDiag diag(MinecraftServer server) {
		ServerOpsSavedData d = data(server);
		int items = 0;
		int mobs = 0;
		for (ServerLevel level : server.getAllLevels()) {
			int[] c = countWorld(level, d);
			items += c[0];
			mobs += c[1];
		}
		d.pruneSweepItems(System.currentTimeMillis());
		boolean allowMyship = true;
		boolean strikeZone = false;
		try {
			allowMyship = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(server).allowPlayerMyship;
		} catch (Throwable ignored) {}
		try {
			strikeZone = com.yourname.radaraddon.strike.StrikeZoneOps.isEnabled(server.overworld());
		} catch (Throwable ignored) {}
		OpsDiag out = new OpsDiag(d.aiSpawnBoost, d.autoClearItems, d.autoClearMobs,
				d.sweepIntervalTicks / 20, d.itemWorldCap, d.mobWorldCap,
				d.mobFilters, items, mobs, d.sweepItems.size(), allowMyship, strikeZone, d.aiWreckEnabled);
		out.baseRaidEnabled = com.yourname.radaraddon.campaign.CampaignRaids.enabled(server);
		return out;
	}

	private static boolean nearPlayer(ServerLevel level, double x, double z, double r) {
		double r2 = r * r;
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - x;
			double dz = p.getZ() - z;
			if (dx * dx + dz * dz <= r2) return true;
		}
		return false;
	}

	private static void scanHot(MinecraftServer server) {
		List<OpsMapHot> next = new ArrayList<>();
		for (ServerLevel level : server.getAllLevels()) {
			if (level != server.overworld()) continue;
			Map<Long, int[]> acc = new HashMap<>();
			for (var e : level.getAllEntities()) {
				if (e == null || e.isRemoved()) continue;
				long k = ChunkPos.asLong(e.chunkPosition().x, e.chunkPosition().z);
				int[] a = acc.computeIfAbsent(k, kk -> new int[3]);
				if (e instanceof ItemEntity) a[0]++;
				else if (e instanceof Mob) a[1]++;
			}
			for (ServerPlayer p : level.players()) {
				ChunkPos origin = p.chunkPosition();
				for (int dx = -8; dx <= 8; dx++) {
					for (int dz = -8; dz <= 8; dz++) {
						int cx = origin.x + dx;
						int cz = origin.z + dz;
						LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
						if (chunk == null) continue;
						long k = ChunkPos.asLong(cx, cz);
						int[] a = acc.computeIfAbsent(k, kk -> new int[3]);
						a[2] = Math.max(a[2], chunk.getBlockEntities().size());
					}
				}
			}
			for (var en : acc.entrySet()) {
				int cx = ChunkPos.getX(en.getKey());
				int cz = ChunkPos.getZ(en.getKey());
				int items = en.getValue()[0];
				int living = en.getValue()[1];
				int be = en.getValue()[2];
				int score = items * 5 + living * 3 + be;
				if (score < 24) continue;
				next.add(new OpsMapHot(cx, cz, items, living, be, score));
			}
		}
		next.sort(Comparator.comparingInt(OpsMapHot::score).reversed());
		if (next.size() > HOT_CAP) next = new ArrayList<>(next.subList(0, HOT_CAP));
		HOT.clear();
		HOT.addAll(next);
	}

	private static void pushWatchers(MinecraftServer server, boolean open) {
		if (MAP_WATCHERS.isEmpty()) return;
		Iterator<UUID> it = MAP_WATCHERS.iterator();
		while (it.hasNext()) {
			UUID id = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null || !isOp(p)) {
				it.remove();
				continue;
			}
			RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p),
					OpsMapSyncPacket.of(server, open, true));
		}
	}

	public static String hotSummary() {
		if (HOT.isEmpty()) return "暂无热点区块（阈值 score≥24）";
		StringBuilder sb = new StringBuilder("热点 " + HOT.size() + "：");
		int n = 0;
		for (OpsMapHot h : HOT) {
			if (n++ >= 8) break;
			sb.append(String.format(" [%d,%d s%d i%d m%d be%d]",
					h.cx(), h.cz(), h.score(), h.items(), h.living(), h.be()));
		}
		return sb.toString();
	}

	public static String statusLine(MinecraftServer server) {
		ServerOpsSavedData d = data(server);
		return String.format("AI加速 %d%% · 自动清掉落 %s · 自动清实体 %s · 间隔 %ds · 掉落帽 %d · 实体帽 %d · 回收掉落 %d",
				d.aiSpawnBoost,
				d.autoClearItems ? "开" : "关",
				d.autoClearMobs ? "开" : "关",
				d.sweepIntervalTicks / 20,
				d.itemWorldCap, d.mobWorldCap,
				d.sweepItems.size());
	}

	/** 兼容旧 J 键包：百分率闸门已取消，低于 100 视为 100。 */
	public static int setAiPercent(MinecraftServer server, int pct) {
		return setAiBoost(server, Math.max(100, pct));
	}

	public static boolean rollTaovAiSpawn(MinecraftServer server) {
		return true;
	}
}
