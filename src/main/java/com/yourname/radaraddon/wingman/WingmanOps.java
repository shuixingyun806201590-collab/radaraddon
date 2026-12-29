package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.network.AirborneFcrArmSnap;
import com.yourname.radaraddon.network.AirborneFcrDataPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.DroneStationSyncPacket;
import com.yourname.radaraddon.network.EnterLaserPodPacket;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.firecontrol.BombReleaseOwnState;
import com.yourname.radaraddon.firecontrol.BombReleaseResult;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.radar.RadarObservation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 站 / 僚机开火、扫描、进光电、多机槽、点图任务。
 */
public final class WingmanOps {

	private WingmanOps() {}

	public static boolean isStationBlock(Level level, BlockPos pos) {
		if (level == null || pos == null || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || !level.hasChunkAt(pos)) return false;
		return level.getBlockState(pos).is(RadarAddonMod.DRONE_STATION.get());
	}

	/** 光电里优先用正在飞的那架，不要落到站台 selected 的另一架。 */
	@Nullable
	public static LoyalWingmanEntity resolveWingman(ServerLevel sl, @Nullable ServerPlayer player, BlockPos station) {
		if (sl == null || station == null) return null;
		UUID prefer = player != null ? WingmanPilotIndex.wingmanOf(player.getUUID()) : null;
		if (prefer != null) {
			LoyalWingmanEntity hit = DroneStationIndex.findByUuid(sl, station, prefer);
			if (hit != null) return hit;
		}
		return DroneStationIndex.findWingman(sl, station);
	}

	private static boolean inEo(ServerPlayer player) {
		return player != null && WingmanPilotIndex.localPodOf(player.getUUID()) != null;
	}

	/** 光电只控当前机；站台对 selectedMask 里的活机下令。 */
	private static List<LoyalWingmanEntity> commandTargets(ServerLevel sl, @Nullable ServerPlayer player, BlockPos station) {
		if (inEo(player)) {
			LoyalWingmanEntity wm = resolveWingman(sl, player, station);
			return wm == null ? List.of() : List.of(wm);
		}
		return maskedLive(sl, station);
	}

