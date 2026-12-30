package com.yourname.radaraddon.strike;

import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.harbor.AiDenyZoneStorage;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.StrikeZoneSyncPacket;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战争雷霆式炸战区：最多 4 圈、陆地、家点避让、空闲 30 分钟消失。
 */
public final class StrikeZoneOps {

	public static final float MAX_HP = 50f;
	public static final float MIN_HE = 4f;
	public static final float RADIUS_MIN = 48f;
	public static final float RADIUS_MAX = 64f;
	public static final double SPAWN_MIN_PLAYER_M = 5000.0;
	public static final double SPAWN_BOX = 20000.0;
	public static final double PREGEN_HALF = 20000.0;
	public static final int MAX_ZONES = 4;
	public static final int CANDIDATES = 160;
	public static final int COOLDOWN_MIN_TICKS = 8 * 60 * 20;
	public static final int COOLDOWN_MAX_TICKS = 15 * 60 * 20;
	public static final int FIRST_DELAY_TICKS = 2 * 60 * 20;
	public static final int IDLE_TICKS = 30 * 60 * 20;
	public static final int CHEQUE_POOL = 64;
	public static final int RP_POOL = 12;
	public static final int SYNC_INTERVAL = 10;
	public static final int SMOKE_INTERVAL = 20;
	public static final double TEST_AHEAD_M = 1600.0;
	public static final int DAY_CLAMP = 365;
	public static final float WORLD_DAY_BONUS = 0.10f;
	public static final float PLAY_DAY_BONUS = 0.05f;
	private static final long DAY_MS = 86_400_000L;

	private static final ConcurrentHashMap<Long, Long> DEDUPE = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Integer, Long> EXPLODED_SRC = new ConcurrentHashMap<>();

	private StrikeZoneOps() {}

	public static boolean isEnabled(ServerLevel sl) {
		return sl != null && !com.yourname.radaraddon.eventplatform.EventPlatform.continent(sl) && StrikeZoneSavedData.get(sl).enabled;
	}

	public static String toggleMessage(MinecraftServer server) {
		if (server == null) return "§c无服务端";
		ServerLevel ow = server.overworld();
		return setEnabledMessage(ow, ow != null && !isEnabled(ow));
	}

	public static String setEnabledMessage(MinecraftServer server, boolean on) {
		if (server == null) return "§c无服务端";
		return setEnabledMessage(server.overworld(), on);
	}

