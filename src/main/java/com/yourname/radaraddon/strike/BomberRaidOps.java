package com.yourname.radaraddon.strike;

import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;
import com.yourname.radaraddon.harbor.AiDenyZoneStorage;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.shipyard.ShipYardConfig;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 攻击轰炸机编队：远处虚拟直线飞，玩家靠近才刷 4 架 il-28 菱形。
 * 只向前飞 + 尾炮。主世界同时 1 队。顶层类，禁止内部 record。
 */
public final class BomberRaidOps {

	public static final String TEAM = "radaraddon_raid";
	public static final int PLANE_N = 4;
	public static final int CHEQUE = 250;
	public static final int RP = 15;
	public static final double SPEED_MPS = 32.0;
	public static final double MAX_FLIGHT = 20000.0;
	public static final double SPAWN_RANGE = 880.0;
	public static final double DESPAWN_RANGE = 1400.0;
	public static final double SPAWN_BOX = 20000.0;
	public static final double SPAWN_MIN_PLAYER = 5000.0;
	public static final double CRUISE_Y = 200.0;
	public static final double SPACING = 50.0;
	public static final int SYNC_INTERVAL = 10;
	public static final int FIRST_DELAY_TICKS = 2 * 60 * 20;
	public static final int COOL_MIN = 8 * 60 * 20;
	public static final int COOL_MAX = 15 * 60 * 20;
	public static final int DRAIN_GAP = 20;
	public static final int GRACE = 40;
	private static final double POS_JUMP = 2500.0;

	private static final double[] ALONG = {50.0, 0.0, 0.0, -50.0};
	private static final double[] LAT = {0.0, -50.0, 50.0, 0.0};

	private static long poolAt;
	private static AIVehicleUnit cachedUnit;

	private BomberRaidOps() {
	}

