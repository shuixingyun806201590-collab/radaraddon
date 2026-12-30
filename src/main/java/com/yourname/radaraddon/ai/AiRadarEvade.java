package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.guidance.ArmSeeker;
import com.yourname.radaraddon.guidance.EmitterWatch;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PL004-W5：AI 雷达船被反辐射弹盯上时关雷达躲一会儿再开。
 * <p>
 * 状态 {@code OPEN → SILENT(until) → REOPEN_PENDING → OPEN}，随船号存内存。
 * 只对 {@link AiCombatMass#isTaovAi} 的船生效；只用单参 {@code setPowered}；复开只开 SILENT 时记下的雷达。
 * 防永久关机：第一次看到某艘 AI 船（服务器刚启动 / 区块刚加载 / 船换 id）时，
 * 把"关着、不在冷却、不是用户关机"的雷达打开（首见复开）。
 * <p>
 * 入口：{@code DsServerTick.onLevelTick} 的 guard 链，每拍调 {@link #tickLevel}。
 */
public final class AiRadarEvade {
	public static final int MAX_EVADES = 6;
	/** 导弹距本船 ≤ COMMIT_RANGE + 这个才发现就不关（来不及）。 */
	public static final double SAFETY_MARGIN = 150.0;
	/** 一次静默（或一次延长）最长拍数。 */
	public static final int UNTIL_CAP = 600;
	public static final int EXTRA_TICKS = 40;
	/** 每 5 拍遍历一次 AI 船。 */
	public static final int CYCLE = 5;
	/** until 到后这么多拍内无新威胁才复开。 */
	public static final int REOPEN_QUIET = 5;
	/** 每船日志最多每 2 秒一行。 */
	public static final int LOG_EVERY = 40;
	/** 首见时还在冷却的雷达，最多再等这么多拍（冷却 100 拍）补开。 */
	public static final int SWEEP_WINDOW = 300;
	/** 首见/补扫重试间隔（看不到雷达方块或有雷达在冷却）。 */
	public static final int SWEEP_RETRY = 20;

	private static final Logger LOG = LogManager.getLogger("radar-evade");
	private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<Long, AiRadarEvadeState>> STATES =
			new ConcurrentHashMap<>();

	private AiRadarEvade() {
	}

	/** DsServerTick END 阶段每拍调用。 */
	public static void tickLevel(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		long now = level.getGameTime();
		if (now % CYCLE == 0L) {
			for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
				if (ship == null) continue;
				tickShip(level, ship.id(), ship.pos(), ship.vel(), now);
			}
		}
		if (now % AiArmWarn.EVERY == 0L) {
			AiArmWarn.tickPlayers(level, now);
		}
	}

	/** 一艘船一个周期。玩家船（含工坊编程的船）直接返回，永不自动关机。 */
	public static void tickShip(ServerLevel level, long shipId, Vec3 pos, Vec3 vel, long now) {
		if (level == null || shipId <= 0L || pos == null) return;
		if (!AiCombatMass.isTaovAi(shipId)) return;
		ConcurrentHashMap<Long, AiRadarEvadeState> byShip = STATES.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
		AiRadarEvadeState st = byShip.get(shipId);
		boolean firstSeen = st == null;
		if (firstSeen) {
			st = new AiRadarEvadeState();
			st.sweepUntil = now + SWEEP_WINDOW;
			byShip.put(shipId, st);
		}
		if (st.sweepPending && st.phase == AiRadarEvadePhase.OPEN && now >= st.nextSweep) {
			sweep(level, shipId, st, now);
		}
		// 首见这一拍只做复开：刚开机预热的雷达不在同一拍又被关掉。
		if (firstSeen) return;
		ArmThreat threat = AiArmThreat.scan(level, shipId, pos, vel, now);
		step(level, shipId, st, threat, now);
	}

	/**
	 * 首见复开：本船"关着、不在冷却、不是用户关机"的雷达单参开机。
	 * 看不到雷达方块或有雷达还在冷却时，在 {@link #SWEEP_WINDOW} 内每 {@link #SWEEP_RETRY} 拍补一次。
	 */
	static void sweep(ServerLevel level, long shipId, AiRadarEvadeState st, long now) {
		List<BlockEntity> radars = radarsOf(level, shipId);
		boolean cooling = false;
		int opened = 0;
		for (BlockEntity be : radars) {
			if (isRadiating(be) || isUserOff(be)) continue;
			if (isCooling(be)) {
				cooling = true;
				continue;
			}
			power(be, true);
			opened++;
		}
		st.sweepOpened += opened;
		if (opened > 0) {
			note(shipId, st, now, "-> first-seen reopen " + opened + " radars");
		}
		if ((radars.isEmpty() || cooling) && now < st.sweepUntil) {
			st.nextSweep = now + SWEEP_RETRY;
			return;
		}
		st.sweepPending = false;
	}

	/** 状态机一步（已确认是 AI 船、首见已做完）。 */
	static void step(ServerLevel level, long shipId, AiRadarEvadeState st, ArmThreat threat, long now) {
		// if/else 而不是 enum switch：enum switch 会生成合成内部类 AiRadarEvade$1（本项目 tick 路径只用顶层类）。
		if (st.phase == AiRadarEvadePhase.OPEN) {
			stepOpen(level, shipId, st, threat, now);
		} else if (st.phase == AiRadarEvadePhase.SILENT) {
			if (threat != null) extend(shipId, st, threat, now);
			if (now >= st.until) {
				st.phase = AiRadarEvadePhase.REOPEN_PENDING;
				st.pendingSince = now;
			}
		} else if (st.phase == AiRadarEvadePhase.REOPEN_PENDING) {
			if (threat != null) {
				st.phase = AiRadarEvadePhase.SILENT;
				extend(shipId, st, threat, now);
				return;
			}
			if (now - st.pendingSince < REOPEN_QUIET) return;
			reopen(level, shipId, st, now);
		}
	}

	private static void stepOpen(ServerLevel level, long shipId, AiRadarEvadeState st, ArmThreat threat, long now) {
		if (threat == null) return;
		if (st.evades >= MAX_EVADES) {
			note(shipId, st, now, head(threat) + " -> evade budget spent");
			return;
		}
		if (threat.distance() <= ArmSeeker.COMMIT_RANGE + SAFETY_MARGIN) {
			note(shipId, st, now, head(threat) + " -> too late");
			return;
		}
		List<BlockEntity> radars = radarsOf(level, shipId);
		st.silenced.clear();
		for (BlockEntity be : radars) {
			if (!isRadiating(be)) continue;
			st.silenced.add(be.getBlockPos());
			power(be, false);
		}
		if (st.silenced.isEmpty()) return;
		st.evades++;
		st.phase = AiRadarEvadePhase.SILENT;
		st.until = untilFor(threat, now);
		st.armUuid = threat.missileUuid();
		note(shipId, st, now, head(threat) + " -> SILENT until " + st.until);
	}

	/** SILENT 期间又有来袭：只往后延，不算新的一次躲避。 */
	private static void extend(long shipId, AiRadarEvadeState st, ArmThreat threat, long now) {
		long next = untilFor(threat, now);
		if (next > st.until) st.until = next;
		if (threat.missileUuid() != null && !threat.missileUuid().equals(st.armUuid)) {
			st.armUuid = threat.missileUuid();
			note(shipId, st, now, head(threat) + " -> SILENT until " + st.until);
		}
	}

	private static void reopen(ServerLevel level, long shipId, AiRadarEvadeState st, long now) {
		List<BlockEntity> radars = radarsOf(level, shipId);
		int opened = 0;
		int missing = 0;
		for (BlockPos pos : st.silenced) {
			BlockEntity be = find(radars, pos);
			if (be == null) {
				missing++;
				continue;
			}
			if (isUserOff(be) || isRadiating(be)) continue;
			power(be, true);
			opened++;
		}
		st.silenced.clear();
		st.phase = AiRadarEvadePhase.OPEN;
		st.armUuid = null;
		if (missing > 0) {
			// 方块暂时看不到（区块未加载）：交给补扫，避免永久关机。
			st.sweepPending = true;
			st.sweepUntil = now + SWEEP_WINDOW;
			st.nextSweep = now + SWEEP_RETRY;
		}
		note(shipId, st, now, "-> REOPEN " + opened + " radars" + (missing > 0 ? " (" + missing + " not loaded)" : ""));
	}

	public static long untilFor(ArmThreat threat, long now) {
		long span = (long) Math.max(0, threat.etaTicks()) + EmitterWatch.MEMORY_TICKS + EXTRA_TICKS;
		return now + Math.min(UNTIL_CAP, span);
	}

	private static String head(ArmThreat threat) {
		return "arm=" + threat.missileUuid() + " dist=" + Math.round(threat.distance());
	}

	private static void note(long shipId, AiRadarEvadeState st, long now, String text) {
		st.lastNote = text;
		st.notes++;
		if (st.lastLogTick == Long.MIN_VALUE || now - st.lastLogTick >= LOG_EVERY || now < st.lastLogTick) {
			st.lastLogTick = now;
			LOG.info("[radar-evade] ship={} {}", shipId, text);
		}
	}

	/** 本船搜索 / 跟踪 / 机载雷达：船坞 AABB + 只读已有方块实体（不读辐射源索引）。 */
	static List<BlockEntity> radarsOf(ServerLevel level, long shipId) {
		List<BlockEntity> out = new ArrayList<>();
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
		if (ship == null) return out;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) return out;
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yardLevel == null) yardLevel = level;
		ExistingBlockEntities.forEachBox(yardLevel,
				(int) Math.floor(yard.minX), (int) Math.floor(yard.minY), (int) Math.floor(yard.minZ),
				(int) Math.ceil(yard.maxX), (int) Math.ceil(yard.maxY), (int) Math.ceil(yard.maxZ),
				be -> {
					if (isRadar(be)) out.add(be);
				});
		return out;
	}

	private static BlockEntity find(List<BlockEntity> radars, BlockPos pos) {
		for (BlockEntity be : radars) {
			if (pos.equals(be.getBlockPos())) return be;
		}
		return null;
	}

	static boolean isRadar(BlockEntity be) {
		if (be == null || be.isRemoved()) return false;
		return be instanceof SearchRadarBlockEntity
				|| be instanceof TrackingRadarBlockEntity
				|| be instanceof AirborneRadarBlockEntity;
	}

	/** 开着或在预热中（机载雷达无预热）。 */
	static boolean isRadiating(BlockEntity be) {
		if (be instanceof SearchRadarBlockEntity r) return r.isPowered() || r.isWarmingUp();
		if (be instanceof TrackingRadarBlockEntity r) return r.isPowered() || r.isWarmingUp();
		if (be instanceof AirborneRadarBlockEntity r) return r.isPowered();
		return false;
	}

	static boolean isCooling(BlockEntity be) {
		if (be instanceof SearchRadarBlockEntity r) return r.isCoolingDown();
		if (be instanceof TrackingRadarBlockEntity r) return r.isCoolingDown();
		return false;
	}

	static boolean isUserOff(BlockEntity be) {
		return be instanceof AirborneRadarBlockEntity r && r.isUserPowerOff();
	}

	/** 只用单参 setPowered：不写机载雷达的 userPowerOff 存档位。 */
	private static void power(BlockEntity be, boolean on) {
		if (be instanceof SearchRadarBlockEntity r) r.setPowered(on);
		else if (be instanceof TrackingRadarBlockEntity r) r.setPowered(on);
		else if (be instanceof AirborneRadarBlockEntity r) r.setPowered(on);
	}

	public static AiRadarEvadeState state(ResourceKey<Level> dim, long shipId) {
		ConcurrentHashMap<Long, AiRadarEvadeState> byShip = dim == null ? null : STATES.get(dim);
		return byShip == null ? null : byShip.get(shipId);
	}

	/** 与 {@code SensorAiLease.release} 同处：船从 VsShipCache 消失。 */
	public static void releaseShip(long shipId) {
		if (shipId == 0L) return;
		for (ConcurrentHashMap<Long, AiRadarEvadeState> map : STATES.values()) map.remove(shipId);
		AiArmThreat.releaseShip(shipId);
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim == null) return;
		STATES.remove(dim);
		AiArmThreat.clearDimension(dim);
	}

	public static void clearAll() {
		STATES.clear();
		AiArmThreat.clearAll();
		AiArmWarn.clearAll();
	}
}