	public static String setEnabledMessage(ServerLevel sl, boolean on) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c世界不可用";
		boolean now = setEnabled(sl, on);
		return now
				? "§a炸战区自动刷圈：开（约 2 分钟后尝试远刷，也可 /strikezone spawn）"
				: "§e炸战区：关（已有圈已收掉，地图/HUD/拦截停）";
	}

	public static boolean setEnabled(ServerLevel sl, boolean on) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		if (sl.dimension() != Level.OVERWORLD) sl = sl.getServer() == null ? sl : sl.getServer().overworld();
		if (sl == null) return false;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		data.enabled = on;
		data.setDirty();
		if (!on) {
			endAll(sl, data, false);
		} else {
			sync(sl, data);
		}
		return on;
	}

	public static void tick(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (level.dimension() != Level.OVERWORLD) return;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(level);
		long now = level.getGameTime();
		boolean campaign = com.yourname.radaraddon.campaign.CampaignRuntime.enabled(level);
		// Campaign on: random strike zones and their interceptors hand over to the campaign (strike nodes).
		if ((!data.enabled || campaign) && data.zones.stream().anyMatch(z -> z != null && !z.campaign())) endStandalone(level, data);
		// Campaign off: its strike zones go away silently; on re-enable CampaignRuntime.updateNode recreates them in place (destruction disables the node first, so that is not a rebuild).
		if (!campaign && data.zones.stream().anyMatch(z -> z != null && z.campaign())) for (StrikeZoneState z : new ArrayList<>(data.zones)) if (z != null && z.campaign()) endZone(level, data, z, false, false);
		if (!data.enabled) {
			for (StrikeZoneState zone : new ArrayList<>(data.zones)) if (zone != null && zone.campaign() && now % SMOKE_INTERVAL == 0L) puffSmoke(level, zone);
			if (now % SYNC_INTERVAL == 0L) sync(level, data);
			return;
		}
		if (!data.zones.isEmpty()) {
			if (now % 20L == 0L) {
				noteOnlinePlayers(level, data);
				retuneLiveRadius(data);
				if (data.hpOverride <= 0.5f) retuneLiveHp(level, data);
			}
			List<StrikeZoneState> copy = new ArrayList<>(data.zones);
			for (StrikeZoneState zone : copy) {
				if (zone == null) continue;
				if (zone.campaign()) {          // fixed on its node: no idle expiry, no standalone interceptors
					if (now % SMOKE_INTERVAL == 0L) puffSmoke(level, zone);
					continue;
				}
				if (now - zone.lastDamageTick >= IDLE_TICKS) {
					endZone(level, data, zone, false);
					continue;
				}
				if (now % SMOKE_INTERVAL == 0L) puffSmoke(level, zone);
				if (now % 10L == 0L) {
					try {
						StrikeInterceptOps.tick(level, data, zone);
					} catch (Throwable ignored) {}
				}
			}
		}
		if (!com.yourname.radaraddon.campaign.CampaignRuntime.enabled(level) && !data.isFull() && now >= data.nextSpawnTick && now % 20L == 0L) {
			trySpawn(level, data, now);
		}
		if (data.enabled && now % 20L == 0L && data.zones.isEmpty()) {
			noteOnlinePlayers(level, data);
		}
		if (now % SYNC_INTERVAL == 0L) {
			sync(level, data);
		}
	}

	public static int idleRemainSec(StrikeZoneState zone, long gameTime) {
		if (zone == null) return 0;
		long left = (zone.lastDamageTick + IDLE_TICKS) - gameTime;
		return left <= 0L ? 0 : (int) (left / 20L);
	}

	public static void onForgeExplosion(Level level, Explosion explosion) {
		applyExplosion(level, explosion);
		suppressExplosionBlocks(level, explosion);
	}

	public static void onCbcExplosion(Level level, Explosion explosion) {
		applyExplosion(level, explosion);
	}

	public static void suppressExplosionBlocks(Level level, Explosion explosion) {
		if (!(level instanceof ServerLevel sl) || explosion == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		Vec3 pos = explosion.getPosition();
		if (pos == null || !protectsBlocks(sl, pos.x, pos.z)) return;
		try {
			List<BlockPos> blow = explosion.getToBlow();
			if (blow != null && !blow.isEmpty()) blow.clear();
		} catch (Throwable ignored) {}
	}

	public static boolean protectsBlocks(Level level, double x, double z) {
		return nearestZone(level, x, z, 32.0) != null;
	}

	public static boolean protectsBlocks(Level level, BlockPos pos) {
		if (pos == null) return false;
		return protectsBlocks(level, pos.getX() + 0.5, pos.getZ() + 0.5);
	}

	@Nullable
	public static StrikeZoneState nearestZone(Level level, double x, double z, double extra) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
		if (sl.dimension() != Level.OVERWORLD) return null;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (data.zones.isEmpty()) return null;
		StrikeZoneState best = null;
		double bestD2 = Double.POSITIVE_INFINITY;
		for (StrikeZoneState zone : data.zones) {
			// Campaign zones (strike nodes, the stronghold's side mission) live whether or not standalone zones are on. 10-25: with
			// /strikezone off (the default) this returned null for them too, so no bomb ever hurt a side-mission zone.
			if (zone == null || zone.hp <= 0f || (!data.enabled && !zone.campaign())) continue;
			double pad = Math.max(extra, zone.radius * 0.25);
			double reach = zone.radius + pad;
			double dx = x - zone.x;
			double dz = z - zone.z;
			double d2 = dx * dx + dz * dz;
			if (d2 <= reach * reach && d2 < bestD2) {
				bestD2 = d2;
				best = zone;
			}
		}
		return best;
	}

	private static void applyExplosion(Level level, Explosion explosion) {
		if (!(level instanceof ServerLevel sl) || explosion == null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (sl.dimension() != Level.OVERWORLD) return;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (data.zones.isEmpty()) return;
		Vec3 pos = explosion.getPosition();
		if (pos == null || !Double.isFinite(pos.x) || !Double.isFinite(pos.z)) return;
		if (Math.abs(pos.x) > 1.0e6 || Math.abs(pos.z) > 1.0e6) return;
		StrikeZoneState zone = nearestZone(sl, pos.x, pos.z, 0.0);
		if (zone == null || zone.hp <= 0f || (!data.enabled && !zone.campaign())) return;
		double dx = pos.x - zone.x;
		double dz = pos.z - zone.z;
		if (dx * dx + dz * dz > (double) zone.radius * (double) zone.radius) return;
		if (duped(sl, explosion, pos)) return;
		Entity src = explosion.getExploder();
		if (src != null) {
			EXPLODED_SRC.put(src.getId(), sl.getGameTime());
		}
		float he = heOf(src, explosion, zone.hp);
		if (he < MIN_HE) return;
		float took = Math.min(he, zone.hp);
		zone.hp -= took;
		zone.lastDamageTick = sl.getGameTime();
		UUID who = creditOf(sl, src, pos);
		if (who != null) {
			zone.addDamage(who, took);
			long wall = System.currentTimeMillis();
			data.ensureSeason(wall);
			data.noteFirstSeen(who, wall);
		}
		if (zone.campaign()) com.yourname.radaraddon.campaign.CampaignStrikeLink.damaged(sl, zone.campaignNode, who);
		data.setDirty();
		if (zone.hp <= 0.01f) {
			zone.hp = 0f;
			endZone(sl, data, zone, true);
		} else {
			sync(sl, data);
		}
	}

	/** 穿甲、持续灼烧等不走爆炸事件的命中。同一发炮弹本 tick 已经记过爆炸则跳过。 */
	public static void noteWeapon(ServerLevel sl, Vec3 pos, @Nullable Entity src, float he) {
		if (sl == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (sl.dimension() != Level.OVERWORLD) return;
		if (he < MIN_HE) return;
		if (src != null) {
			Long exploded = EXPLODED_SRC.get(src.getId());
			if (exploded != null && exploded == sl.getGameTime()) return;
		}
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (data.zones.isEmpty()) return;
		if (!Double.isFinite(pos.x) || !Double.isFinite(pos.z)) return;
		StrikeZoneState zone = nearestZone(sl, pos.x, pos.z, 0.0);
		if (zone == null || zone.hp <= 0f || (!data.enabled && !zone.campaign())) return;
		double dx = pos.x - zone.x;
		double dz = pos.z - zone.z;
		if (dx * dx + dz * dz > (double) zone.radius * (double) zone.radius) return;
		float took = Math.min(he, zone.hp);
		zone.hp -= took;
		zone.lastDamageTick = sl.getGameTime();
		UUID who = creditOf(sl, src, pos);
		if (who != null) {
			zone.addDamage(who, took);
			long wall = System.currentTimeMillis();
			data.ensureSeason(wall);
			data.noteFirstSeen(who, wall);
		}
		if (zone.campaign()) com.yourname.radaraddon.campaign.CampaignStrikeLink.damaged(sl, zone.campaignNode, who);
		data.setDirty();
		if (zone.hp <= 0.01f) {
			zone.hp = 0f;
			endZone(sl, data, zone, true);
		} else {
			sync(sl, data);
		}
	}

	private static boolean duped(ServerLevel sl, Explosion explosion, Vec3 pos) {
		long tick = sl.getGameTime();
		Entity src = explosion.getExploder();
		long key;
		if (src != null) {
			key = (tick << 20) ^ src.getId();
		} else {
			key = (tick << 20) ^ ((((long) Mth.floor(pos.x) >> 3) & 0x3FFL) << 10) ^ (((long) Mth.floor(pos.z) >> 3) & 0x3FFL);
		}
		Long prev = DEDUPE.put(key, tick);
		if (DEDUPE.size() > 256) {
			DEDUPE.entrySet().removeIf(e -> tick - e.getValue() > 40L);
		}
		return prev != null && prev == tick;
	}

	private static float heOf(@Nullable Entity src, Explosion explosion, float remain) {
		if (src != null) {
			String n = src.getClass().getName().toLowerCase();
			if (n.contains("nuclear") || n.contains("nuke")) return remain;
			if (n.contains("earthpenetrator") || n.contains("penetrator")) return TaovHeBlast.PENETRATOR_POWER;
			if (n.contains("bomb") || n.contains("jdam") || n.contains("cluster")) {
				return TaovHeBlast.bombHe(src);
			}
			if (n.contains("firework")) return 0f;
		}
		return explosionRadius(explosion);
	}

	/**
	 * 爆炸半径。CBC 的 ShellExplosion 等把半径存在父类 CustomExplosion.Impl.size，原版在 Explosion.radius（生产环境 f_46017_）；
	 * 只查 getClass() 自己声明的字段会把 CBC 炮弹读成 0，战区/打击节点就不吃 CBC 高爆弹。
	 */
	public static float explosionRadius(Explosion explosion) {
		if (explosion == null) return 0f;
		for (Class<?> c = explosion.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (String name : new String[]{"size", "radius", "f_46017_"}) {
				try {
					var f = c.getDeclaredField(name);
					if (f.getType() != float.class) continue;
					f.setAccessible(true);
					float er = f.getFloat(explosion);
					if (er > 0.5f && er < 64f) return er;
				} catch (NoSuchFieldException ignored) {
				} catch (Throwable t) {
					return 0f;
				}
			}
		}
		return 0f;
	}

	@Nullable
	private static UUID creditOf(ServerLevel sl, @Nullable Entity src, Vec3 pos) {
		if (src instanceof Player p) return p.getUUID();
		if (src instanceof Projectile proj && proj.getOwner() != null) {
			return proj.getOwner().getUUID();
		}
		if (src != null) {
			try {
				var m = src.getClass().getMethod("getOwner");
				Object o = m.invoke(src);
				if (o instanceof Entity e) return e.getUUID();
			} catch (Throwable ignored) {}
			Entity veh = src.getControllingPassenger();
			if (veh instanceof Player p) return p.getUUID();
		}
		ServerPlayer near = nearestPlayer(sl, pos, 96.0);
		return near == null ? null : near.getUUID();
	}

	@Nullable
	private static ServerPlayer nearestPlayer(ServerLevel sl, Vec3 pos, double range) {
		ServerPlayer best = null;
		double bestD = range * range;
		for (ServerPlayer p : sl.players()) {
			if (p == null || p.isSpectator()) continue;
			double d = p.distanceToSqr(pos.x, p.getY(), pos.z);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	private static void trySpawn(ServerLevel sl, StrikeZoneSavedData data, long now) {
		if (!data.enabled || data.isFull()) return;
		if (data.nextSpawnTick == 0L) {
			data.nextSpawnTick = now + FIRST_DELAY_TICKS;
			data.setDirty();
			return;
		}
		Candidate best = pickPoint(sl, data);
		if (best == null || best.minDist < SPAWN_MIN_PLAYER_M) {
			data.nextSpawnTick = now + 20L * 20L;
			data.setDirty();
			return;
		}
		StrikeZoneState zone = beginZone(sl, data, now, best.x, best.z, 0f);
		announce(sl.getServer(), String.format(
				"§c空袭战区出现 §f%d, %d §7半径 %.0f 格 血量 %.0f。投航弹/HE 摧毁后按伤害分成绿宝石券与研发点。",
				Mth.floor(zone.x), Mth.floor(zone.z), zone.radius, zone.maxHp));
		sync(sl, data);
	}

	public static String forceSpawnNow(ServerLevel sl, @Nullable ServerPlayer who, double x, double z) {
		return forceSpawnNow(sl, who, x, z, 0f);
	}

	public static String forceSpawnNow(ServerLevel sl, @Nullable ServerPlayer who, double x, double z, float hp) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c世界不可用";
		if (sl.dimension() != Level.OVERWORLD) return "§c只能在主世界刷战区";
		if (!Double.isFinite(x) || !Double.isFinite(z)) return "§c坐标无效";
		x = Mth.clamp(x, -SPAWN_BOX, SPAWN_BOX);
		z = Mth.clamp(z, -SPAWN_BOX, SPAWN_BOX);
		double[] xz = nudgeIfBlocked(sl, x, z);
		xz = nudgeToLand(sl, xz[0], xz[1]);
		x = xz[0];
		z = xz[1];
		if (!inBox(x, z)) {
			return "§c坐标超出 ±20000 方框";
		}
		if (!isLand(sl, x, z)) {
			return "§c附近没有陆地，战区只刷在陆地上";
		}
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (!data.enabled) {
			return "§e战区总闸已关，先 /vsphys gui 开关页打开「炸战区」，或 /vsphys strikezone on";
		}
		if (data.isFull()) {
			return "§e已有 4 个战区，打掉或等空闲超时后再刷";
		}
		if (tooCloseToZone(data, x, z, null)) {
			return "§e离已有战区不足 5000 格";
		}
		long now = sl.getGameTime();
		StrikeZoneState zone = beginZone(sl, data, now, x, z, hp);
		announce(sl.getServer(), String.format(
				"§c空袭战区出现 §f%d, %d §7半径 %.0f 格 血量 %.0f。投航弹/HE 摧毁后按伤害分成绿宝石券与研发点。",
				Mth.floor(zone.x), Mth.floor(zone.z), zone.radius, zone.maxHp));
		sync(sl, data);
		String whoName = who == null ? "console" : who.getGameProfile().getName();
		return String.format("§a已刷战区 §f%d, %d §7(半径 %.0f，血 %.0f) §8[%s]  现 %d/4",
				Mth.floor(zone.x), Mth.floor(zone.z), zone.radius, zone.hp, whoName, data.zones.size());
	}

	public static String forceSpawnAhead(ServerLevel sl, ServerPlayer who) {
		return forceSpawnAhead(sl, who, 0f);
	}

	public static String forceSpawnAhead(ServerLevel sl, ServerPlayer who, float hp) {
		if (who == null) return forceSpawnNow(sl, null, 0.0, TEST_AHEAD_M, hp);
		double rad = Math.toRadians(who.getYRot());
		double x = who.getX() + (-Math.sin(rad)) * TEST_AHEAD_M;
		double z = who.getZ() + Math.cos(rad) * TEST_AHEAD_M;
		return forceSpawnNow(sl, who, x, z, hp);
	}

	public static String statusLine(ServerLevel sl) {
		if (sl == null) return "§c世界不可用";
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (!data.enabled) {
			return "§7炸战区总闸：关  · /vsphys gui 开关页 或 /vsphys strikezone on";
		}
		String scale = hpScaleLine(sl, data);
		if (data.zones.isEmpty()) {
			long now = sl.getGameTime();
			long wait = data.nextSpawnTick <= 0L ? FIRST_DELAY_TICKS : Math.max(0L, data.nextSpawnTick - now);
			return String.format("§7当前无战区（0/%d），约 %d 秒后尝试刷新  %s", MAX_ZONES, wait / 20L, scale);
		}
		long now = sl.getGameTime();
		StringBuilder sb = new StringBuilder();
		sb.append(String.format("§c战区 %d/%d", data.zones.size(), MAX_ZONES));
		for (StrikeZoneState zone : data.zones) {
			if (zone == null) continue;
			int remain = idleRemainSec(zone, now);
			sb.append(String.format("  §f%d,%d §7Y=%d r%.0f §c%.0f/%.0f §7%ds",
					Mth.floor(zone.x), Mth.floor(zone.z), zone.y, zone.radius, zone.hp, zone.maxHp, remain));
		}
		sb.append("  ").append(scale);
		return sb.toString();
	}

	public static String hpScaleLine(ServerLevel sl, StrikeZoneSavedData data) {
		int world = worldDays(sl);
		float baseMul = 1f + WORLD_DAY_BONUS * world;
		String reward = String.format("§7收益 64×(1+开服天×10%%+该玩家游玩天×5%%)  现开服第%d天 无人轰炸底 ×%.2f",
				world, baseMul);
		if (data != null && data.hpOverride > 0.5f) {
			return String.format("§e血量锁定 %.0f  %s  §8/strikezone hp auto 回 50", data.hpOverride, reward);
		}
		return String.format("§7血量 %d  %s  §8/strikezone hp <数>", (int) MAX_HP, reward);
	}

	public static String setHpOverride(ServerLevel sl, float hp) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c世界不可用";
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		float v = Mth.clamp(hp, 1f, 100000f);
		data.hpOverride = v;
		int n = applyHpToLive(data, v);
		data.setDirty();
		sync(sl, data);
		return String.format("§a已把 %d 个现有战区改成 %.0f 血，之后刷圈也用 %.0f（收益仍按开服天算）", n, v, v);
	}

	public static String clearHpOverride(ServerLevel sl) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c世界不可用";
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		data.hpOverride = 0f;
		int n = applyHpToLive(data, MAX_HP);
		data.setDirty();
		sync(sl, data);
		return String.format("§a血量恢复默认 %.0f：现圈 %d 个已改  %s", MAX_HP, n, hpScaleLine(sl, data));
	}

	private static int applyHpToLive(StrikeZoneSavedData data, float hp) {
		int n = 0;
		float v = Mth.clamp(hp, 1f, 100000f);
		for (StrikeZoneState zone : data.zones) {
			if (zone == null) continue;
			float ratio = zone.maxHp <= 0.01f ? 1f : Mth.clamp(zone.hp / zone.maxHp, 0f, 1f);
			zone.maxHp = v;
			zone.hp = v * ratio;
			n++;
		}
		return n;
	}

	private static StrikeZoneState beginZone(ServerLevel sl, StrikeZoneSavedData data, long now, double x, double z, float forcedHp) {
		StrikeZoneState zone = new StrikeZoneState();
		data.gen++;
		zone.id = data.gen;
		zone.x = x;
		zone.z = z;
		zone.y = surfaceY(sl, x, z);
		zone.radius = RADIUS_MIN + sl.random.nextFloat() * (RADIUS_MAX - RADIUS_MIN);
		float hp = forcedHp > 0.5f ? forcedHp : resolveMaxHp(sl, data);
		hp = Mth.clamp(hp, 1f, 100000f);
		zone.maxHp = hp;
		zone.hp = hp;
		zone.startTick = now;
		zone.lastDamageTick = now;
		data.zones.add(zone);
		data.nextSpawnTick = now + cooldown(sl);
		data.setDirty();
		return zone;
	}

	private static float resolveMaxHp(ServerLevel sl, StrikeZoneSavedData data) {
		if (data != null && data.hpOverride > 0.5f) return data.hpOverride;
		return MAX_HP;
	}

	private static void retuneLiveRadius(StrikeZoneSavedData data) {
		if (data == null || data.zones.isEmpty()) return;
		boolean dirty = false;
		for (StrikeZoneState zone : data.zones) {
			if (zone == null) continue;
			float r = Mth.clamp(zone.radius, RADIUS_MIN, RADIUS_MAX);
			if (Math.abs(r - zone.radius) > 0.01f) {
				zone.radius = r;
				dirty = true;
			}
		}
		if (dirty) data.setDirty();
	}

	private static void retuneLiveHp(ServerLevel sl, StrikeZoneSavedData data) {
		if (sl == null || data == null || data.zones.isEmpty()) return;
		float want = resolveMaxHp(sl, data);
		boolean dirty = false;
		for (StrikeZoneState zone : data.zones) {
			if (zone == null) continue;
			if (Math.abs(zone.maxHp - want) <= 0.5f) continue;
			float ratio = zone.maxHp <= 0.01f ? 1f : Mth.clamp(zone.hp / zone.maxHp, 0f, 1f);
			zone.maxHp = want;
			zone.hp = want * ratio;
			dirty = true;
		}
		if (dirty) data.setDirty();
	}

	public static int worldDays(ServerLevel sl) {
		if (sl == null) return 1;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		long now = System.currentTimeMillis();
		data.ensureSeason(now);
		long elapsed = Math.max(0L, now - data.seasonStartMs);
		int days = 1 + (int) (elapsed / DAY_MS);
		return Mth.clamp(days, 1, DAY_CLAMP);
	}

	public static int playDays(ServerLevel sl, @Nullable ServerPlayer player) {
		if (sl == null || player == null) return 0;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		long now = System.currentTimeMillis();
		data.ensureSeason(now);
		if (data.noteFirstSeen(player.getUUID(), now)) data.setDirty();
		Long first = data.firstSeenMs.get(player.getUUID());
		if (first == null) return 0;
		int days = (int) (Math.max(0L, now - first) / DAY_MS);
		return Mth.clamp(days, 0, worldDays(sl));
	}

	private static void noteOnlinePlayers(ServerLevel sl, StrikeZoneSavedData data) {
		if (sl == null || data == null) return;
		long now = System.currentTimeMillis();
		data.ensureSeason(now);
		MinecraftServer server = sl.getServer();
		if (server == null) return;
		boolean dirty = false;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p == null) continue;
			if (data.noteFirstSeen(p.getUUID(), now)) dirty = true;
		}
		if (dirty) data.setDirty();
	}

	public static float rewardMul(ServerLevel sl, @Nullable ServerPlayer damager) {
		return 1f + WORLD_DAY_BONUS * worldDays(sl) + PLAY_DAY_BONUS * playDays(sl, damager);
	}

	private static double[] nudgeIfBlocked(ServerLevel sl, double x, double z) {
		if (!blocked(sl, x, z) && inBox(x, z)) return new double[]{x, z};
		for (int ring = 1; ring <= 8; ring++) {
			double step = 180.0 * ring;
			for (int k = 0; k < 8; k++) {
				double a = k * (Math.PI * 0.25);
				double nx = x + Math.cos(a) * step;
				double nz = z + Math.sin(a) * step;
				if (inBox(nx, nz) && !blocked(sl, nx, nz)) return new double[]{nx, nz};
			}
		}
		return new double[]{x, z};
	}

	private static double[] nudgeToLand(ServerLevel sl, double x, double z) {
		if (isLand(sl, x, z) && !blocked(sl, x, z) && inBox(x, z)) return new double[]{x, z};
		for (int ring = 1; ring <= 16; ring++) {
			double step = 96.0 * ring;
			for (int k = 0; k < 12; k++) {
				double a = k * (Math.PI / 6.0);
				double nx = x + Math.cos(a) * step;
				double nz = z + Math.sin(a) * step;
				if (inBox(nx, nz) && !blocked(sl, nx, nz) && isLand(sl, nx, nz)) return new double[]{nx, nz};
			}
		}
		return new double[]{x, z};
	}

	public static boolean isLand(ServerLevel sl, double x, double z) {
		if (sl == null || !Double.isFinite(x) || !Double.isFinite(z)) return false;
		int ix = Mth.floor(x);
		int iz = Mth.floor(z);
		try {
			ChunkAccess chunk = sl.getChunkSource().getChunkNow(ix >> 4, iz >> 4);
			if (chunk != null) return isLandLoaded(sl, chunk, ix, iz);
			return isLandNoise(sl, ix, iz);
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean isLandLoaded(ServerLevel sl, ChunkAccess chunk, int ix, int iz) {
		int lx = ix & 15;
		int lz = iz & 15;
		int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, lx, lz);
		int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
		int sea = sl.getSeaLevel();
		if (surface - floor >= 2) return false;
		if (floor < sea - 1) return false;
		int gy = Mth.clamp(Math.max(floor - 1, sl.getMinBuildHeight()), sl.getMinBuildHeight(), sl.getMaxBuildHeight() - 1);
		if (!chunk.getBlockState(new BlockPos(ix, gy, iz)).getFluidState().isEmpty()) return false;
		Holder<Biome> h = sl.getNoiseBiome(ix >> 2, sea >> 2, iz >> 2);
		return landBiome(h);
	}

	private static boolean isLandNoise(ServerLevel sl, int ix, int iz) {
		var src = sl.getChunkSource();
		var gen = src.getGenerator();
		RandomState rs = src.randomState();
		int floor = gen.getBaseHeight(ix, iz, Heightmap.Types.OCEAN_FLOOR_WG, sl, rs);
		int surface = gen.getBaseHeight(ix, iz, Heightmap.Types.WORLD_SURFACE_WG, sl, rs);
		int sea = sl.getSeaLevel();
		if (surface - floor >= 2) return false;
		if (floor < sea - 1) return false;
		int qy = Mth.clamp(floor, sl.getMinBuildHeight() + 1, sl.getMaxBuildHeight() - 1) >> 2;
		Holder<Biome> h = gen.getBiomeSource().getNoiseBiome(ix >> 2, qy, iz >> 2, rs.sampler());
		return landBiome(h);
	}

	private static boolean landBiome(Holder<Biome> h) {
		if (h == null) return true;
		if (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN) || h.is(BiomeTags.IS_RIVER)) return false;
		return true;
	}

	private static Candidate pickPoint(ServerLevel sl, StrikeZoneSavedData data) {
		Candidate best = null;
		List<double[]> avoid = avoidPoints(sl, data);
		List<double[]> centers = playerCenters(sl);
		if (centers.isEmpty()) centers = List.of(new double[]{0.0, 0.0});
		int per = Math.max(16, CANDIDATES / Math.max(1, centers.size()));
		for (double[] c : centers) {
			for (int i = 0; i < per; i++) {
				double dist = SPAWN_MIN_PLAYER_M + sl.random.nextDouble() * 4000.0;
				double a = sl.random.nextDouble() * Math.PI * 2.0;
				double x = c[0] + Math.cos(a) * dist;
				double z = c[1] + Math.sin(a) * dist;
				best = consider(sl, data, avoid, best, x, z);
			}
		}
		if (best != null) return best;
		for (int i = 0; i < CANDIDATES; i++) {
			double x = (sl.random.nextDouble() * 2.0 - 1.0) * PREGEN_HALF;
			double z = (sl.random.nextDouble() * 2.0 - 1.0) * PREGEN_HALF;
			best = consider(sl, data, avoid, best, x, z);
		}
		return best;
	}

	private static Candidate consider(ServerLevel sl, StrikeZoneSavedData data, List<double[]> avoid, Candidate best, double x, double z) {
		if (!inBox(x, z) || blocked(sl, x, z) || !isLand(sl, x, z)) return best;
		if (tooCloseToZone(data, x, z, null)) return best;
		double min = minDist(avoid, x, z);
		if (min < SPAWN_MIN_PLAYER_M) return best;
		if (best == null || min > best.minDist) return new Candidate(x, z, min);
		return best;
	}

	private static boolean inBox(double x, double z) {
		return Math.abs(x) <= SPAWN_BOX && Math.abs(z) <= SPAWN_BOX;
	}

	private static boolean tooCloseToZone(StrikeZoneSavedData data, double x, double z, @Nullable StrikeZoneState skip) {
		for (StrikeZoneState zone : data.zones) {
			if (zone == null || zone == skip) continue;
			double dx = x - zone.x;
			double dz = z - zone.z;
			if (dx * dx + dz * dz < SPAWN_MIN_PLAYER_M * SPAWN_MIN_PLAYER_M) return true;
		}
		return false;
	}

	private static List<double[]> playerCenters(ServerLevel sl) {
		List<double[]> out = new ArrayList<>();
		MinecraftServer server = sl.getServer();
		if (server == null) return out;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p == null || p.level() != sl) continue;
			out.add(new double[]{p.getX(), p.getZ()});
		}
		if (out.isEmpty()) out.add(new double[]{0.0, 0.0});
		return out;
	}

	private static List<double[]> avoidPoints(ServerLevel sl, StrikeZoneSavedData data) {
		List<double[]> out = new ArrayList<>();
		MinecraftServer server = sl.getServer();
		if (server != null) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (p == null || p.level() != sl) continue;
				out.add(new double[]{p.getX(), p.getZ()});
				Object ship = VS2ReflectionHelper.getShipManagingPos(sl, p.blockPosition());
				if (ship != null) {
					Vec3 sp = VS2ReflectionHelper.getShipPos(ship);
					if (sp != null) out.add(new double[]{sp.x, sp.z});
				}
				try {
					ResourceKey<Level> dim = p.getRespawnDimension();
					BlockPos bed = p.getRespawnPosition();
					if (bed != null && dim == Level.OVERWORLD) {
						out.add(new double[]{bed.getX() + 0.5, bed.getZ() + 0.5});
					}
				} catch (Throwable ignored) {}
			}
		}
		try {
			BlockPos spawn = sl.getSharedSpawnPos();
			if (spawn != null) out.add(new double[]{spawn.getX() + 0.5, spawn.getZ() + 0.5});
		} catch (Throwable ignored) {}
		try {
			AiDenyZoneStorage deny = AiDenyZoneStorage.get(sl);
			deny.forEachCenter((px, pz) -> out.add(new double[]{px, pz}));
		} catch (Throwable ignored) {}
		addTaovHomes(sl, out);
		addHarborsAndShips(sl, out);
		for (StrikeZoneState zone : data.zones) {
			if (zone != null) out.add(new double[]{zone.x, zone.z});
		}
		return out;
	}

	private static void addHarborsAndShips(ServerLevel sl, List<double[]> out) {
		try {
			var eco = com.yourname.radaraddon.economy.EconomySavedData.get(sl);
			for (var h : eco.harbors) {
				if (h == null || h.pos == null || h.dim == null || !h.dim.equals(sl.dimension())) continue;
				out.add(new double[]{h.pos.getX() + 0.5, h.pos.getZ() + 0.5});
			}
		} catch (Throwable ignored) {}
		try {
			if (!VS2ReflectionHelper.isVS2Present()) return;
			for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
				Vec3 p = VS2ReflectionHelper.getShipPos(ship);
				if (p != null) out.add(new double[]{p.x, p.z});
			}
		} catch (Throwable ignored) {}
	}

	private static void addTaovHomes(ServerLevel sl, List<double[]> out) {
		try {
			Class<?> storeClz = Class.forName("com.verr1.taov.foundation.data.TaovSafeSpotStorage");
			Object store = storeClz.getMethod("get", ServerLevel.class).invoke(null, sl);
			Object map = store.getClass().getMethod("getMap").invoke(store);
			if (map instanceof Map<?, ?> m) {
				for (Object v : m.values()) {
					if (v == null) continue;
					BlockPos pos = (BlockPos) v.getClass().getField("pos").get(v);
					if (pos != null) out.add(new double[]{pos.getX() + 0.5, pos.getZ() + 0.5});
				}
			}
		} catch (Throwable ignored) {}
		try {
			Class<?> islClz = Class.forName("com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage");
			Object store = islClz.getMethod("get", ServerLevel.class).invoke(null, sl);
			Object map = store.getClass().getMethod("getMap").invoke(store);
			if (map instanceof Map<?, ?> m) {
				for (Object v : m.values()) {
					if (v == null) continue;
					BlockPos pos = (BlockPos) v.getClass().getField("pos").get(v);
					if (pos != null) out.add(new double[]{pos.getX() + 0.5, pos.getZ() + 0.5});
				}
			}
		} catch (Throwable ignored) {}
	}

	private static double minDist(List<double[]> pts, double x, double z) {
		double min = Double.POSITIVE_INFINITY;
		if (pts.isEmpty()) return PREGEN_HALF;
		for (double[] p : pts) {
			double dx = p[0] - x;
			double dz = p[1] - z;
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d < min) min = d;
		}
		return min;
	}

	public static boolean blocked(ServerLevel sl, double x, double z) {
		int cx = Mth.floor(x) >> 4;
		int cz = Mth.floor(z) >> 4;
		if (VS2ReflectionHelper.isOfficialShipyardChunk(sl, cx, cz)) return true;
		if (VS2ReflectionHelper.isShipyardClaimChunk(sl, cx, cz)) return true;
		return AiDenyZoneStorage.isProtected(sl, BlockPos.containing(x, 64, z));
	}

	private static int surfaceY(ServerLevel sl, double x, double z) {
		int ix = Mth.floor(x);
		int iz = Mth.floor(z);
		try {
			ChunkAccess chunk = sl.getChunkSource().getChunkNow(ix >> 4, iz >> 4);
			if (chunk != null) {
				return chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, ix & 15, iz & 15);
			}
			var src = sl.getChunkSource();
			return src.getGenerator().getBaseHeight(ix, iz, Heightmap.Types.OCEAN_FLOOR_WG, sl, src.randomState());
		} catch (Throwable t) {
			return sl.getSeaLevel();
		}
	}

	private static void puffSmoke(ServerLevel sl, StrikeZoneState zone) {
		SimpleParticleType smoke = markSmokeType();
		if (smoke == null) return;
		double y0 = (Double.isFinite(zone.y) ? zone.y : sl.getSeaLevel()) + 2.0;
		Vec3 at = new Vec3(zone.x, y0, zone.z);
		double r2 = 512.0 * 512.0;
		for (int i = 0; i < 2; i++) {
			double ox = Mth.nextDouble(sl.random, -2.4, 2.4);
			double oz = Mth.nextDouble(sl.random, -2.4, 2.4);
			double oy = Mth.nextDouble(sl.random, 0.4, 10.0);
			double vx = Mth.nextDouble(sl.random, -0.95, 0.95);
			double vy = Mth.nextDouble(sl.random, 2.4, 3.6);
			double vz = Mth.nextDouble(sl.random, -0.95, 0.95);
			for (ServerPlayer p : sl.players()) {
				if (p.distanceToSqr(at) > r2) continue;
				// count 0: (vx, vy, vz) is the velocity times the last argument; 0.0 sent every puff out motionless and the plumes piled up into one blob (10-24)
				sl.sendParticles(p, smoke, true, zone.x + ox, y0 + oy, zone.z + oz, 0, vx, vy, vz, 1.0);
			}
		}
	}

	private static SimpleParticleType markSmokeType() {
		try {
			ParticleType<?> t = ForgeRegistries.PARTICLE_TYPES.getValue(
					new ResourceLocation("radaraddon", "firesurpportsmoke_1"));
			return t instanceof SimpleParticleType p ? p : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static void endAll(ServerLevel sl, StrikeZoneSavedData data, boolean talk) {
		List<StrikeZoneState> copy = new ArrayList<>(data.zones);
		for (StrikeZoneState zone : copy) {
			if (zone != null && zone.campaign()) continue;   // campaign strike nodes live with the campaign, not this toggle
			endZone(sl, data, zone, false, talk);
		}
		try {
			StrikeInterceptOps.cleanupAll(sl);
		} catch (Throwable ignored) {}
	}

	private static void endZone(ServerLevel sl, StrikeZoneSavedData data, StrikeZoneState zone, boolean destroyed) {
		endZone(sl, data, zone, destroyed, true);
	}

	private static void endZone(ServerLevel sl, StrikeZoneSavedData data, StrikeZoneState zone, boolean destroyed, boolean talk) {
		if (zone == null) return;
		List<Long> ids = new ArrayList<>(zone.interceptIds);
		Map<UUID, Float> share = new LinkedHashMapSnapshot(zone.damage);
		float dealt = 0f;
		for (float v : share.values()) dealt += v;
		data.zones.remove(zone);
		if (!zone.campaign()) data.nextSpawnTick = sl.getGameTime() + cooldown(sl);
		data.setDirty();
		try {
			StrikeInterceptOps.cleanup(sl, ids);
		} catch (Throwable ignored) {}
		if (zone.campaign() && destroyed) com.yourname.radaraddon.campaign.CampaignStrikeLink.destroyed(sl, zone.campaignNode);
		if (talk) {
			if (destroyed && dealt > 0.01f) {
				pay(sl, share, dealt);
				announce(sl.getServer(), zone.campaign() ? "§a敌方打击节点已摧毁，按伤害分成绿宝石券与研发点。" : "§a空袭战区已摧毁，按伤害分成绿宝石券与研发点。");
			} else {
				announce(sl.getServer(), "§7空袭战区超时消失。");
			}
		}
		sync(sl, data);
	}

	private static void endStandalone(ServerLevel sl, StrikeZoneSavedData data) {
		for (StrikeZoneState zone : new ArrayList<>(data.zones)) if (zone != null && !zone.campaign()) endZone(sl, data, zone, false, false);
	}

	/* ---- campaign strike nodes ---- */
	public static void beginCampaignZone(ServerLevel sl, int node, double x, double z) {
		if (sl == null || node < 0 || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		if (data.zones.stream().anyMatch(o -> o != null && o.campaignNode == node)) return;
		long next = data.nextSpawnTick;
		StrikeZoneState zone = beginZone(sl, data, sl.getGameTime(), x, z, 0f);
		zone.campaignNode = node;
		data.nextSpawnTick = next;          // a campaign node is not a standalone spawn
		data.setDirty();
	}

	public static boolean campaignZoneAlive(ServerLevel sl, int node) {
		if (sl == null) return false;
		for (StrikeZoneState z : StrikeZoneSavedData.get(sl).zones) if (z != null && z.campaignNode == node && z.hp > 0f) return true;
		return false;
	}

	/** Hit points left of a campaign zone, 0..1, or -1 when it has none (gone or never started). */
	public static float campaignZoneHp(ServerLevel sl, int node) {
		if (sl == null) return -1f;
		for (StrikeZoneState z : StrikeZoneSavedData.get(sl).zones)
			if (z != null && z.campaignNode == node && z.hp > 0f) return z.maxHp > 0f ? Mth.clamp(z.hp / z.maxHp, 0f, 1f) : 1f;
		return -1f;
	}

	/** Remove a campaign zone without payout (node relocated or campaign reset). */
	public static void endCampaignZone(ServerLevel sl, int node) {
		if (sl == null) return;
		StrikeZoneSavedData data = StrikeZoneSavedData.get(sl);
		for (StrikeZoneState z : new ArrayList<>(data.zones)) if (z != null && z.campaignNode == node) endZone(sl, data, z, false, false);
	}

	private static int cooldown(ServerLevel sl) {
		int span = COOLDOWN_MAX_TICKS - COOLDOWN_MIN_TICKS;
		return COOLDOWN_MIN_TICKS + sl.random.nextInt(Math.max(1, span + 1));
	}

	private static void pay(ServerLevel sl, Map<UUID, Float> share, float dealt) {
		List<Map.Entry<UUID, Float>> rows = new ArrayList<>(share.entrySet());
		rows.sort(Comparator.<Map.Entry<UUID, Float>>comparingDouble(e -> e.getValue()).reversed());
		int chequeLeft = CHEQUE_POOL;
		int rpLeft = RP_POOL;
		for (int i = 0; i < rows.size(); i++) {
			Map.Entry<UUID, Float> e = rows.get(i);
			double frac = e.getValue() / (double) dealt;
			int chequeBase = i == rows.size() - 1 ? chequeLeft : (int) Math.floor(CHEQUE_POOL * frac);
			int rpBase = i == rows.size() - 1 ? rpLeft : (int) Math.floor(RP_POOL * frac);
			chequeLeft -= chequeBase;
			rpLeft -= rpBase;
			ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
			float mul = rewardMul(sl, p);
			int cheque = (int) Math.floor(chequeBase * mul);
			int rp = (int) Math.floor(rpBase * mul);
			if (p == null) continue;
			if (cheque > 0) ChequeCurrency.giveChequePoints(p, cheque);
			if (rp > 0) TaovFactionBridge.giveResearchPoints(p, rp);
			p.sendSystemMessage(Component.literal(String.format(
					"§e战区分成：§a%d 券 §b%d 研发点 §7(伤害 %.0f ×%.2f)", cheque, rp, e.getValue(), mul)));
		}
	}

	public static void sync(ServerLevel sl, StrikeZoneSavedData data) {
		if (com.yourname.radaraddon.eventplatform.EventPlatform.continent(sl)) return;
		if (sl.getServer() == null) return;
		RadarAddonNetwork.sendToAllPlayers(new StrikeZoneSyncPacket(
				data.snaps(sl.getGameTime()), BomberRaidOps.snap(sl)));
	}

	private static void announce(MinecraftServer server, String msg) {
		if (server == null || msg == null) return;
		server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
	}

	private static final class Candidate {
		final double x;
		final double z;
		final double minDist;

		Candidate(double x, double z, double minDist) {
			this.x = x;
			this.z = z;
			this.minDist = minDist;
		}
	}

	private static final class LinkedHashMapSnapshot extends java.util.LinkedHashMap<UUID, Float> {
		LinkedHashMapSnapshot(Map<UUID, Float> src) {
			super(src);
		}
	}
}