	public static void tick(ServerLevel sl) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (sl.dimension() != Level.OVERWORLD) {
			return;
		}
		BomberRaidSavedData data = BomberRaidSavedData.get(sl);
		long now = sl.getGameTime();
		boolean on = StrikeZoneOps.isEnabled(sl);
		// Campaign on: bombers and interceptors are run by the campaign; a standalone raid in progress stands down.
		if (on && data.raid != null && com.yourname.radaraddon.campaign.CampaignRuntime.enabled(sl)) {
			endRaid(sl, data, false, "campaign");
			return;
		}
		if (!on) {
			if (data.raid != null) {
				endRaid(sl, data, false, "off");
			} else if (now % SYNC_INTERVAL == 0L) {
				StrikeZoneOps.sync(sl, StrikeZoneSavedData.get(sl));
			}
			return;
		}
		if (data.raid != null) {
			step(sl, data, now);
		} else if (!com.yourname.radaraddon.campaign.CampaignRuntime.enabled(sl) && now >= data.nextSpawnTick && now % 20L == 0L) {
			trySpawn(sl, data, now);
		}
		if (data.nextSpawnTick == 0L) {
			data.nextSpawnTick = now + FIRST_DELAY_TICKS;
			data.setDirty();
		}
	}

	public static boolean isMember(long shipId) {
		if (shipId <= 0L) {
			return false;
		}
		try {
			var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
			if (server == null) {
				return false;
			}
			ServerLevel sl = server.overworld();
			if (sl == null) {
				return false;
			}
			BomberRaidState raid = BomberRaidSavedData.get(sl).raid;
			if (raid == null) {
				return false;
			}
			for (BomberRaidPlane p : raid.planes) {
				if (p != null && p.alive && p.shipId == shipId) {
					return true;
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	public static void steer(ServerLevel sl, Object ship, long myId) {
		if (sl == null || ship == null || myId <= 0L) {
			return;
		}
		BomberRaidState raid = BomberRaidSavedData.get(sl).raid;
		if (raid == null) {
			return;
		}
		double rad = Math.toRadians(raid.yawDeg);
		double hx = -Math.sin(rad);
		double hz = Math.cos(rad);
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		double dy = 0.0;
		if (pos != null) {
			double wantY = raid.cy;
			if (pos.y < wantY - 8.0) {
				dy = 0.12;
			} else if (pos.y > wantY + 16.0) {
				dy = -0.08;
			}
		}
		TaovAirFlightBridge.tickTakeover(sl, ship, com.yourname.radaraddon.compat.taov.TaovPilotOwner.BOMBER_RAID, hx, dy, hz, SPEED_MPS);
	}

	public static void noteHit(ServerLevel sl, long shipId, @Nullable Entity source) {
		if (sl == null || shipId <= 0L) {
			return;
		}
		BomberRaidSavedData data = BomberRaidSavedData.get(sl);
		BomberRaidState raid = data.raid;
		if (raid == null || !raid.live) {
			return;
		}
		BomberRaidPlane plane = byShip(raid, shipId);
		if (plane == null || !plane.alive) {
			return;
		}
		UUID who = ownerUuid(source);
		ServerPlayer listed = realPlayer(sl, who);
		if (listed == null) {
			double hx = plane.x;
			double hz = plane.z;
			if (source != null && Math.hypot(source.getX(), source.getZ()) > 256.0) {
				hx = source.getX();
				hz = source.getZ();
			} else if (Math.hypot(hx, hz) < 256.0) {
				hx = raid.cx;
				hz = raid.cz;
			}
			listed = nearestPlayer(sl, hx, hz, DESPAWN_RANGE);
		}
		if (listed == null) {
			return;
		}
		plane.lastHit = listed.getUUID();
		data.setDirty();
	}

	public static boolean canDumpChaff(ServerLevel sl, long shipId) {
		BomberRaidPlane p = livePlane(sl, shipId);
		return p != null && !p.chaffed;
	}

	public static void markChaff(ServerLevel sl, long shipId) {
		BomberRaidSavedData data = sl == null ? null : BomberRaidSavedData.get(sl);
		BomberRaidPlane p = data == null ? null : byShip(data.raid, shipId);
		if (p == null) {
			return;
		}
		p.chaffed = true;
		data.setDirty();
	}

	public static boolean wasHit(ServerLevel sl, long shipId) {
		BomberRaidPlane p = livePlane(sl, shipId);
		return p != null && p.lastHit != null;
	}

	@Nullable
	private static BomberRaidPlane livePlane(ServerLevel sl, long shipId) {
		if (sl == null || shipId <= 0L) {
			return null;
		}
		return byShip(BomberRaidSavedData.get(sl).raid, shipId);
	}

	@Nullable
	private static BomberRaidPlane byShip(@Nullable BomberRaidState raid, long shipId) {
		if (raid == null || shipId <= 0L) {
			return null;
		}
		for (BomberRaidPlane p : raid.planes) {
			if (p != null && p.alive && p.shipId == shipId) {
				return p;
			}
		}
		return null;
	}

	public static BomberRaidSnap snap(ServerLevel sl) {
		BomberRaidSnap out = BomberRaidSnap.inactive();
		if (sl == null) {
			return out;
		}
		BomberRaidState raid = BomberRaidSavedData.get(sl).raid;
		if (raid == null) {
			return out;
		}
		out.active = true;
		out.live = raid.live;
		out.heading = raid.yawDeg;
		int n = 0;
		for (int i = 0; i < raid.planes.length; i++) {
			BomberRaidPlane p = raid.planes[i];
			if (p == null || !p.alive) {
				continue;
			}
			if (Math.hypot(p.x - raid.cx, p.z - raid.cz) > POS_JUMP) {
				continue;
			}
			out.x[n] = p.x;
			out.y[n] = p.y;
			out.z[n] = p.z;
			n++;
		}
		out.count = n;
		out.active = n > 0;
		return out;
	}

	public static String statusLine(ServerLevel sl) {
		if (sl == null) {
			return "§c没有主世界";
		}
		boolean on = StrikeZoneOps.isEnabled(sl);
		BomberRaidSavedData data = BomberRaidSavedData.get(sl);
		if (!on) {
			return "§7轰炸机编队：关（跟炸战区总闸）  · /vsphys strikezone on";
		}
		if (data.raid == null) {
			long left = Math.max(0L, data.nextSpawnTick - sl.getGameTime());
			return String.format("§7轰炸机编队：待命  %ds 后尝试刷新", left / 20L);
		}
		BomberRaidState r = data.raid;
		return String.format("§6轰炸机编队 §f%d/%d §7飞了 %.0f 格 %s 航向 %.0f°  @ %.0f, %.0f",
				r.aliveCount(), PLANE_N, r.flown, r.live ? "已刷出" : "虚拟", r.yawDeg, r.cx, r.cz);
	}

	public static String forceSpawnAhead(ServerLevel sl, @Nullable ServerPlayer who) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return "§c世界不可用";
		}
		if (sl.dimension() != Level.OVERWORLD) {
			return "§c只能在主世界刷编队";
		}
		if (!StrikeZoneOps.isEnabled(sl)) {
						return "§e战区总闸已关，先 /vsphys gui 打开「炸战区」，或 /vsphys strikezone on";
		}
		BomberRaidSavedData data = BomberRaidSavedData.get(sl);
		if (data.raid != null) {
			return "§e已经有一队在飞，先打掉或 /bomberraid clear";
		}
		double yaw = who == null ? sl.random.nextFloat() * 360.0f : who.getYRot();
		double rad = Math.toRadians(yaw);
		double hx = -Math.sin(rad);
		double hz = Math.cos(rad);
		double x = who == null ? 800.0 : who.getX() + hx * 800.0;
		double z = who == null ? 800.0 : who.getZ() + hz * 800.0;
		double y = cruiseY(sl);
		begin(sl, data, sl.getGameTime(), x, y, z, (float) yaw);
		announce(sl.getServer(), String.format(
				"§6轰炸机编队出现 §f%d, %d §7菱形 4 架 il-28，直线飞过。击落每架 §a250 券 §b15 研发点。",
				Mth.floor(x), Mth.floor(z)));
		StrikeZoneOps.sync(sl, StrikeZoneSavedData.get(sl));
		return statusLine(sl);
	}

	public static String clear(ServerLevel sl) {
		if (sl == null) {
			return "§c没有主世界";
		}
		BomberRaidSavedData data = BomberRaidSavedData.get(sl);
		if (data.raid == null) {
			return "§7没有编队";
		}
		endRaid(sl, data, false, "cmd");
		return "§e已清掉轰炸机编队";
	}

	private static void trySpawn(ServerLevel sl, BomberRaidSavedData data, long now) {
		if (!taov()) {
			data.nextSpawnTick = now + 20L * 60L;
			data.setDirty();
			return;
		}
		if (pickUnit() == null) {
			data.nextSpawnTick = now + 20L * 30L;
			data.setDirty();
			return;
		}
		double yaw = sl.random.nextFloat() * 360.0f;
		double x = 0.0;
		double z = 0.0;
		boolean ok = false;
		for (int i = 0; i < 48; i++) {
			x = Mth.nextDouble(sl.random, -SPAWN_BOX, SPAWN_BOX);
			z = Mth.nextDouble(sl.random, -SPAWN_BOX, SPAWN_BOX);
			if (blocked(sl, x, z)) {
				continue;
			}
			if (minPlayer(sl, x, z) < SPAWN_MIN_PLAYER) {
				continue;
			}
			ok = true;
			break;
		}
		if (!ok) {
			data.nextSpawnTick = now + 20L * 20L;
			data.setDirty();
			return;
		}
		double y = cruiseY(sl);
		begin(sl, data, now, x, y, z, (float) yaw);
		announce(sl.getServer(), String.format(
				"§6轰炸机编队出现 §f%d, %d §7菱形 4 架，击落每架 250 券 + 15 研发点。",
				Mth.floor(x), Mth.floor(z)));
	}

	private static void begin(ServerLevel sl, BomberRaidSavedData data, long now,
			double x, double y, double z, float yaw) {
		BomberRaidState raid = new BomberRaidState();
		raid.cx = x;
		raid.cy = y;
		raid.cz = z;
		raid.yawDeg = yaw;
		raid.flown = 0.0;
		raid.live = false;
		raid.startTick = now;
		raid.drainSlot = 0;
		placeVirtual(raid);
		data.raid = raid;
		data.setDirty();
	}

	private static void step(ServerLevel sl, BomberRaidSavedData data, long now) {
		BomberRaidState raid = data.raid;
		if (raid == null) {
			return;
		}
		double near = minPlayer(sl, raid.cx, raid.cz);
		if (!raid.live) {
			crawl(raid, true);
			if (raid.flown >= MAX_FLIGHT) {
				endRaid(sl, data, false, "range");
				return;
			}
			if (near <= SPAWN_RANGE) {
				raid.live = true;
				raid.liveTick = now;
				raid.drainSlot = 0;
				data.setDirty();
			}
		} else {
			if (spawnedCount(raid) <= 0) {
				crawl(raid, false);
			}
			if (now % DRAIN_GAP == 0L) {
				drainOne(sl, data, raid, now);
			}
			prune(sl, data, raid, now);
			if (raid.aliveCount() <= 0) {
				endRaid(sl, data, true, "wiped");
				return;
			}
			followLive(sl, raid, now);
			placeVirtual(raid);
			double nearNow = formationNear(sl, raid);
			int spawned = spawnedCount(raid);
			boolean young = raid.liveTick > 0L && now - raid.liveTick < GRACE * 4L;
			boolean retained = false;
			for (BomberRaidPlane plane : raid.planes) {
				if (plane == null || !plane.alive || plane.shipId <= 0) continue;
				if (now % 20 == 0) com.yourname.radaraddon.ai.distant.CombatRetention.refresh(sl, plane.shipId);
				retained |= com.yourname.radaraddon.ai.distant.CombatRetention.active(sl, plane.shipId);
			}
			if (spawned > 0 && !young && !retained && nearNow > DESPAWN_RANGE) {
				endRaid(sl, data, false, "far");
				return;
			}
		}
		data.setDirty();
	}

	private static void crawl(BomberRaidState raid, boolean countFlown) {
		double rad = Math.toRadians(raid.yawDeg);
		double hx = -Math.sin(rad);
		double hz = Math.cos(rad);
		double step = SPEED_MPS / 20.0;
		raid.cx += hx * step;
		raid.cz += hz * step;
		if (countFlown) {
			raid.flown += step;
		}
		placeVirtual(raid);
	}

	private static int spawnedCount(BomberRaidState raid) {
		int n = 0;
		for (BomberRaidPlane p : raid.planes) {
			if (p != null && p.alive && p.shipId > 0L) {
				n++;
			}
		}
		return n;
	}

	private static void placeVirtual(BomberRaidState raid) {
		double rad = Math.toRadians(raid.yawDeg);
		double hx = -Math.sin(rad);
		double hz = Math.cos(rad);
		double rx = hz;
		double rz = -hx;
		for (int i = 0; i < raid.planes.length && i < ALONG.length; i++) {
			BomberRaidPlane p = raid.planes[i];
			if (p == null) {
				continue;
			}
			p.along = ALONG[i];
			p.lat = LAT[i];
			if (!p.alive || p.shipId > 0L) {
				continue;
			}
			p.x = raid.cx + rx * p.lat + hx * p.along;
			p.y = raid.cy;
			p.z = raid.cz + rz * p.lat + hz * p.along;
		}
	}

	private static void drainOne(ServerLevel sl, BomberRaidSavedData data, BomberRaidState raid, long now) {
		if (raid.drainSlot >= raid.planes.length) {
			raid.drainSlot = 0;
		}
		while (raid.drainSlot < raid.planes.length) {
			BomberRaidPlane p = raid.planes[raid.drainSlot];
			raid.drainSlot++;
			if (p == null || !p.alive || p.shipId > 0L) {
				continue;
			}
			if (spawnOne(sl, raid, p, now)) {
				data.setDirty();
			} else {
							}
			return;
		}
	}

	private static boolean spawnOne(ServerLevel sl, BomberRaidState raid, BomberRaidPlane p, long now) {
		AIVehicleUnit unit = pickUnit();
		if (unit == null) {
			return false;
		}
		Vec3 pos = new Vec3(p.x, p.y, p.z);
		try {
			AIVehicleBlackboard bb = blackboard(unit);
			AISpawnResult r;
			com.yourname.radaraddon.compat.taov.TaovBuildScope.enter(sl); // 11-06: no neighbour shape updates / TAOV debug lines while it builds
			try {
				r = TaovAISpawningUtils.spawnVehicleFromUnit(unit, pos, sl, bb);
			} finally {
				com.yourname.radaraddon.compat.taov.TaovBuildScope.exit(sl);
			}
			if (r == null || r.id <= 0L || r.status != AISpawnResult.Status.SUCCESS) {
				return false;
			}
			p.shipId = r.id;
			p.bornTick = now;
			p.alive = true;
			DsHooks.setProgram(r.id, DsGraphProgram.raidCruise());
			DsPolicyStore.markWritten(r.id);
						return true;
		} catch (Throwable t) {
			return false;
		}
	}

	private static void prune(ServerLevel sl, BomberRaidSavedData data, BomberRaidState raid, long now) {
		for (BomberRaidPlane p : raid.planes) {
			if (p == null || p.paid) {
				continue;
			}
			boolean gone = !p.alive;
			if (p.alive && p.shipId > 0L && now - p.bornTick >= GRACE) {
				Object loaded = VS2ReflectionHelper.getLoadedShipById(sl, p.shipId);
				Vec3 w = worldPos(sl, loaded);
				boolean ai = AiCombatMass.isTaovAi(p.shipId);
				boolean missing = loaded == null || w == null;
				boolean jumped = w != null && Math.hypot(w.x - raid.cx, w.z - raid.cz) > POS_JUMP;
				boolean fallen = w != null && w.y < raid.cy - 70.0;
				boolean yard = w != null && Math.hypot(w.x, w.z) < 256.0
						&& Math.hypot(raid.cx, raid.cz) > 512.0;
				if (missing || jumped || fallen || yard || !ai) {
					p.miss++;
					int need = p.lastHit != null ? 2 : 20;
					if (p.miss >= need) {
						gone = true;
						p.alive = false;
					}
				} else {
					p.miss = 0;
				}
			}
			if (!gone) {
				continue;
			}
			payKill(sl, raid, p);
			if (p.shipId > 0L) {
				try {
					AiCombatMass.discardAi(sl, p.shipId);
					VS2ShipOps.deleteShipById(sl, p.shipId);
				} catch (Throwable ignored) {
				}
			}
			if (p.paid) {
				p.shipId = 0L;
			}
			data.setDirty();
		}
	}

	private static void followLive(ServerLevel sl, BomberRaidState raid, long now) {
		double sx = 0.0;
		double sz = 0.0;
		int n = 0;
		for (BomberRaidPlane p : raid.planes) {
			if (p == null || !p.alive) {
				continue;
			}
			if (p.shipId > 0L) {
				Object loaded = VS2ReflectionHelper.getLoadedShipById(sl, p.shipId);
				Vec3 pos = worldPos(sl, loaded);
				if (pos != null) {
					double jump = Math.hypot(pos.x - raid.cx, pos.z - raid.cz);
					if (jump <= POS_JUMP) {
						p.x = pos.x;
						p.y = pos.y;
						p.z = pos.z;
					}
				}
			}
			if (Math.hypot(p.x - raid.cx, p.z - raid.cz) <= POS_JUMP) {
				sx += p.x;
				sz += p.z;
				n++;
			}
		}
		if (n > 0) {
			raid.cx = sx / n;
			raid.cz = sz / n;
		}
	}

	@Nullable
	private static Vec3 worldPos(ServerLevel sl, @Nullable Object ship) {
		if (ship == null) {
			return null;
		}
		Vec3 raw = VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (raw != null && Double.isFinite(raw.x) && Double.isFinite(raw.z)
				&& Math.hypot(raw.x, raw.z) > 256.0) {
			return raw;
		}
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		if (pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.z)) {
			return pos;
		}
		var cached = VsShipCache.get(sl, VS2ReflectionHelper.getShipId(ship));
		return cached.isPresent() ? cached.get().pos() : null;
	}

	private static void payKill(ServerLevel sl, BomberRaidState raid, BomberRaidPlane p) {
		if (p == null || p.paid) {
			return;
		}
		ServerPlayer who = resolvePayout(sl, raid, p);
		if (who == null) {
						return;
		}
		boolean creative = who.getAbilities().instabuild;
		int before = ChequeCurrency.balanceInInventory(who.getInventory());
		ChequeCurrency.giveChequePoints(who, CHEQUE);
		int after = ChequeCurrency.balanceInInventory(who.getInventory());
		int got = after - before;
		if (got < CHEQUE) {
			dropCheque(who, CHEQUE - Math.max(0, got));
			after = ChequeCurrency.balanceInInventory(who.getInventory());
			got = after - before;
		}
		who.inventoryMenu.broadcastChanges();
		boolean rp = TaovFactionBridge.giveResearchPoints(who, RP);
		p.paid = true;
		who.sendSystemMessage(Component.literal(
				"§6击落轰炸机 §a+" + CHEQUE + " 券 §b+" + RP + " 研发点"));
		who.displayClientMessage(Component.literal(
				"§6击落轰炸机 §a+" + CHEQUE + "券 §b+" + RP + "研发"), true);
		announce(sl.getServer(), "§6" + who.getGameProfile().getName()
				+ " 击落编队轰炸机  §a+" + CHEQUE + "券 §b+" + RP + "研发");
			}

	private static void dropCheque(ServerPlayer who, int amount) {
		if (who == null || amount <= 0 || !ChequeCurrency.itemsPresent()) {
			return;
		}
		int stacks = amount / ShipYardConfig.STACK_TO_CHEQUE;
		int rem = amount % ShipYardConfig.STACK_TO_CHEQUE;
		while (stacks > 0) {
			int n = Math.min(64, stacks);
			toss(who, new ItemStack(ChequeCurrency.stackItem(), n));
			stacks -= n;
		}
		if (rem > 0) {
			toss(who, new ItemStack(ChequeCurrency.chequeItem(), rem));
		}
	}

	private static void toss(ServerPlayer who, ItemStack st) {
		ItemEntity e = who.drop(st, false, false);
		if (e != null) {
			e.setNoPickUpDelay();
			e.setThrower(who.getUUID());
		}
	}

	@Nullable
	private static ServerPlayer resolvePayout(ServerLevel sl, @Nullable BomberRaidState raid, BomberRaidPlane p) {
		ServerPlayer hit = realPlayer(sl, p == null ? null : p.lastHit);
		if (hit != null) {
			return hit;
		}
		double x = p == null ? 0.0 : p.x;
		double z = p == null ? 0.0 : p.z;
		if (Math.hypot(x, z) < 256.0 && raid != null) {
			x = raid.cx;
			z = raid.cz;
		}
		ServerPlayer near = nearestPlayer(sl, x, z, Double.POSITIVE_INFINITY);
		if (near != null) {
			return near;
		}
		return anyRealPlayer(sl);
	}

	@Nullable
	private static ServerPlayer realPlayer(ServerLevel sl, @Nullable UUID id) {
		if (sl == null || id == null || sl.getServer() == null) {
			return null;
		}
		ServerPlayer p = sl.getServer().getPlayerList().getPlayer(id);
		if (p == null || p.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(p)) {
			return null;
		}
		return p;
	}

	@Nullable
	private static ServerPlayer anyRealPlayer(ServerLevel sl) {
		if (sl == null || sl.getServer() == null) {
			return null;
		}
		for (ServerPlayer pl : sl.getServer().getPlayerList().getPlayers()) {
			if (pl != null && !pl.isSpectator() && !FarCoordEntityGuard.isForgeFakePlayer(pl)) {
				return pl;
			}
		}
		return null;
	}

	private static void endRaid(ServerLevel sl, BomberRaidSavedData data, boolean wiped, String why) {
		BomberRaidState raid = data.raid;
		if (raid != null) {
			for (BomberRaidPlane p : raid.planes) {
				if (p == null || p.shipId <= 0L) {
					continue;
				}
				try {
					AiCombatMass.discardAi(sl, p.shipId);
					VS2ShipOps.deleteShipById(sl, p.shipId);
				} catch (Throwable ignored) {
				}
				p.shipId = 0L;
			}
		}
		data.raid = null;
		data.nextSpawnTick = sl.getGameTime() + cooldown(sl);
		data.setDirty();
				if (wiped) {
			announce(sl.getServer(), "§6轰炸机编队已被全歼。");
		}
		StrikeZoneOps.sync(sl, StrikeZoneSavedData.get(sl));
	}

	private static int cooldown(ServerLevel sl) {
		return Mth.nextInt(sl.random, COOL_MIN, COOL_MAX);
	}

	private static AIVehicleBlackboard blackboard(AIVehicleUnit unit) {
		AIVehicleBlackboard bb = AIVehicleBlackboard.getDefault();
		bb.namespace = unit.namespace;
		bb.name = unit.name;
		bb.type = unit.vehicleType;
		bb.profession = unit.profession;
		bb.strength = unit.strengthReference;
		bb.generateDistance = 1800;
		bb.team = TEAM;
		bb.targetingType = AITargetingTypes.NORMAL;
		bb.isInBattle = true;
		bb.isFriendly = false;
		bb.dropLoots = true;
		bb.maxTime = -1;
		return bb;
	}

	@Nullable
	private static AIVehicleUnit pickUnit() {
		long now = System.currentTimeMillis();
		if (cachedUnit != null && now - poolAt < 10_000L) {
			return cachedUnit;
		}
		poolAt = now;
		cachedUnit = findUnit();
		return cachedUnit;
	}

	@Nullable
	private static AIVehicleUnit findUnit() {
		if (!taov()) {
			return null;
		}
		AIVehicleUnit bomb = null;
		AIVehicleUnit anyIl = null;
		AIVehicleUnit anyAir = null;
		for (String cat : new String[]{
				AIVehicleUnitList.COMMON_AIRCRAFT,
				AIVehicleUnitList.RAIDS,
				"taov_core:riot",
				"taov_core:common_island"
		}) {
			try {
				var raw = AIVehicleUnitList.get(cat);
				if (raw == null) {
					continue;
				}
				for (AIVehicleUnit u : TaovAISpawningUtils.filterVehiclesFromType(raw, TaovAISpawningUtils.AIRCRAFT)) {
					if (u == null || u.name == null) {
						continue;
					}
					String n = (u.namespace + ":" + u.name).toLowerCase();
					if (n.contains("il-28bomb") || n.contains("il28bomb")) {
						return u;
					}
					if (anyIl == null && (n.contains("il-28") || n.contains("il28") || n.contains("ye28"))) {
						anyIl = u;
					}
					if (bomb == null && n.contains("bomb")) {
						bomb = u;
					}
					if (anyAir == null) {
						anyAir = u;
					}
				}
			} catch (Throwable ignored) {
			}
		}
		return anyIl != null ? anyIl : (bomb != null ? bomb : anyAir);
	}

	private static boolean blocked(ServerLevel sl, double x, double z) {
		int cx = Mth.floor(x) >> 4;
		int cz = Mth.floor(z) >> 4;
		if (VS2ReflectionHelper.isOfficialShipyardChunk(sl, cx, cz)) {
			return true;
		}
		if (VS2ReflectionHelper.isShipyardClaimChunk(sl, cx, cz)) {
			return true;
		}
		return AiDenyZoneStorage.isProtected(sl, BlockPos.containing(x, 64, z));
	}

	private static double minPlayer(ServerLevel sl, double x, double z) {
		double best = Double.POSITIVE_INFINITY;
		for (ServerPlayer p : sl.players()) {
			if (p == null || p.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(p)) {
				continue;
			}
			double d = Math.hypot(p.getX() - x, p.getZ() - z);
			if (d < best) {
				best = d;
			}
		}
		return best;
	}

	private static double formationNear(ServerLevel sl, BomberRaidState raid) {
		double best = minPlayer(sl, raid.cx, raid.cz);
		for (BomberRaidPlane p : raid.planes) {
			if (p == null || !p.alive) {
				continue;
			}
			best = Math.min(best, minPlayer(sl, p.x, p.z));
		}
		return best;
	}

	@Nullable
	private static ServerPlayer nearestPlayer(ServerLevel sl, double x, double z, double max) {
		ServerPlayer best = null;
		double bestD = max;
		for (ServerPlayer pl : sl.players()) {
			if (pl == null || pl.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(pl)) {
				continue;
			}
			double d = Math.hypot(pl.getX() - x, pl.getZ() - z);
			if (d < bestD) {
				bestD = d;
				best = pl;
			}
		}
		return best;
	}

	@Nullable
	private static UUID ownerUuid(@Nullable Entity source) {
		if (source instanceof ServerPlayer p && !FarCoordEntityGuard.isForgeFakePlayer(p)) {
			return p.getUUID();
		}
		if (source instanceof Projectile proj) {
			Entity own = proj.getOwner();
			if (own instanceof ServerPlayer p && !FarCoordEntityGuard.isForgeFakePlayer(p)) {
				return p.getUUID();
			}
		}
		if (source == null) {
			return null;
		}
		try {
			var m = source.getClass().getMethod("getOwner");
			Object o = m.invoke(source);
			if (o instanceof ServerPlayer p && !FarCoordEntityGuard.isForgeFakePlayer(p)) {
				return p.getUUID();
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static void announce(MinecraftServer server, String msg) {
		if (server == null || msg == null) {
			return;
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
	}

	private static boolean taov() {
		try {
			return ModList.get() != null && ModList.get().isLoaded("taov_core");
		} catch (Throwable t) {
			return false;
		}
	}

	private static double cruiseY(ServerLevel sl) {
		double sea = sl == null ? 63.0 : sl.getSeaLevel();
		return Math.max(CRUISE_Y, sea + 80.0);
	}

}
