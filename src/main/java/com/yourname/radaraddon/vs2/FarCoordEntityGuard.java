package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.AiPilotMove;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 专用服 2026-09-05 15:14：Create {@code seat} 停在船坞（约 -2.8e7）tick 时
 * {@code getBlockState} 强制生成主世界区块，C2ME Aquifer 下标溢出崩服。
 * 乘客 {@code GX_guxiang} 的 VS 世界坐标已炸到 1e16。
 * <p>
 * 不写内部类。假世界直接跳过。未加载船坞块不准去 {@code getBlockState}。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FarCoordEntityGuard {

	/** 超过这个 |XZ|/|Y| 视为 VS 变换炸掉，不是合法船坞。 */
	public static final double TRANSFORM_KILL = 40_000_000.0;
	public static final double Y_KILL = 1_000_000.0;
	private static final Map<UUID, Long> LAST_RESCUE_MS = new ConcurrentHashMap<>();
	private static final long RESCUE_LOG_MS = 5_000L;
	private static volatile long lastSkipLogMs;
	private static volatile long lastDiscardLogMs;
	private static volatile long lastGenLogMs;
	private static volatile Field ownerIdField;

	private FarCoordEntityGuard() {}

	public static boolean isLethalWorldPos(double x, double y, double z) {
		return !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
				|| Math.abs(x) >= TRANSFORM_KILL
				|| Math.abs(z) >= TRANSFORM_KILL
				|| Math.abs(y) >= Y_KILL;
	}

	/** 船坞约 2.8e7，仍低于 {@link #TRANSFORM_KILL}；只拦变换炸掉的 4e7+。 */
	public static boolean isLethalBlockXZ(double x, double z) {
		return !Double.isFinite(x) || !Double.isFinite(z)
				|| Math.abs(x) >= TRANSFORM_KILL
				|| Math.abs(z) >= TRANSFORM_KILL;
	}

	public static boolean isLethalChunk(int cx, int cz) {
		return isLethalBlockXZ((long) cx << 4, (long) cz << 4);
	}

	public static boolean isLethalChunk(ChunkPos pos) {
		return pos != null && isLethalChunk(pos.x, pos.z);
	}

	/**
	 * 专用服 2026-09-19 09:38：{@code BuriedTreasure} 在炸裂坐标
	 * {@code getBaseHeight} → C2ME Aquifer 下标溢出。结构阶段直接跳过。
	 */
	public static boolean skipStructureGen(ChunkAccess chunk) {
		if (chunk == null) {
			return false;
		}
		ChunkPos pos = chunk.getPos();
		if (!isLethalChunk(pos)) {
			return false;
		}
		logSkipGen("structures", pos);
		return true;
	}

	/** {@code NoiseBasedChunkGenerator.getBaseHeight} / {@code fillFromNoise}。 */
	public static boolean skipHeightSample(int x, int z) {
		if (!isLethalBlockXZ(x, z)) {
			return false;
		}
		logSkipGen("height", x >> 4, z >> 4);
		return true;
	}

	public static boolean skipNoiseFill(ChunkAccess chunk) {
		if (chunk == null) {
			return false;
		}
		ChunkPos pos = chunk.getPos();
		if (!isLethalChunk(pos)) {
			return false;
		}
		logSkipGen("noise", pos);
		return true;
	}

	/**
	 * 登陆/VS 票会在救援前按炸裂坐标 {@code addRegionTicket}，C2ME 异步生成随后崩服。
	 */
	public static boolean blockChunkTicket(ChunkPos pos) {
		if (!isLethalChunk(pos)) {
			return false;
		}
		logSkipGen("ticket", pos);
		return true;
	}

	/**
	 * @return true 则跳过原版 {@code guardEntityTick}，避免未加载船坞块去生成 Aquifer
	 */
	public static boolean interceptTick(Level level, Entity entity) {
		try {
			if (level == null || entity == null || entity.isRemoved()) {
				return false;
			}
			if (level.isClientSide() || !(level instanceof ServerLevel sl)) {
				return false;
			}
			if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
				return false;
			}

			boolean lethalSelf = isLethalWorldPos(entity.getX(), entity.getY(), entity.getZ());
			boolean fake = isForgeFakePlayer(entity);
			boolean lethalShip = fake && shipTransformLethal(sl, entity);
			if (lethalSelf || lethalShip) {
				if (fake) {
					discardFake(entity);
					return true;
				}
				rescueIfPlayer(entity);
			}
			List<Entity> riders = new ArrayList<>(entity.getPassengers());
			boolean lethalRider = false;
			for (Entity rider : riders) {
				if (rider != null && isLethalWorldPos(rider.getX(), rider.getY(), rider.getZ())) {
					lethalRider = true;
					rescueIfPlayer(rider);
				}
			}
			if (lethalSelf) {
				return true;
			}

			if (isIndustryLeftoverContraption(entity)) {
				try {
					entity.discard();
				} catch (Throwable ignored) {
				}
				return true;
			}

			if (!VS2ShipOps.looksLikeShipyardCoord(entity.position())) {
				if (fake && aiPilotOverUnloaded(sl, entity)) return true;
				return lethalRider;
			}
			int cx = (int) Math.floor(entity.getX()) >> 4;
			int cz = (int) Math.floor(entity.getZ()) >> 4;
			if (sl.getChunkSource().getChunkNow(cx, cz) != null) {
				return lethalRider;
			}
			if (isCreateSeat(entity) && !entity.isVehicle()) {
				try {
					entity.discard();
				} catch (RuntimeException ignored) {
				}
			}
			logSkip(entity);
			return true;
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[FarCoord] interceptTick failed", t);
			return false;
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.START) {
			return;
		}
		MinecraftServer server = event.getServer();
		if (server == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player == null || !isLethalWorldPos(player.getX(), player.getY(), player.getZ())) {
				continue;
			}
			if (isForgeFakePlayer(player)) {
				discardFake(player);
			} else {
				rescuePlayer(player);
			}
		}
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player
				&& isLethalWorldPos(player.getX(), player.getY(), player.getZ())) {
			rescuePlayer(player);
		}
	}

	public static void rescueIfPlayer(Entity entity) {
		if (entity instanceof ServerPlayer player && !isForgeFakePlayer(player)) {
			rescuePlayer(player);
		}
	}

	/**
	 * {@code ServerChunkCache.move} 安全网：假玩家已 {@code teleportTo} 炸裂坐标后，
	 * 禁止再按该点生成区块（C2ME Aquifer 下标溢出）。
	 */
	public static boolean blockChunkMove(ServerPlayer player) {
		if (player == null) {
			return false;
		}
		try {
			if (!isLethalWorldPos(player.getX(), player.getY(), player.getZ())) {
				return false;
			}
			if (isForgeFakePlayer(player)) {
				discardFake(player);
				return true;
			}
			rescuePlayer(player);
			return true;
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[FarCoord] blockChunkMove failed", t);
			return false;
		}
	}

	public static boolean isForgeFakePlayer(Entity entity) {
		if (entity == null) {
			return false;
		}
		if (entity instanceof FakePlayer) {
			return true;
		}
		String n = entity.getClass().getName();
		return n.contains("FakePlayer") || n.contains("BoundFakePlayer");
	}

	public static void rescuePlayer(ServerPlayer player) {
		if (player == null || player.isRemoved() || isForgeFakePlayer(player)) {
			return;
		}
		double ox = player.getX();
		double oy = player.getY();
		double oz = player.getZ();
		Entity vehicle = player.getVehicle();
		try {
			player.stopRiding();
		} catch (Throwable ignored) {
		}
		try {
			player.ejectPassengers();
		} catch (Throwable ignored) {
		}

		ServerLevel dest = player.server.getLevel(Level.OVERWORLD);
		if (dest == null) {
			dest = player.serverLevel();
		}
		Vec3 target = tryShipWorld(dest, vehicle);
		if (target == null || !VS2ShipOps.isReasonableWorldPos(target) || isLethalWorldPos(target.x, target.y, target.z)) {
			BlockPos spawn = dest.getSharedSpawnPos();
			target = new Vec3(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
		}
		try {
			player.teleportTo(dest, target.x, target.y, target.z, player.getYRot(), player.getXRot());
			player.setDeltaMovement(Vec3.ZERO);
			player.fallDistance = 0f;
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[FarCoord] teleport failed for {}", player.getGameProfile().getName(), t);
			return;
		}
		long now = System.currentTimeMillis();
		Long prev = LAST_RESCUE_MS.put(player.getUUID(), now);
		if (prev == null || now - prev >= RESCUE_LOG_MS) {
			RadarAddonMod.LOGGER.warn(
					"[FarCoord] rescued {} from [{}, {}, {}] -> [{}, {}, {}]",
					player.getGameProfile().getName(),
					ox, oy, oz,
					target.x, target.y, target.z);
			player.displayClientMessage(
					Component.literal("§e坐标异常，已送回安全位置（座椅/舰体变换炸掉）"),
					false);
		}
	}

	private static Vec3 tryShipWorld(ServerLevel level, Entity vehicle) {
		if (vehicle == null || level == null) {
			return null;
		}
		if (!VS2ShipOps.looksLikeShipyardCoord(vehicle.position())) {
			Vec3 p = vehicle.position();
			return VS2ShipOps.isReasonableWorldPos(p) ? p : null;
		}
		try {
			BlockPos at = BlockPos.containing(vehicle.getX(), vehicle.getY(), vehicle.getZ());
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, at);
			if (ship == null) {
				return null;
			}
			return VS2ReflectionHelper.shipyardPosToWorld(ship, vehicle.getX(), vehicle.getY(), vehicle.getZ());
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static boolean isCreateSeat(Entity entity) {
		ResourceLocation id = EntityType.getKey(entity.getType());
		return id != null && "create".equals(id.getNamespace()) && "seat".equals(id.getPath());
	}

	/** 工业维残留 Create 静止组装件：contraption 已空，tick 会 NPE。只拦 Controlled，不拦僚机 Oriented。 */
	private static boolean isIndustryLeftoverContraption(Entity entity) {
		if (entity == null || entity.level() == null) {
			return false;
		}
		try {
			if (!"radaraddon:industry".equals(entity.level().dimension().location().toString())) {
				return false;
			}
			if (!entity.getClass().getName().contains("ControlledContraptionEntity")) {
				return false;
			}
			Method m = entity.getClass().getMethod("getContraption");
			return m.invoke(entity) == null;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean shipTransformLethal(ServerLevel sl, Entity entity) {
		try {
			long id = ownerShipId(entity);
			if (id <= 0L) {
				return false;
			}
			Object ship = VS2ReflectionHelper.getShipById(sl, id);
			if (ship == null) {
				return false;
			}
			Vec3 p = VS2ReflectionHelper.getRawPositionInWorld(ship);
			return p != null && isLethalWorldPos(p.x, p.y, p.z);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static long ownerShipId(Entity entity) {
		Field cached = ownerIdField;
		if (cached != null && cached.getDeclaringClass().isInstance(entity)) {
			try {
				Object v = cached.get(entity);
				if (v instanceof Number n) {
					return n.longValue();
				}
			} catch (Throwable ignored) {
				return 0L;
			}
		}
		Class<?> c = entity.getClass();
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField("ownerId");
				f.setAccessible(true);
				ownerIdField = f;
				Object v = f.get(entity);
				if (v instanceof Number n) {
					return n.longValue();
				}
				return 0L;
			} catch (NoSuchFieldException ignored) {
				c = c.getSuperclass();
			} catch (Throwable ignored) {
				return 0L;
			}
		}
		return 0L;
	}

	/** Fake players handled recently: TAOV's AiBoundFakePlayer stays parked at y=-999857 after dump(), so it was
	 *  dumped again every tick (6.8k throttled log lines in the 10-20 server logs). Once per 30 s per UUID. */
	private static final java.util.Map<java.util.UUID, Long> FAKE_HANDLED = new java.util.concurrent.ConcurrentHashMap<>();

	private static void discardFake(Entity entity) {
		if (entity == null || entity.isRemoved()) {
			return;
		}
		long seen = System.currentTimeMillis();
		Long prior = FAKE_HANDLED.get(entity.getUUID());
		if (prior != null && seen - prior < 30_000L) {
			return;
		}
		if (FAKE_HANDLED.size() > 512) FAKE_HANDLED.clear();
		FAKE_HANDLED.put(entity.getUUID(), seen);
		double x = entity.getX();
		double y = entity.getY();
		double z = entity.getZ();
		String kind = entity.getClass().getSimpleName();
		// #region agent log
		try {
			long shipId = ownerShipId(entity);
			Vec3 shipPos = null;
			if (entity.level() instanceof ServerLevel sl && shipId > 0L) {
				Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
				if (ship != null) {
					shipPos = VS2ReflectionHelper.getRawPositionInWorld(ship);
				}
			}
			com.yourname.radaraddon.debug.SessionCrashProbe.emit("C", "FarCoordEntityGuard.discardFake", "discard-fake",
					"{\"kind\":\"" + com.yourname.radaraddon.debug.SessionCrashProbe.esc(kind)
							+ "\",\"x\":" + x + ",\"y\":" + y + ",\"z\":" + z
							+ ",\"lethalSelf\":" + isLethalWorldPos(x, y, z)
							+ ",\"shipId\":" + shipId
							+ ",\"shipX\":" + (shipPos == null ? "null" : shipPos.x)
							+ ",\"shipY\":" + (shipPos == null ? "null" : shipPos.y)
							+ ",\"shipZ\":" + (shipPos == null ? "null" : shipPos.z)
							+ ",\"shipPresent\":" + (shipPos != null) + "}");
		} catch (Throwable ignored) {
		}
		// #endregion
		try {
			Method dump = entity.getClass().getMethod("dump");
			dump.invoke(entity);
		} catch (Throwable ignored) {
			try {
				entity.discard();
			} catch (Throwable ignored2) {
			}
		}
		long now = System.currentTimeMillis();
		if (now - lastDiscardLogMs < 4_000L) {
			return;
		}
		lastDiscardLogMs = now;
		RadarAddonMod.LOGGER.warn(
				"[FarCoord] discarded {} at [{}, {}, {}] (lethal ship transform / fake player)",
				kind, x, y, z);
	}

	/**
	 * TAOV's AiBoundFakePlayer is teleported onto its hull every tick and ticked like a player; over a chunk that is not loaded yet that
	 * tick loads and generates it on the server thread (10-24 hitch: AiBoundFakePlayer.tick 21 % of the server, waiting in
	 * beforeAwaitChunk on fluid post-processing). The legacy 3x3 check covers only the old position and
	 * can strand a pilot there, freezing its cleanup counter. Keep it as a fallback if the destination
	 * hook or TAOV version is unverified. Hazardous coordinates and the shipyard guard still take precedence.
	 */
	private static boolean aiPilotOverUnloaded(ServerLevel sl, Entity entity) {
		if (!entity.getClass().getSimpleName().equals("AiBoundFakePlayer")) return false;
		if (entity instanceof ServerPlayer pilot && AiPilotMove.followsHull(sl, pilot)) return false;
		int cx = (int) Math.floor(entity.getX()) >> 4, cz = (int) Math.floor(entity.getZ()) >> 4;
		var src = sl.getChunkSource();
		for (int x = cx - 1; x <= cx + 1; x++)
			for (int z = cz - 1; z <= cz + 1; z++)
				if (src.getChunkNow(x, z) == null) {
					pilotSkips++;
					long now = System.currentTimeMillis();
					if (now - lastPilotLogMs >= 60_000L) {
						lastPilotLogMs = now;
						RadarAddonMod.LOGGER.info("[FarCoord] skipped {} TAOV AI pilot ticks over unloaded chunks (last at chunk [{}, {}])", pilotSkips, x, z);
						pilotSkips = 0;
					}
					return true;
				}
		return false;
	}
	private static long pilotSkips, lastPilotLogMs;

	private static void logSkip(Entity entity) {
		long now = System.currentTimeMillis();
		if (now - lastSkipLogMs < 4_000L) {
			return;
		}
		lastSkipLogMs = now;
		RadarAddonMod.LOGGER.warn(
				"[FarCoord] skip tick {} at [{}, {}, {}] (unloaded shipyard, no vanilla gen)",
				entity.getType().toShortString(),
				entity.getX(), entity.getY(), entity.getZ());
	}

	private static void logSkipGen(String kind, ChunkPos pos) {
		if (pos == null) {
			return;
		}
		logSkipGen(kind, pos.x, pos.z);
	}

	private static void logSkipGen(String kind, int cx, int cz) {
		long now = System.currentTimeMillis();
		if (now - lastGenLogMs < 4_000L) {
			return;
		}
		lastGenLogMs = now;
		RadarAddonMod.LOGGER.warn(
				"[FarCoord] skip vanilla {} at chunk [{}, {}] (lethal worldgen, no Aquifer)",
				kind, cx, cz);
	}
}