	private static List<LoyalWingmanEntity> maskedLive(ServerLevel sl, BlockPos station) {
		List<LoyalWingmanEntity> out = new ArrayList<>();
		if (sl == null || station == null) return out;
		if (!(sl.getBlockEntity(station) instanceof DroneStationBlockEntity be)) return out;
		List<UUID> ids = be.boundAll();
		List<LoyalWingmanEntity> live = DroneStationIndex.findAll(sl, station);
		int mask = be.selectedMask();
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
			if ((mask & (1 << i)) == 0 || i >= ids.size()) continue;
			UUID id = ids.get(i);
			for (LoyalWingmanEntity wm : live) {
				if (wm != null && wm.isAlive() && id.equals(wm.getUUID())) {
					out.add(wm);
					break;
				}
			}
		}
		return out;
	}

	private static void applyMode(LoyalWingmanEntity wm, WingmanMode mode, @Nullable DroneStationBlockEntity be) {
		if (wm == null || mode == null) return;
		if (mode == WingmanMode.FOLLOW && wm.podProfile() == WingmanPodProfile.LOYAL) {
			wm.lockShipId = 0L;
			wm.lastLeadWorld = Vec3.ZERO;
		}
		WingmanOrbit.invalidate(wm);
		wm.setMode(mode);
		if (mode == WingmanMode.GPS && be != null && be.hasGps()) {
			wm.setGps(be.gpsAim());
		}
	}

	private static long stationShipId(ServerLevel sl, BlockPos station) {
		if (sl == null || station == null) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, station);
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}

	public static List<LaserPodRackScan.Slot> scanFromStation(Level level, BlockPos stationPos, int maxSlots) {
		List<LaserPodRackScan.Slot> out = new ArrayList<>();
		if (!(level instanceof ServerLevel sl) || stationPos == null) return out;
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, stationPos);
		if (wm == null) return out;
		ContraptionRackAccess.collectOn(wm, out);
		int lim = Math.max(1, maxSlots);
		if (out.size() > lim) {
			return new ArrayList<>(out.subList(0, lim));
		}
		return out;
	}

	public static boolean tryFireFromStation(ServerLevel sl, ServerPlayer player, BlockPos stationPos, BlockPos rackPos) {
        return tryFireFromStation(sl, player, stationPos, rackPos, 0, (byte) 0);
    }

    public static boolean tryFireFromStation(ServerLevel sl, ServerPlayer player, BlockPos stationPos, BlockPos rackPos, int rail, byte expected) {
		if (sl == null || player == null || stationPos == null || rackPos == null) return false;
		if (!NetworkGuards.requireNearBlock(player, stationPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		if (!isStationBlock(sl, stationPos)) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, stationPos);
		if (wm == null) {
			player.displayClientMessage(Component.literal("§c未绑定僚机"), true);
			return false;
		}
        if (inEo(player)) {
            if (rail != 0) return false;
            var device=com.yourname.radaraddon.eo.EoWingmanStations.resolve(player,stationPos);
            if(device==null || !rackPos.equals(device.eoSelectedRack()))return false;
            String result=device.tryFireSelectedRack(player);
            player.displayClientMessage(Component.literal(result),true);
            return result.startsWith("§a");
        }
		LaserPodRackScan.Slot slot = null;
		List<LaserPodRackScan.Slot> carried = new ArrayList<>();
		ContraptionRackAccess.collectOn(wm, carried);
		for (LaserPodRackScan.Slot candidate : carried) {
			if (candidate != null && rackPos.equals(candidate.pos())) { slot = candidate; break; }
		}
		if (slot == null) return false;
		if (rail != 0) {
            slot = slot == null ? null : slot.selectedRail(rail, expected);
            if (slot == null) return false;
        }
        // EO-R1: a carried pod lases only through its EO source (OpticalLaserSources); no spot entity, no proximity tagging.
		boolean lasing = false;
		LaserTargetingPodBlockEntity laserPod = null;
		if (wm.getContraption() != null) {
			for (var be : wm.getContraption().presentBlockEntities.values()) {
				if (be instanceof LaserTargetingPodBlockEntity pod && pod.eo().laserLive(sl, sl.getGameTime())) {
					lasing = true;
					laserPod = pod;
					break;
				}
			}
		}
		boolean laserKind = slot != null && (LaserPodRackScan.isLaserSeekerKind(slot.kind())
				|| (LaserPodRackScan.isDualModeBombKind(slot.kind()) && lasing)
				|| (LaserPodRackScan.isAtgmDualKind(slot.kind()) && lasing));
		boolean radarKind = slot != null && radarSeekerKind(slot.kind())
				&& !(LaserPodRackScan.isAtgmDualKind(slot.kind()) && lasing);
		if (wm.podProfile() == WingmanPodProfile.CRUISE) {
			wm.setPodProfile(WingmanPodProfile.STRIKE);
		}
		boolean bindLaser = laserKind && lasing;
		long lock = wm.lockShipId != 0L ? wm.lockShipId : lockOf(sl, stationPos);
		RadarObservation rf = radarKind && !bindLaser ? WingmanSensorTick.stableObservation(wm, lock) : null;
		if (radarKind && !bindLaser && rf == null) {
			player.displayClientMessage(Component.literal("§e本机雷达航迹尚未稳定，暂不能发射"), true);
			return false;
		}
		if (rf != null) RadarGuidanceLink.beginWingmanLaunch(wm, lock);
		if (bindLaser) {
			com.yourname.radaraddon.guidance.LaserSpotGuidance.beginBind(laserPod.eo().sourceId(), laserPod.eo().laserCode(),
					laserPod.eo().laserGroup(), stationPos);
		}
		// Spawn-time binding (entity-join hook) instead of searching for the nearest munition afterwards.
		com.yourname.radaraddon.airborne.PendingPgBind.begin(RadarGuidanceLink.position(rf), bindLaser ? 0L : lock);
		boolean ok;
		Entity fired;
		try {
			ok = ContraptionRackAccess.tryFireOn(sl, wm, rackPos, rail, expected);
			fired = bindLaser ? com.yourname.radaraddon.guidance.LaserSpotGuidance.lastBound()
					: com.yourname.radaraddon.airborne.PendingPgBind.spawned();
		} finally {
			com.yourname.radaraddon.airborne.PendingPgBind.end();
			if (rf != null) RadarGuidanceLink.endWingmanLaunch();
			if (bindLaser) com.yourname.radaraddon.guidance.LaserSpotGuidance.endBind();
		}
		if (ok) {
			LaserPodRackScan.invalidateCacheNear(stationPos);
			wm.fireAsk = false;
			if (sl.getBlockEntity(stationPos) instanceof DroneStationBlockEntity be) {
				be.setFireAsk(false);
			}
			if (fired != null) {
				WingmanContactRegistry.stampLaunch(fired, wm);
				if (rf != null) RadarGuidanceLink.bindWingmanLaunch(sl, fired, wm, lock);
			}
		}
		return ok;
	}

	/** The station shares airborne RF policy; IR, ARM and optical launch owners stay independent. */
	public static boolean radarSeekerKind(byte kind) {
		byte base = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
		return base != 15 && !com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(kind) && (LaserPodRackScan.isRadarSeekerKind(kind)
				|| com.yourname.radaraddon.fleet.FleetRackKinds.isFleetRadarKind(kind));
	}

	public static boolean tryEnterEo(ServerLevel sl, ServerPlayer player, BlockPos stationPos) {
		if (sl == null || player == null || stationPos == null) return false;
		if (!NetworkGuards.requireNearBlock(player, stationPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, stationPos);
		if (wm == null) {
			player.displayClientMessage(Component.literal("§c未绑定僚机"), true);
			return false;
		}
		BlockPos local = wm.firstLocalPod();
		if (local == null) {
			player.displayClientMessage(Component.literal("§e本机无光电吊舱"), true);
			return false;
		}
		LaserTargetingPodBlockEntity pod = WingmanLaserBridge.podOn(wm, local);
		if (pod == null) {
			player.displayClientMessage(Component.literal("§e吊舱无效"), true);
			return false;
		}
		if (pod.getUser() != null && !pod.getUser().equals(player.getUUID())) {
			player.displayClientMessage(Component.literal("§c吊舱占用"), true);
			return false;
		}
		if (pod.getUser() == null) {
			if (!pod.setUser(player.getUUID())) {
				player.displayClientMessage(Component.literal("§e吊舱冷却中"), true);
				return false;
			}
		}
		Direction facing = Direction.NORTH;
		var info = wm.getContraption() != null ? wm.getContraption().getBlocks().get(local) : null;
		if (info != null && info.state() != null && info.state().hasProperty(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING)) {
			facing = info.state().getValue(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING);
		}
		WingmanPilotIndex.enterEo(player.getUUID(), stationPos, wm.getUUID(), local);
		pod.refreshRackCache();
		pod.syncRacksToUserKeyed(stationPos);
		RadarAddonNetwork.sendToClient(player, new EnterLaserPodPacket(
				stationPos, facing.getStepX(), facing.getStepZ(),
				pod.getZoom(), pod.getYawOffset(), pod.getPitchOffset(),
				pod.getLockedShipId(), pod.isLasing(),
				wm.getId(), local));
		return true;
	}

	public static AirborneFcrDataPacket buildFcrPacket(ServerLevel sl, DroneStationBlockEntity station) {
		BlockPos pos = station.getBlockPos();
		List<LaserPodRackScan.Slot> slots = scanFromStation(sl, pos, AirbornePylonSnap.MAX);
		List<AirbornePylonSnap> pylons = AirbornePylonSnap.fromScan(sl, slots);
		Vec3 gps = station.gpsAim();
		boolean hasGps = station.hasGps();
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, pos);
		boolean eo = wm != null && wm.firstLocalPod() != null;
		AirborneRadarBlockEntity radar = wm != null ? WingmanSensorTick.radarOn(wm) : null;
		List<AirborneRadarTarget> targets = List.of();
		List<Long> cues = List.of();
		if (wm != null) {
			if (wm.lastSearch == null || wm.lastSearch.isEmpty() || (wm.tickCount % 20) == 0) {
				WingmanSensorTick.scan(sl, wm);
			}
			targets = WingmanSensorTick.picture(wm);
			if (radar != null) {
				List<Long> visible = new ArrayList<>();
				for (AirborneRadarTarget target : targets) visible.add(target.shipId());
				cues = radar.getCandidates().stream().filter(visible::contains).toList();
			}
		}
		boolean paired = radar != null || (targets != null && !targets.isEmpty());
		List<AirborneFcrArmSnap> arms = new ArrayList<>();
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded()) {
				arms.add(new AirborneFcrArmSnap(s.pos(), s.kind(), 0f, 0f));
			}
		}
		long lock = radar == null ? 0L : radar.getPrimaryRadarLockId();
		if (wm == null || WingmanSensorTick.observation(wm, lock) == null) lock = 0L;
		String cue;
		if (wm == null) {
			cue = "NO WINGMAN";
		} else if (slots.isEmpty()) {
			cue = station.mode().labelZh() + " · 无挂架";
		} else if (station.fireAsk()) {
			cue = station.mode().labelZh() + " · 待确认开火";
		} else {
			String beh = wm.behavior.labelZh();
			cue = station.mode().labelZh() + (beh.isEmpty() ? "" : " · " + beh);
		}
		float dAlt = 0f;
		float dHdg = 0f;
		float pLo = 0f;
		float pHi = 0f;
		float tRel = 0f;
		boolean basket = false;
		if (wm != null) {
			dHdg = net.minecraft.util.Mth.wrapDegrees(wm.yaw + 90f);
			if (lock != 0L && WingmanBehaviors.hasBombStore(wm)) {
				BombReleaseOwnState own = new BombReleaseOwnState(
						wm.position(), wm.getDeltaMovement().scale(20.0),
						wm.yaw, wm.pitch, wm.bank, (float) wm.getY());
				RadarObservation observation = WingmanSensorTick.observation(wm, lock);
				if (observation != null) {
					BombReleaseResult sol = BombReleaseSolver.solve(own,
							RadarGuidanceLink.position(observation), RadarGuidanceLink.velocity(observation));
					if (sol != null) {
						dAlt = sol.desiredAlt;
						dHdg = sol.desiredHdg;
						pLo = sol.pitchLo;
						pHi = sol.pitchHi;
						tRel = sol.tRelSec;
						basket = sol.inBasket;
						if (sol.cue != null && !sol.cue.isEmpty()) cue = sol.cue;
					}
				}
			}
		}
		return new AirborneFcrDataPacket(
				pos, true, false, paired,
				eo, false, lock, 0L, station.gpsShipId(), hasGps, gps,
				targets, cues, pylons, arms, 0,
				dAlt, dHdg, pLo, pHi, tRel, basket,
				cue,
				com.yourname.radaraddon.ew.EwPodIndex.snapAt(sl, pos));
	}

	@Nullable
	public static LoyalWingmanEntity findClaim(ServerLevel sl, BlockPos station, double range) {
		if (sl == null || station == null) return null;
		Vec3 c = VsShipCache.getBlockWorldPos(sl, station);
		if (c == null) c = Vec3.atCenterOf(station);
		double r2 = range * range;
		LoyalWingmanEntity best = null;
		double bestD = r2;
		for (LoyalWingmanEntity e : sl.getEntitiesOfClass(LoyalWingmanEntity.class,
				new net.minecraft.world.phys.AABB(c, c).inflate(range), ent -> ent != null && ent.isAlive())) {
			BlockPos already = e.stationBlock();
			if (already != null && !already.equals(BlockPos.ZERO) && !already.equals(station)) continue;
			if (DroneStationIndex.stationOf(e.getUUID()) != null
					&& !station.equals(DroneStationIndex.stationOf(e.getUUID()))) continue;
			double d = e.distanceToSqr(c);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** 操作站起飞：只放同一艘 VS 船上已经登记的挂架，每按一次放一架。 */
	public static boolean launchFromStation(ServerLevel sl, ServerPlayer player, BlockPos station) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		if (sl == null || station == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		WingmanRackIndex.noteStation(sl, station);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, station);
		if (ship == null) {
			if (player != null) {
				player.displayClientMessage(Component.literal("§e操作站不在船上"), true);
			}
			return false;
		}
		long shipId = VS2ReflectionHelper.getShipId(ship);
		List<BlockPos> racks = WingmanRackIndex.racksOnShip(sl, shipId);
		if (racks.isEmpty()) {
			if (player != null) {
				player.displayClientMessage(Component.literal("§e同船还没有无人机挂架"), true);
			}
			return false;
		}
		String err = null;
		for (BlockPos rack : racks) {
			if (!sl.isLoaded(rack)) continue;
			BlockState state = sl.getBlockState(rack);
			if (!(state.getBlock() instanceof LoyalWingmanRackBlock)) continue;
			BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, rack);
			if (be instanceof LoyalWingmanRackBlockEntity rackBe && !rackBe.tryConsumePulse()) continue;
			String one = LoyalWingmanLaunch.tryLaunch(sl, rack, state.getValue(LoyalWingmanRackBlock.FACING), player);
			if (one == null) return true;
			err = one;
		}
		if (player != null) {
			player.displayClientMessage(Component.literal(err != null ? err : "§e同船挂架现在不能起飞"), true);
		}
		return false;
	}

	public static boolean claim(ServerLevel sl, ServerPlayer player, BlockPos station) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = findClaim(sl, station, 96.0);
		if (wm == null) {
			player.displayClientMessage(Component.literal("§c附近没有未绑定僚机"), true);
			return false;
		}
		wm.setStationPos(station);
		if (!DroneStationIndex.bind(sl, station, wm.getUUID())) {
			player.displayClientMessage(Component.literal("§e站台已满（最多 " + DroneStationIndex.MAX_SLOTS + " 架）"), true);
			return false;
		}
		wm.slotIndex = DroneStationIndex.slotOf(station, wm.getUUID());
		WingmanPilotIndex.openStation(player.getUUID(), station, wm.getUUID());
		player.displayClientMessage(Component.literal("§a已绑定僚机 槽 " + (wm.slotIndex + 1)), true);
		return true;
	}

	public static boolean setMode(ServerLevel sl, ServerPlayer player, BlockPos station, WingmanMode mode) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (player != null) {
				player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			}
			return false;
		}
		if (inEo(player)) {
			LoyalWingmanEntity wm = targets.get(0);
			if (wm.podProfile() == WingmanPodProfile.STRIKE
					&& mode != WingmanMode.RTB && mode != WingmanMode.HOLD) {
				player.displayClientMessage(Component.literal("§e打击模式不改航线（C切巡航再用 F/J/K）"), true);
				return false;
			}
		}
		DroneStationBlockEntity be = sl.getBlockEntity(station) instanceof DroneStationBlockEntity s ? s : null;
		for (LoyalWingmanEntity wm : targets) {
			applyMode(wm, mode, be);
		}
		if (be != null) {
			be.setMode(mode);
			be.setBehaviorOrd(targets.get(0).behavior.ordinal());
		}
		if (player != null) {
			player.displayClientMessage(Component.literal("§a" + targets.size() + " 架 " + mode.labelZh()), true);
		}
		return true;
	}

	/** 地图点空 / 光电准星：写 GPS 并切 GPS 模式，真正飞过去。 */
	public static boolean orderGoto(ServerLevel sl, ServerPlayer player, BlockPos station, Vec3 world) {
		if (world == null) return false;
		if (player != null && !NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			return false;
		}
		if (inEo(player)) {
			LoyalWingmanEntity wm = resolveWingman(sl, player, station);
			if (wm != null && wm.podProfile() != WingmanPodProfile.CRUISE) {
				player.displayClientMessage(Component.literal("§e当前模式不能前往（C切到静默巡航）"), true);
				return false;
			}
		}
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			return false;
		}
		for (LoyalWingmanEntity wm : targets) {
			wm.lockShipId = 0L;
			wm.lockEntityId = 0;
			if (wm.behavior == WingmanBehaviorKind.ISR || wm.behavior == WingmanBehaviorKind.SHOOTER) {
				wm.setBehavior(WingmanBehaviorKind.NONE);
			}
			WingmanOrbit.invalidate(wm);
		}
		setGps(sl, player, station, world, 0L);
		DroneStationBlockEntity be = sl.getBlockEntity(station) instanceof DroneStationBlockEntity s ? s : null;
		for (LoyalWingmanEntity wm : targets) {
			applyMode(wm, WingmanMode.GPS, be);
		}
		if (be != null) be.setMode(WingmanMode.GPS);
		if (player != null) {
			player.displayClientMessage(Component.literal(
					String.format("§a%d 架前往 %.0f,%.0f", targets.size(), world.x, world.z)), true);
		}
		return true;
	}

	public static boolean forceLand(ServerLevel sl, ServerPlayer player, BlockPos station) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			return false;
		}
		for (LoyalWingmanEntity wm : targets) {
			wm.requestForceLand();
		}
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setMode(WingmanMode.RTB);
		}
		return true;
	}

	public static boolean setBehavior(ServerLevel sl, ServerPlayer player, BlockPos station, WingmanBehaviorKind kind) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			return false;
		}
		for (LoyalWingmanEntity wm : targets) {
			wm.setBehavior(kind);
		}
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setBehaviorOrd(kind.ordinal());
			be.setMode(targets.get(0).getMode());
		}
		if (player != null) {
			player.displayClientMessage(Component.literal("§a" + targets.size() + " 架任务 " + kind.labelZh()), true);
		}
		return true;
	}

	public static boolean selectSlot(ServerLevel sl, ServerPlayer player, BlockPos station, int slot) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		if (!(sl.getBlockEntity(station) instanceof DroneStationBlockEntity be)) return false;
		be.setSelected(slot);
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, station);
		if (player != null) {
			player.displayClientMessage(Component.literal("§a选中僚机 " + (be.selectedIndex() + 1)
					+ (wm != null ? "" : " （未在空域）")), true);
			RadarAddonNetwork.sendToClient(player, DroneStationSyncPacket.from(be));
		}
		if (player != null && wm != null) {
			WingmanPilotIndex.openStation(player.getUUID(), station, wm.getUUID());
		}
		return true;
	}

	public static boolean selectMask(ServerLevel sl, ServerPlayer player, BlockPos station, int mask) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		if (!(sl.getBlockEntity(station) instanceof DroneStationBlockEntity be)) return false;
		be.setSelectedMask(mask);
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, station);
		if (player != null && wm != null) {
			WingmanPilotIndex.openStation(player.getUUID(), station, wm.getUUID());
		}
		if (player != null) {
			player.displayClientMessage(Component.literal("§a已选 " + Integer.bitCount(be.selectedMask()) + " 架"), true);
			RadarAddonNetwork.sendToClient(player, DroneStationSyncPacket.from(be));
		}
		return true;
	}

	public static boolean confirmFire(ServerLevel sl, ServerPlayer player, BlockPos station) {
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null) {
			if (player != null) player.displayClientMessage(Component.literal("§c未绑定僚机"), true);
			return false;
		}
		LaserPodRackScan.Slot ready = WingmanBehaviors.firstReady(wm);
		if (wm.podProfile() == WingmanPodProfile.CRUISE) {
			wm.setPodProfile(WingmanPodProfile.STRIKE);
		}
		if (ready == null) {
			if (player != null) player.displayClientMessage(Component.literal("§e无可用挂架"), true);
			wm.fireAsk = false;
			return false;
		}
		return tryFireFromStation(sl, player, station, ready.pos());
	}

	public static boolean denyFire(ServerLevel sl, ServerPlayer player, BlockPos station) {
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm != null) wm.fireAsk = false;
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) be.setFireAsk(false);
		if (player != null) player.displayClientMessage(Component.literal("§7已拒绝开火"), true);
		return true;
	}

	public static boolean salvo(ServerLevel sl, ServerPlayer player, BlockPos station) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		List<LoyalWingmanEntity> all = DroneStationIndex.findAll(sl, station);
		if (all.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§c没有僚机"), true);
			return false;
		}
		int n = 0;
		for (LoyalWingmanEntity wm : all) {
			if (wm.podProfile() == WingmanPodProfile.CRUISE) {
				wm.setPodProfile(WingmanPodProfile.STRIKE);
			}
			LaserPodRackScan.Slot ready = WingmanBehaviors.firstReady(wm);
			if (ready == null) continue;
			long lock = wm.lockShipId != 0L ? wm.lockShipId : lockOf(sl, station);
			boolean radarKind = radarSeekerKind(ready.kind());
			RadarObservation rf = radarKind ? WingmanSensorTick.stableObservation(wm, lock) : null;
			if (radarKind && rf == null) continue;
			if (rf != null) RadarGuidanceLink.beginWingmanLaunch(wm, lock);
			// Spawn-time binding: the round is tagged as it joins the level, never by a nearby search afterwards.
			com.yourname.radaraddon.airborne.PendingPgBind.begin(RadarGuidanceLink.position(rf), lock);
			boolean ok;
			Entity fired;
			try {
				ok = ContraptionRackAccess.tryFireOn(sl, wm, ready.pos());
				fired = com.yourname.radaraddon.airborne.PendingPgBind.spawned();
			} finally {
				com.yourname.radaraddon.airborne.PendingPgBind.end();
				if (rf != null) RadarGuidanceLink.endWingmanLaunch();
			}
			if (ok) {
				n++;
				if (fired != null) {
					WingmanContactRegistry.stampLaunch(fired, wm);
					if (rf != null) RadarGuidanceLink.bindWingmanLaunch(sl, fired, wm, lock);
				}
			}
		}
		if (player != null) {
			player.displayClientMessage(Component.literal(n > 0 ? "§a齐射 " + n + " 发" : "§e齐射无弹"), true);
		}
		return n > 0;
	}

	public static boolean setPodProfile(ServerLevel sl, ServerPlayer player, BlockPos station, WingmanPodProfile profile) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null) {
			if (player != null) player.displayClientMessage(Component.literal("§c未绑定僚机"), true);
			return false;
		}
		wm.setPodProfile(profile);
		if (player != null) {
			player.displayClientMessage(Component.literal("§a" + wm.podProfile().labelZh), true);
		}
		return true;
	}

	/**
	 * 站台遥控：只动当前 selected 活机。W 前 28 / S 后 12 / A/D 航向 ±12° 后再放前向点 / QE 高度。
	 */
	public static boolean steer(ServerLevel sl, ServerPlayer player, BlockPos station, byte bits) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		int mask = bits & 0xFF;
		if (mask == 0) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null || !wm.isAlive() || wm.isCrashing()) {
			if (player != null) player.displayClientMessage(Component.literal("§e不在空中"), true);
			return false;
		}
		wm.lastStickGameTime = sl.getGameTime();
		boolean q = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_Q) != 0;
		boolean e = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_E) != 0;
		if (q && !e) wm.nudgeCruiseAlt(-4.0);
		else if (e && !q) wm.nudgeCruiseAlt(4.0);
		boolean w = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_W) != 0;
		boolean a = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_A) != 0;
		boolean s = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_S) != 0;
		boolean d = (mask & com.yourname.radaraddon.network.WingmanStickPacket.BIT_D) != 0;
		if (w || a || s || d) {
			float hdg = wm.getYRot();
			if (a) hdg -= 12f;
			if (d) hdg += 12f;
			hdg = Mth.wrapDegrees(hdg);
			float rad = hdg * ((float) Math.PI / 180f);
			double fx = -Mth.sin(rad);
			double fz = Mth.cos(rad);
			double dist = (s && !w) ? 12.0 : 28.0;
			if (s && !w) {
				fx = -fx;
				fz = -fz;
			}
			double alt = wm.cruiseAltOr(wm.getY());
			Vec3 gps = new Vec3(wm.getX() + fx * dist, alt, wm.getZ() + fz * dist);
			WingmanOrbit.invalidate(wm);
			wm.setMode(WingmanMode.GPS);
			wm.setGps(gps);
			if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
				be.setGps(gps, 0L);
				be.setMode(WingmanMode.GPS);
			}
		}
		return true;
	}

	public static boolean nudgeCruiseAlt(ServerLevel sl, ServerPlayer player, BlockPos station, int delta) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null) return false;
		wm.nudgeCruiseAlt(delta);
		if (player != null) {
			player.displayClientMessage(Component.literal(
					String.format("§a巡航高度 %.0f", wm.cruiseAltOr(wm.getY()))), true);
		}
		return true;
	}

	public static boolean loyalFollow(ServerLevel sl, ServerPlayer player, BlockPos station, long shipId) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null || shipId == 0L) {
			if (player != null) player.displayClientMessage(Component.literal("§c准星内无目标"), true);
			return false;
		}
		long own = stationShipId(sl, station);
		if (own != 0L && shipId == own) {
			if (player != null) player.displayClientMessage(Component.literal("§c不能跟随本舰"), true);
			return false;
		}
		Vec3 pos = WingmanSensorTick.navigationPosition(sl, wm, shipId);
		if (pos == null) {
			if (player != null) player.displayClientMessage(Component.literal("§c无法解析目标船"), true);
			return false;
		}
		wm.setPodProfile(WingmanPodProfile.LOYAL);
		wm.lockShipId = shipId;
		wm.lockEntityId = 0;
		wm.lastLeadWorld = pos;
		wm.setGps(Vec3.ZERO);
		WingmanOrbit.invalidate(wm);
		setLock(sl, station, shipId);
		wm.setMode(WingmanMode.FOLLOW);
		wm.behavior = WingmanBehaviorKind.ESCORT;
		WingmanFormation.assignLoyalSlots(sl, station, shipId);
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setMode(WingmanMode.FOLLOW);
			be.setBehaviorOrd(WingmanBehaviorKind.ESCORT.ordinal());
			be.setGps(null, 0L);
		}
		if (player != null) {
			player.displayClientMessage(Component.literal(
					String.format("§aWM-%d 跟随 #%d 槽 %d", wm.slotIndex + 1, shipId, wm.slotIndex + 1)), true);
		}
		return true;
	}

	public static boolean strikeLock(ServerLevel sl, ServerPlayer player, BlockPos station, int kind,
									 long shipId, int entityId, Vec3 ground) {
		if (!NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
		LoyalWingmanEntity wm = resolveWingman(sl, player, station);
		if (wm == null) return false;
		if (kind == com.yourname.radaraddon.network.WingmanStrikeLockPacket.KIND_SHIP && shipId != 0L) {
			lockOptics(sl, station, shipId);
			if (player != null) {
				player.displayClientMessage(Component.literal("§a锁舰 #" + shipId), true);
			}
			return true;
		}
		if (kind == com.yourname.radaraddon.network.WingmanStrikeLockPacket.KIND_ENTITY && entityId != 0) {
			wm.lockEntityId = entityId;
			wm.lockShipId = 0L;
			Entity e = sl.getEntity(entityId);
			if (e != null) {
				Vec3 at = new Vec3(e.getX(), wm.cruiseAltOr(e.getY() + 8), e.getZ());
				setGps(sl, player, station, at, 0L);
				wm.setMode(WingmanMode.GPS);
				if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
					be.setMode(WingmanMode.GPS);
				}
				if (player != null) player.displayClientMessage(Component.literal("§a追实体"), true);
			}
			return true;
		}
		if (kind == com.yourname.radaraddon.network.WingmanStrikeLockPacket.KIND_GROUND && ground != null) {
			wm.lockEntityId = 0;
			Vec3 aim = new Vec3(ground.x, wm.cruiseAltOr(ground.y), ground.z);
			wm.setGps(aim);
			if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
				be.setGps(aim, 0L);
			}
			if (player != null) player.displayClientMessage(Component.literal("§a瞄准点已标"), true);
			return true;
		}
		return false;
	}

	public static void tacticalClick(ServerLevel sl, ServerPlayer player, BlockPos station, Vec3 world, boolean strike) {
		if (world == null) return;
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			return;
		}
		for (LoyalWingmanEntity wm : targets) {
			wm.lockShipId = 0L;
			wm.lockEntityId = 0;
		}
		setGps(sl, player, station, world, 0L);
		if (strike) {
			boolean aesa = false;
			for (LoyalWingmanEntity wm : targets) {
				if (WingmanSensorTick.hasAesa(wm)) {
					aesa = true;
					break;
				}
			}
			long best = 0L;
			if (aesa) {
				double bestD = 20.0 * 20.0;
				for (LoyalWingmanEntity wm : targets) {
					AirborneRadarBlockEntity radar = WingmanSensorTick.radarOn(wm);
					if (radar == null) continue;
					for (AirborneRadarTarget target : radar.getSearchResults()) {
						RadarObservation observation = WingmanSensorTick.observation(wm, target.shipId());
						if (observation == null || observation.friend) continue;
						double d = RadarGuidanceLink.position(observation).distanceToSqr(world);
						if (d < bestD) { bestD = d; best = observation.targetId; }
					}
				}
			}
			if (best != 0L) {
				chaseLockedShip(sl, player, station, best);
				setBehavior(sl, player, station, WingmanBehaviorKind.ISR);
			} else {
				DroneStationBlockEntity be = sl.getBlockEntity(station) instanceof DroneStationBlockEntity s ? s : null;
				for (LoyalWingmanEntity wm : targets) {
					applyMode(wm, WingmanMode.GPS, be);
				}
				if (be != null) be.setMode(WingmanMode.GPS);
				if (player != null) {
					player.displayClientMessage(Component.literal(
							String.format("§a%d 架前出 %.0f,%.0f", targets.size(), world.x, world.z)), true);
				}
			}
		} else {
			DroneStationBlockEntity be = sl.getBlockEntity(station) instanceof DroneStationBlockEntity s ? s : null;
			for (LoyalWingmanEntity wm : targets) {
				wm.setGps(world);
				applyMode(wm, WingmanMode.ORBIT, be);
			}
			if (be != null) be.setMode(WingmanMode.ORBIT);
			if (player != null) {
				player.displayClientMessage(Component.literal(
						String.format("§a%d 架盘旋 %.0f,%.0f", targets.size(), world.x, world.z)), true);
			}
		}
	}

	public static void setGps(ServerLevel sl, BlockPos station, Vec3 gps, long shipId) {
		setGps(sl, null, station, gps, shipId);
	}

	public static void setGps(ServerLevel sl, @Nullable ServerPlayer player, BlockPos station, Vec3 gps, long shipId) {
		if (!(sl.getBlockEntity(station) instanceof DroneStationBlockEntity be)) return;
		be.setGps(gps, shipId);
		List<LoyalWingmanEntity> targets = player != null
				? commandTargets(sl, player, station)
				: maskedLive(sl, station);
		for (LoyalWingmanEntity wm : targets) {
			if (gps != null) wm.setGps(gps);
			if (shipId == 0L) WingmanOrbit.invalidate(wm);
			wm.lockShipId = shipId;
			if (shipId == 0L) wm.lockEntityId = 0;
			if (wm.getContraption() == null) continue;
			for (var podBe : wm.getContraption().presentBlockEntities.values()) {
				if (podBe instanceof LaserTargetingPodBlockEntity pod) {
					pod.setLockedShipId(shipId);
				}
				if (podBe instanceof AirborneRadarBlockEntity radar) {
					radar.forceLockId(shipId);
				}
			}
		}
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity st) {
			st.setLockShipId(shipId);
		}
	}

	/** 锁舰并飞向该船（GPS 胡萝卜，到点切盘旋）。静默会切到打击才能用挂架。 */
	public static boolean chaseLockedShip(ServerLevel sl, ServerPlayer player, BlockPos station, long shipId) {
		if (sl == null || station == null || shipId == 0L) return false;
		if (player != null && !NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			return false;
		}
		List<LoyalWingmanEntity> targets = commandTargets(sl, player, station);
		if (targets.isEmpty()) {
			if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
				be.setLockShipId(shipId);
			}
			if (player != null) player.displayClientMessage(Component.literal("§e选中的不在空中"), true);
			return false;
		}
		List<LoyalWingmanEntity> aesa = new ArrayList<>();
		for (LoyalWingmanEntity wm : targets) {
			if (WingmanSensorTick.hasAesa(wm)) aesa.add(wm);
		}
		if (aesa.isEmpty()) {
			if (player != null) {
				player.displayClientMessage(Component.literal("§e需要安装机载雷达天线才能探测/锁定舰船"), true);
			}
			return false;
		}
		targets = aesa;
		Vec3 stationAim = null;
		int observed = 0;
		for (LoyalWingmanEntity wm : targets) {
			wm.lockShipId = shipId;
			AirborneRadarBlockEntity radar = WingmanSensorTick.radarOn(wm);
			if (radar != null) radar.forceLockId(shipId);
			Vec3 pos = WingmanSensorTick.navigationPosition(sl, wm, shipId);
			if (pos == null) continue;
			for (var carried : wm.getContraption().presentBlockEntities.values()) {
				if (carried instanceof LaserTargetingPodBlockEntity pod) pod.setLockedShipId(shipId);
			}
			observed++;
			if (wm.podProfile() == WingmanPodProfile.CRUISE) wm.setPodProfile(WingmanPodProfile.STRIKE);
			wm.lockEntityId = 0;
			wm.lastLeadWorld = pos;
			Vec3 at = new Vec3(pos.x, wm.cruiseAltOr(pos.y + 16.0), pos.z);
			wm.setGps(at);
			if (stationAim == null) stationAim = at;
			WingmanOrbit.invalidate(wm);
			wm.setMode(WingmanMode.GPS);
		}
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setLockShipId(shipId);
			if (stationAim != null) { be.setGps(stationAim, shipId); be.setMode(WingmanMode.GPS); }
		}
		if (observed == 0) {
			if (player != null) player.displayClientMessage(Component.literal("§e本机尚无可用雷达观测"), true);
			return false;
		}
		if (player != null) player.displayClientMessage(Component.literal(
				String.format("§a%d 架按各自航迹追舰 #%d", observed, shipId)), true);
		return true;
	}

	@Nullable
	public static Vec3 shipWorld(ServerLevel sl, long shipId) {
		if (sl == null || shipId == 0L) return null;
		VsShipCache.update(sl);
		var opt = VsShipCache.get(sl, shipId);
		if (opt.isPresent() && opt.get().pos() != null) return opt.get().pos();
		Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
		return ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
	}

	/** 光电/雷达锁，不写僚机 lockShipId，避免 GPS/盘旋被拽去追舰。 */
	public static void lockOptics(ServerLevel sl, BlockPos station, long shipId) {
		if (sl == null || station == null) return;
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setLockShipId(shipId);
		}
		for (LoyalWingmanEntity wm : DroneStationIndex.findAll(sl, station)) {
			if (wm.getContraption() == null) continue;
			for (var be : wm.getContraption().presentBlockEntities.values()) {
				if (be instanceof LaserTargetingPodBlockEntity pod) {
					pod.setLockedShipId(shipId);
				}
				if (be instanceof AirborneRadarBlockEntity radar) {
					radar.forceLockId(shipId);
				}
			}
		}
	}

	public static void setLock(ServerLevel sl, BlockPos station, long shipId) {
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			be.setLockShipId(shipId);
		}
		for (LoyalWingmanEntity wm : DroneStationIndex.findAll(sl, station)) {
			wm.lockShipId = shipId;
			if (shipId == 0L) wm.lockEntityId = 0;
			if (wm.getContraption() == null) continue;
			for (var be : wm.getContraption().presentBlockEntities.values()) {
				if (be instanceof LaserTargetingPodBlockEntity pod) {
					pod.setLockedShipId(shipId);
				}
				if (be instanceof AirborneRadarBlockEntity radar) {
					radar.forceLockId(shipId);
				}
			}
		}
	}

	/** POINT 解锁：只清锁，不清 GPS 航线。 */
	public static boolean clearPointLock(ServerLevel sl, ServerPlayer player, BlockPos station) {
		if (player != null && !NetworkGuards.requireNearBlock(player, station, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			return false;
		}
		setLock(sl, station, 0L);
		return true;
	}

	public static long lockOf(ServerLevel sl, BlockPos station) {
		if (sl.getBlockEntity(station) instanceof DroneStationBlockEntity be) {
			return be.lockShipId();
		}
		return 0L;
	}

	@Nullable
	public static DroneStationBlockEntity stationBe(Level level, BlockPos pos) {
		if (level == null || pos == null) return null;
		BlockEntity be = level.getBlockEntity(pos);
		return be instanceof DroneStationBlockEntity s ? s : null;
	}

	public static UUID boundId(ServerLevel sl, BlockPos station) {
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, station);
		return wm != null ? wm.getUUID() : null;
	}
}
