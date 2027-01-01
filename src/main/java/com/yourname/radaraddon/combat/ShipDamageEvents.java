package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 把已合并的船体损伤在心跳末尾发出。只通知，不改伤害数字。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipDamageEvents {
	private static final ThreadLocal<Boolean> FLUSHING = ThreadLocal.withInitial(() -> Boolean.FALSE);
	private static final String HOST_SHIP = "radaraddon_host_ship";

	private ShipDamageEvents() {
	}

	public static void mass(ServerLevel level, long targetShipId, @Nullable Entity source, double amount) {
		note(level, targetShipId, source, ShipDamageKind.MASS_FRACTION, amount);
	}

	/** 破坏服务每批按船汇总实际打碎的方块后调用。 */
	public static void blocks(ServerLevel level, long targetShipId, @Nullable Entity source, double blockCount) {
		note(level, targetShipId, source, ShipDamageKind.BLOCKS, blockCount);
	}

	/** Same, with the launching ship the destruction job remembered (the round itself is gone by now). */
	public static void blocks(ServerLevel level, long targetShipId, @Nullable Entity source, double blockCount, long launchShip) {
		blocks(level, targetShipId, source, blockCount, launchShip, false);
	}

	public static void blocks(ServerLevel level, long targetShipId, @Nullable Entity source, double blockCount,
			long launchShip, boolean airframeSettled) {
		note(level, targetShipId, source, ShipDamageKind.BLOCKS, blockCount, airframeSettled);
		if (launchShipOf(source) == 0L) noteLaunch(level, targetShipId, launchShip);
	}

	/**
	 * Ship that launched this round: the AI host tag or the rack launch tag (player racks set only the latter). Kept beside
	 * the ledger, not in ShipDamageEvent.attackerShipId, whose meaning insurance claims rely on.
	 */
	public static long launchShipOf(@Nullable Entity source) {
		if (source == null) return 0L;
		try {
			long host = source.getPersistentData().getLong(HOST_SHIP);
			return host > 0L ? host : Math.max(0L, com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(source));
		} catch (Throwable t) {
			return 0L;
		}
	}

	/** {launch ship, game time} of the last round that hit each ship. */
	private static final java.util.Map<Long, ShipLaunchNote> RECENT_LAUNCH = new java.util.concurrent.ConcurrentHashMap<>();

	private static void noteLaunch(ServerLevel level, long targetShipId, long launchShip) {
		if (launchShip <= 0L || targetShipId <= 0L || launchShip == targetShipId) return;
		long tick = time(level);
		if (RECENT_LAUNCH.size() > 4096) RECENT_LAUNCH.values().removeIf(r -> tick - r.tick() > 200L);
		RECENT_LAUNCH.put(targetShipId, new ShipLaunchNote(launchShip, tick, level.dimension()));
	}

	/** Retaliation must not inherit a previous hit's two-second kill credit. */
	public static long launchAtHit(ServerLevel level, long target, long tick) {
		ShipLaunchNote r = RECENT_LAUNCH.get(target);
		return r != null && r.tick() == tick && r.dimension().equals(level.dimension()) ? r.ship() : 0L;
	}

	/** The ship whose round hit this ship within the last 2 s (0 if none): kill credit for rack rounds with no player owner. */
	public static long recentLaunchShip(long targetShipId, long gameTime) {
		ShipLaunchNote r = RECENT_LAUNCH.get(targetShipId);
		return r != null && gameTime - r.tick() <= 40L && gameTime >= r.tick() ? r.ship() : 0L;
	}

	public static void sink(ServerLevel level, long targetShipId, @Nullable Entity source, double amount) {
		note(level, targetShipId, source, ShipDamageKind.SINK, amount > 0.0 ? amount : 0.0);
		lost(level, targetShipId, ShipLostReason.SUNK);
	}

	public static void discarded(ServerLevel level, long targetShipId) {
		lost(level, targetShipId, ShipLostReason.DISCARDED);
	}

	public static void lost(ServerLevel level, long targetShipId, ShipLostReason reason) {
		if (!live(level) || targetShipId <= 0L) return;
		long tick = time(level);
		if (tick < 0L) return;
		ShipDamageLedger.lost(world(level), tick, targetShipId, reason);
	}

	public static long attackerShip(ServerLevel level, @Nullable Entity source) {
		if (source == null) return 0L;
		// A projectile's owner, or the shooter itself when the munition was already gone (destruction jobs).
		Entity owner = source instanceof Projectile ? ownerOf(source) : source;
		long ownerShip = shipOf(level, owner);
		long launchShip = 0L;
		try {
			launchShip = source.getPersistentData().getLong(HOST_SHIP);
		} catch (Throwable ignored) {
		}
		return ShipDamageAttacker.resolve(ownerShip, launchShip);
	}

	public static void flush(ServerLevel level) {
		if (!live(level) || Boolean.TRUE.equals(FLUSHING.get())) return;
		FLUSHING.set(Boolean.TRUE);
		try {
			String world = world(level);
			for (ShipDamageNote note : ShipDamageLedger.drainDamage(world)) {
				try {
					MinecraftForge.EVENT_BUS.post(new ShipDamageEvent(level, note.targetShipId, note.attackerShipId,
							player(level, note.playerId), note.sourceType, note.kind, note.amount, note.tick, note.airframeAmount));
				} catch (Throwable t) {
					RadarAddonMod.LOGGER.warn("船体损伤事件失败 ship={}: {}", note.targetShipId, t.toString());
				}
			}
			for (ShipLostNote note : ShipDamageLedger.drainLost(world)) {
				try {
					MinecraftForge.EVENT_BUS.post(new ShipLostEvent(level, note.targetShipId, note.reason,
							note.attackerShipId, note.tick));
				} catch (Throwable t) {
					RadarAddonMod.LOGGER.warn("船体丢失事件失败 ship={}: {}", note.targetShipId, t.toString());
				}
			}
		} finally {
			FLUSHING.set(Boolean.FALSE);
		}
	}

	@SubscribeEvent
	public static void onTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
		flush(level);
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) ShipDamageLedger.clearWorld(world(level));
	}

	@SubscribeEvent
	public static void onStop(ServerStoppedEvent event) {
		ShipDamageLedger.clearAll();
        RECENT_LAUNCH.clear();
	}

	private static void note(ServerLevel level, long targetShipId, @Nullable Entity source, ShipDamageKind kind, double amount) {
		boolean settled = kind == ShipDamageKind.MASS_FRACTION && source != null && live(level)
				&& com.yourname.radaraddon.destruction.WeaponDestructionService.airframeSettled(level, source, targetShipId);
		note(level, targetShipId, source, kind, amount, settled);
	}

	private static void note(ServerLevel level, long targetShipId, @Nullable Entity source, ShipDamageKind kind,
			double amount, boolean airframeSettled) {
		if (!live(level) || targetShipId <= 0L) return;
		long tick = time(level);
		if (tick < 0L) return;
		noteLaunch(level, targetShipId, launchShipOf(source));
		ShipDamageLedger.note(world(level), tick, targetShipId, attackerShip(level, source), playerId(source),
				typeOf(source), kind, amount, airframeSettled);
	}

	private static boolean live(@Nullable ServerLevel level) {
		return level != null && !level.isClientSide();
	}

	private static long time(ServerLevel level) {
		try {
			return level.getGameTime();
		} catch (Throwable t) {
			return -1L;
		}
	}

	private static String world(ServerLevel level) {
		try {
			return level.dimension().location().toString();
		} catch (Throwable t) {
			return "level-" + System.identityHashCode(level);
		}
	}

	@Nullable
	private static Entity ownerOf(Entity source) {
		if (!(source instanceof Projectile projectile)) return null;
		try {
			return projectile.getOwner();
		} catch (Throwable t) {
			return null;
		}
	}

	private static long shipOf(ServerLevel level, @Nullable Entity entity) {
		if (entity == null) return 0L;
		try {
			long host = entity.getPersistentData().getLong(HOST_SHIP);
			if (host > 0L) return host;
		} catch (Throwable ignored) {
		}
		try {
			long id = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, entity.blockPosition()));
			return id > 0L ? id : 0L;
		} catch (Throwable t) {
			return 0L;
		}
	}

	private static String playerId(@Nullable Entity source) {
		ServerPlayer player = playerEntity(source);
		if (player == null) return "";
		try {
			return player.getUUID().toString();
		} catch (Throwable t) {
			return "";
		}
	}

	@Nullable
	private static ServerPlayer playerEntity(@Nullable Entity source) {
		if (source == null) return null;
		Entity owner = ownerOf(source);
		if (owner instanceof ServerPlayer player) return player;
		if (source instanceof ServerPlayer player) return player;
		return null;
	}

	private static String typeOf(@Nullable Entity source) {
		if (source == null) return "";
		try {
			Object key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(source.getType());
			return key == null ? source.getClass().getSimpleName() : key.toString();
		} catch (Throwable t) {
			return source.getClass().getSimpleName();
		}
	}

	@Nullable
	private static ServerPlayer player(ServerLevel level, String id) {
		if (id == null || id.isEmpty() || level.getServer() == null) return null;
		try {
			return level.getServer().getPlayerList().getPlayer(UUID.fromString(id));
		} catch (Throwable t) {
			return null;
		}
	}
}
