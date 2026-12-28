package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.combat.ShipDamageFraction;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TAOV AI 血条是 VS 质量，HE 常把方块换成低抗爆实心块，质量几乎不掉。
 * 对本模组导弹/炸弹命中的 AI 船记一笔「等效质量」，只改 AI 管理器的 HP/沉没判定。
 */
public final class AiCombatMass {

	private static final double CAP = 0.95;
	public static final double ORDINANCE_HE_FRACTION = 0.85;
	public static final double NAVAL_CANNON_FRACTION = 0.20;
	/** 巨炮高爆：相对 TAOV AI 最大等效质量 15%。其它巨炮弹仍 20%。 */
	public static final double NAVAL_HE_FRACTION = 0.15;
	private static final double HIT_NEAR_M = 40.0;
	/**
	 * CBU-AT（用户 11-06："这个炸弹对 AI 坦克有伤害加成"；问答定：所有集束弹、直接命中每颗 50%）：集束子弹炸在本模组地面 AI 车
	 * （GV 坦克 / 步战车）车体上或离车体包围盒 {@link #BOMBLET_DIRECT_M} 米内 = 破甲，每颗扣血条 {@link #BOMBLET_DIRECT_FRACTION}
	 * （约一半：两颗 = 105% = {@link #SPAN_CAP}，正好越过 TAOV 严格小于的沉没线；正 50% 两颗只到线上，死不死看碎块）；
	 * 更远的近失、以及其它 AI 船照旧按威力（子弹 4 → 8%）。
	 */
	public static final double BOMBLET_DIRECT_M = 4.0, BOMBLET_DIRECT_FRACTION = 0.525;
	/** 地面 AI 车判定，由地面包开服时注册（{@code ai.ground.GroundArmorProbe}），本包不依赖地面包；没注册 = 不加成。 */
	private static volatile java.util.function.LongPredicate groundAi;
	private static final ConcurrentHashMap<Long, AiCombatDebit> BY_SHIP = new ConcurrentHashMap<>();
	/**
	 * TAOV 血条总量（等效质量单位）：initialMass − 沉没线，由 MixinAIManagerCombatMass 每 4 tick 报上来。
	 * 有它时每发武器扣的是"血条的百分比"（用户 10-20：不管虚拟血量多大、船体多硬，保证百分比）；
	 * 方块被炸掉减少的 VS 质量照样另外掉血。没报上来之前退回按 VS 质量算。
	 */
	private static final ConcurrentHashMap<Long, Double> HP_SPAN = new ConcurrentHashMap<>();
	/** 按血条扣时账上最多记到血条的 105%：保证能越过沉没线。 */
	private static final double SPAN_CAP = 1.05;
	private static final ConcurrentHashMap<Long, Long> DEBITED_THIS_TICK = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> HEAT_TICK = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> GAS_TICK = new ConcurrentHashMap<>();

	private static final AtomicBoolean RESOLVED = new AtomicBoolean();
	private static volatile Method isAiMethod;
	private static volatile Method discardMethod;
	private static volatile Object aiManager;
	private static final ThreadLocal<Boolean> SUPPRESS_CRASH = ThreadLocal.withInitial(() -> Boolean.FALSE);
	private static final ThreadLocal<Boolean> SINKING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	private AiCombatMass() {}

	public static void beginNukeSink() {
		SUPPRESS_CRASH.set(Boolean.TRUE);
	}

	public static void endNukeSink() {
		SUPPRESS_CRASH.remove();
	}

	public static boolean suppressCrashExplode() {
		return Boolean.TRUE.equals(SUPPRESS_CRASH.get());
	}

	public static void sinkNow(long shipId, double vsMass) {
		applyFraction(shipId, vsMass, SPAN_CAP);
	}

	/** Mixin 报血条总量（initialMass − massDeadline·initialMass）。 */
	public static void noteHpSpan(long shipId, double span) {
		if (shipId <= 0L || !Double.isFinite(span) || span <= 1.0e-6) return;
		HP_SPAN.put(shipId, span);
	}

	/** GV-16: the TAOV bar span of this ship is known (else a hit is a fraction of the mass passed in — VsPhysics.mass answers 100 t by default). */
	public static boolean spanKnown(long shipId) {
		return HP_SPAN.containsKey(shipId);
	}

	public static void sinkNow(@Nullable ServerLevel level, long shipId, double vsMass) {
		sink(level, shipId, vsMass, false);
	}

	public static void sinkExact(ServerLevel level, long shipId, double vsMass) {
		sink(level, shipId, vsMass, true);
	}

	private static void sink(@Nullable ServerLevel level, long shipId, double vsMass, boolean exact) {
		SINKING.set(Boolean.TRUE);
		try {
			double removed = applyFraction(shipId, vsMass, SPAN_CAP, exact ? null : level, null, null, false);
			if (level != null && shipId > 0L) {
				try {
					ShipDamageEvents.sink(level, shipId, null, removed);
				} catch (Throwable t) {
					RadarAddonMod.LOGGER.warn("船体损伤事件失败 ship={}: {}", shipId, t.toString());
				}
			}
		} finally {
			SINKING.remove();
		}
	}

	public static boolean discardAi(long shipId) {
		return discardAi(null, shipId);
	}

	public static boolean discardAi(@Nullable ServerLevel level, long shipId) {
		if (shipId <= 0L) return false;
		return discardExact(level, canonical(level, shipId));
	}

	/** For callers that verified the original hull instance. Never redirect a wreck to a live group member. */
	public static boolean discardExact(@Nullable ServerLevel level, long shipId) {
		if (shipId <= 0L) return false;
		ensureAi();
		Method m = discardMethod;
		Object mgr = aiManager;
		if (m == null || mgr == null) return false;
		try {
			m.invoke(mgr, shipId);
		} catch (Throwable t) {
			return false;
		}
		if (level != null) {
			try {
				ShipDamageEvents.discarded(level, shipId);
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("船体丢失事件失败 ship={}: {}", shipId, t.toString());
			}
		}
		return true;
	}

	/**
	 * AH-1 (user 11-03 "AI 飞机都不扣血"): an AI aircraft is several VS ships (ControlCraft flaps / rudders / gear,
	 * Clockwork rotors). The TAOV manager reads its own ship's account only: {@code effectiveMass(getShipOrGroundID())},
	 * and it reports its HP span ({@link #noteHpSpan}) under that id every 4 ticks. A hit on a sub-ship was booked under
	 * the sub-ship's id and never reached the bar. The member of the airframe group (OwnAirframe) that reports a span is
	 * the manager's ship; with none known (no report yet) the id is unchanged.
	 */
	public static long canonical(@Nullable ServerLevel level, long shipId) {
		if (shipId <= 0L || HP_SPAN.containsKey(shipId) || level == null) return shipId;
		long[] group = com.yourname.radaraddon.radar.OwnAirframe.members(level, shipId);
		for (long id : group) {
			if (id != shipId && HP_SPAN.containsKey(id)) {
				com.yourname.radaraddon.destruction.TerminalDiag.note("ai_sub_ship",
						"ai-combat-mass sub-ship " + shipId + " booked to its AI manager's ship " + id);
				return id;
			}
		}
		return shipId;
	}

	public static double effectiveMass(long shipId, double vsMass) {
		AiCombatDebit d = BY_SHIP.get(shipId);
		if (d == null) return vsMass;
		return Math.max(1.0, vsMass - d.debit());
	}

    /** Campaign wear is a fraction of the TAOV bar, which can differ from the current physical mass. */
    public static double groundWear(long shipId) {
        AiCombatDebit d=BY_SHIP.get(shipId);
        if(d==null)return 0;
        return Math.min(1,d.debit()/HP_SPAN.getOrDefault(shipId,d.baseline()));
    }

    /** Rebind saved wear without replaying the hit or issuing damage credit. Never reduce newer damage here. */
    public static boolean restoreGroundWear(long shipId,double fraction) {
        Double span=HP_SPAN.get(shipId);
        if(span==null || !(fraction>0 && fraction<1))return false;
        BY_SHIP.compute(shipId,(id,d)->{
            double debit=span*fraction;
            if(d!=null && d.debit()>=debit)return d;
            return new AiCombatDebit(d==null?span:d.baseline(),debit);
        });
        return true;
    }

    /** Refund just the field repair, never a destroyed vehicle or another ship's account. */
    public static void repairGroundWear(long shipId,double fraction) {
        if(!(fraction>0 && fraction<=1))return;
        BY_SHIP.computeIfPresent(shipId,(id,d)->{
            double span=HP_SPAN.getOrDefault(id,d.baseline());
            if(d.debit()>=span)return d;
            double left=d.debit()-span*fraction;
            return left>1e-6?new AiCombatDebit(d.baseline(),left):null;
        });
    }

	public static boolean hasDebit(long shipId) {
		return BY_SHIP.containsKey(shipId);
	}

	public static boolean belowDeadline(long shipId, double vsMass, double initialMass, double massDeadline) {
		if (initialMass <= 1.0e-3) return false;
		double deadline = massDeadline * initialMass;
		return effectiveMass(shipId, vsMass) < deadline;
	}

	/** 船已从 VS 船表消失（删除/回收）：丢掉它的等效质量账。由 {@code VsShipCache} 释放路径调用。 */
	public static void clear(long shipId) {
		if (shipId <= 0L) return;
		BY_SHIP.remove(shipId);
		HP_SPAN.remove(shipId);
		HEAT_TICK.remove(shipId);
		GAS_TICK.remove(shipId);
	}

	/** 关服：船 id 在换存档后会复用，账必须清空。 */
	public static void clearAll() {
		RESOLVED.set(false);
		aiManager = null;
		discardMethod = isAiMethod = null;
		BY_SHIP.clear();
		HP_SPAN.clear();
		DEBITED_THIS_TICK.clear();
		HEAT_TICK.clear();
		GAS_TICK.clear();
	}

	public static void onBurst(LevelAccessor world, double x, double y, double z, float power, @Nullable Entity source) {
		onBurst(world, x, y, z, power, source, 0L);
	}

	public static void onBurst(LevelAccessor world, double x, double y, double z, float power,
							   @Nullable Entity source, long preferredShipId) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (source != null && !WeaponFxGate.isOurWeapon(source)) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		float p = Math.max(0.0F, power);
		if (p < 1.0F) return;

		Vec3 at = new Vec3(x, y, z);
        // Additional hull debits are not additional explosions. Non-null sources have the
        // same receipt as the primary destruction request. Anonymous children are handled
        // exclusively by WeaponDestruction, which assigns a separate UUID to each bomblet.
        if(source!=null&&preferredShipId==0L){
            Vec3 burst=com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(sl,at);
            if(burst!=null)com.yourname.radaraddon.campaign.RegionOrders.splash(sl,burst,p*2,
                com.yourname.radaraddon.destruction.WeaponDestruction.mainBlastId(source.getUUID()),false);
        }
		Object ship = resolveAiShip(sl, at, preferredShipId);
		long shipId = VsPhysics.shipId(ship);
		if (ship == null || shipId <= 0L || !isTaovAi(shipId)) return;

		long tick = sl.getGameTime();
		long dedupe = mix(sourceKey(source), shipId);
		Long prev = DEBITED_THIS_TICK.put(dedupe, tick);
		if (prev != null && prev == tick) return;
		if (DEBITED_THIS_TICK.size() > 4096) {
			DEBITED_THIS_TICK.entrySet().removeIf(e -> tick - e.getValue() > 2L);
		}

		applyFraction(shipId, VsPhysics.mass(ship), burstFraction(sl, ship, shipId, p, source), sl, source, at, false);
	}

	/** 注册地面 AI 车判定（null = 清除）。 */
	public static void groundAi(@Nullable java.util.function.LongPredicate test) {
		groundAi = test;
	}

	/** 一颗集束子弹对这条 AI 船扣血条的比例：地面 AI 车且离车体 ≤ {@link #BOMBLET_DIRECT_M} 米 → 破甲；否则 {@code base}。 */
	public static double bombletFraction(boolean groundVehicle, double hullDist, double base) {
		return groundVehicle && hullDist <= BOMBLET_DIRECT_M ? Math.max(base, BOMBLET_DIRECT_FRACTION) : base;
	}

	/**
	 * 集束子弹（没有来源实体，每颗独立）：与 {@link #onBurst} 同一套认船 / 扣血 / 事件，只是打中地面 AI 车时按 {@link #bombletFraction} 破甲。
	 * {@code ClusterSubOps.detonate} 调。
	 */
	public static void onBomblet(LevelAccessor world, double x, double y, double z, float power) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		float p = Math.max(0.0F, power);
		if (p < 1.0F) return;
		Vec3 at = new Vec3(x, y, z);
		Object ship = resolveAiShip(sl, at, 0L);
		long shipId = VsPhysics.shipId(ship);
		if (ship == null || shipId <= 0L || !isTaovAi(shipId)) return;
		double base = burstFraction(sl, ship, shipId, p, null);
		java.util.function.LongPredicate g = groundAi;
		boolean ground = g != null && (g.test(shipId) || g.test(canonical(sl, shipId)));
		double f = bombletFraction(ground, ground ? hullDist(ship, null, at) : Double.POSITIVE_INFINITY, base);
		applyFraction(shipId, VsPhysics.mass(ship), f, sl, null, at, false);
	}

	/**
	 * BAL-2: a small air-defence warhead (MANPADS / SRAAM / MRAAM / SAM) takes only its tier's share of a ship's bar;
	 * against an aircraft, and for every other weapon, the old power ladder is unchanged.
	 */
	static double burstFraction(ServerLevel sl, Object ship, long shipId, float power, @Nullable Entity source) {
		double base = fractionForPower(power);
		AirDefenseTier tier = AirDefenseHit.tierOf(source);
		if (tier == AirDefenseTier.NONE) return base;
		return tier.fraction(base, AirDefenseHit.hullLike(sl, ship, shipId));
	}

	public static void onPercent(LevelAccessor world, double x, double y, double z,
			@Nullable Entity source, long preferredShipId, double fraction) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (source != null && !WeaponFxGate.isOurWeapon(source)) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		if (fraction <= 0.0 || !Double.isFinite(fraction)) return;

		Vec3 at = new Vec3(x, y, z);
		Object ship = resolveAiShip(sl, at, preferredShipId);
		long shipId = VsPhysics.shipId(ship);
		if (ship == null || shipId <= 0L || !isTaovAi(shipId)) return;

		long tick = sl.getGameTime();
		long dedupe = mix(sourceKey(source), shipId);
		Long prev = DEBITED_THIS_TICK.put(dedupe, tick);
		if (prev != null && prev == tick) return;
		if (DEBITED_THIS_TICK.size() > 4096) {
			DEBITED_THIS_TICK.entrySet().removeIf(e -> tick - e.getValue() > 2L);
		}

		applyFraction(shipId, VsPhysics.mass(ship), fraction, sl, source, at, true);
	}

	/**
	 * 喷火器持续灼烧：每船最多每 10 tick 扣一次等效质量（约 1.6%/s），
	 * 和导弹 {@link #onBurst} 同一套 HP / 沉没判定。
	 */
	public static void onSustainedHeat(LevelAccessor world, double x, double y, double z, @Nullable Entity source) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (source != null && !WeaponFxGate.isOurWeapon(source)) {
			return;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			return;
		}
		Vec3 at = new Vec3(x, y, z);
		Object ship = VsPhysics.shipAt(sl, BlockPos.containing(at));
		long shipId = VsPhysics.shipId(ship);
		if (ship == null || shipId <= 0L) {
			return;
		}
		if (!isTaovAi(shipId)) {
			return;
		}
		long tick = sl.getGameTime();
		Long prev = HEAT_TICK.put(shipId, tick);
		if (prev != null && tick - prev < 10L) {
			return;
		}
		if (HEAT_TICK.size() > 2048) {
			HEAT_TICK.entrySet().removeIf(e -> tick - e.getValue() > 40L);
		}
		applyFraction(shipId, VsPhysics.mass(ship), 0.008, sl, source, at, false);
	}

	/**
	 * 毒气云：范围内 TAOV AI 船每 10 tick 扣一次等效质量（0.4%/10t = 0.8%/s）。
	 * 多朵毒雾共用 {@link #GAS_TICK}，不会叠加快扣。
	 */
	public static void onGasCloud(ServerLevel sl, Vec3 center, double radius, @Nullable Entity source) {
		if (sl == null || sl.isClientSide() || center == null) {
			return;
		}
		if (!Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)) {
			return;
		}
		double r = Math.max(4.0, radius);
		for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, center, r + 48.0, Double.NEGATIVE_INFINITY)) {
			if (ship == null || ship.id() <= 0L) {
				continue;
			}
			double hitR = r + ship.maxDim() * 0.45;
			if (center.distanceToSqr(ship.pos()) > hitR * hitR) {
				continue;
			}
			AiGasBlind.mark(ship.id(), sl.getGameTime());
			drainGas(sl, ship.id(), source, center);
		}
	}

	/** 单船毒气扣血。同一 tick 窗口内第二次调用直接跳过。 */
	public static void drainGas(ServerLevel sl, long shipId) {
		drainGas(sl, shipId, null, null);
	}

	public static void drainGas(ServerLevel sl, long shipId, @Nullable Entity source, @Nullable Vec3 center) {
		if (sl == null || sl.isClientSide() || shipId <= 0L || !isTaovAi(shipId)) {
			return;
		}
		long tick = sl.getGameTime();
		if (GAS_TICK.size() > 2048) {
			GAS_TICK.entrySet().removeIf(e -> tick - e.getValue() > 40L);
		}
		Long prev = GAS_TICK.put(shipId, tick);
		if (prev != null && tick - prev < 10L) {
			return;
		}
		Object raw = VS2ReflectionHelper.getShipById(sl, shipId);
		if (raw == null) {
			return;
		}
		applyFraction(shipId, VsPhysics.mass(raw), 0.004, sl, source, center, false);
	}

	/**
	 * 近防炮 hitscan：按 TAOV 等效质量扣血。飞机更快，水面舰只啃一层。
	 * 多座炮同一 tick 允许叠加。
	 */
    public static void onCiwsHit(ServerLevel sl, long shipId, boolean aircraft) {
        onCiwsHitApplied(sl, shipId, aircraft);
    }

    /** Remote combat is already resolved against an identified AI hull. Never find
     * a replacement by proximity, nor treat a damage tick as a physical explosion. */
    public static void remoteLoss(ServerLevel level,long id,double fraction){
        if(id<=0 || !Double.isFinite(fraction) || fraction<=0 || !isTaovAi(id))return;
        var hull=VsPhysics.loadedShipById(level,id);
        if(hull==null || VsPhysics.shipId(hull)!=id)return;
        applyFraction(id,VsPhysics.mass(hull),Math.min(1,fraction),level,null,VsPhysics.worldPos(hull),false);
    }

    /** The existing damage route, returning only the fraction actually debited (zero at the cap). */
    public static double onCiwsHitApplied(ServerLevel sl, long shipId, boolean aircraft) {
        if (sl == null || sl.isClientSide() || shipId <= 0L || !isTaovAi(shipId)) return 0;
        Object raw = VS2ReflectionHelper.getLoadedShipById(sl, shipId);
        if (raw == null) raw = VS2ReflectionHelper.getShipById(sl, shipId);
        if (raw == null) return 0;
        Vec3 at = VsPhysics.worldPos(raw);
        double removed = applyFraction(shipId, VsPhysics.mass(raw), aircraft ? com.yourname.radaraddon.combat.CombatRangeConfig.CIWS_AIR_HP_SHARE : 0.002, sl, null, at, false);
        AiCombatDebit debit = BY_SHIP.get(canonical(sl, shipId));
        return debit == null ? 0 : ShipDamageFraction.posted(removed, debit.baseline());
    }

	static double applyFraction(long shipId, double vsMass, double fraction) {
		return applyFraction(shipId, vsMass, fraction, null, null, null, false);
	}

	static double applyFraction(long shipId, double vsMass, double fraction,
			@Nullable ServerLevel level, @Nullable Entity source, @Nullable Vec3 at, boolean zone) {
		if (shipId <= 0L || fraction <= 0.0 || !Double.isFinite(vsMass)) return 0.0;
		// AH-1: the debit goes to the ship whose TAOV AI manager reads it (see canonical), not a flap / rotor sub-ship.
		if (level != null) shipId = canonical(level, shipId);
		double[] added = new double[1];
		double[] baseline = new double[1];
		Double span = HP_SPAN.get(shipId);
		BY_SHIP.compute(shipId, (id, cur) -> {
			double base = cur == null ? Math.max(vsMass, 1.0) : cur.baseline();
			// Known TAOV bar: a fraction of the bar, whatever its virtual HP; otherwise a fraction of VS mass as before.
			double unit = span != null ? span : base;
			baseline[0] = unit;
			double prev = cur == null ? 0.0 : cur.debit();
			double next = Math.min(prev + unit * fraction, span != null ? unit * SPAN_CAP : base * CAP);
			added[0] = Math.max(0.0, next - prev);
			return new AiCombatDebit(base, next);
		});
		double removed = added[0];
		double posted = ShipDamageFraction.posted(removed, baseline[0]);
		if (posted > 0.0 && level != null && !Boolean.TRUE.equals(SINKING.get())) {
			try {
				ShipDamageEvents.mass(level, shipId, source, posted);
				com.yourname.radaraddon.campaign.DispatchCombat.hull(level,shipId,source,posted);
				com.yourname.radaraddon.observer.ReplayCombatHooks.contact(level,source,shipId,at);
                if (source != null) com.yourname.radaraddon.deadlystrike.DsLearnHits.ship(
                        level, source.getUUID(), shipId, posted, false);
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("船体损伤事件失败 ship={}: {}", shipId, t.toString());
			}
		}
		if (removed < 1.0 || level == null) return removed;
		// TC-1: a TAOV AI hull hit is often settled here only (air burst, nothing dosed, hull recycled before the
		// destruction job ran): DestructionTrace prints nothing for it, so 58/70 fleet DETONATEs of 11-02 had no result line.
		com.yourname.radaraddon.destruction.TerminalDiag.note("ai_combat_mass", String.format(java.util.Locale.ROOT,
				"ai-combat-mass ship=%d fraction=%.3f removed=%.1f posted=%.4f source=%s at=%s",
				shipId, fraction, removed, posted, source == null ? "none" : source.getType().toShortString(),
				at == null ? "null" : String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", at.x, at.y, at.z)));
		TaovHitCredit.note(level, shipId, source, added[0]);
		if (zone && at != null) {
			com.yourname.radaraddon.strike.StrikeZoneOps.noteWeapon(level, at, source,
					(float) Math.min(24.0, fraction * 80.0));
		}
		return removed;
	}

	/**
	 * 每发命中扣 TAOV 血条的比例（用户 10-20，"比较弱的 AI 船"几发沉；炸掉方块另外掉血）：
	 * 中型航弹(7) 5 发，AGM(12/14)、集束(10) 5 发，重型航弹/鱼雷(18) 3 发，
	 * 垂发巡航/JDAM/反舰导弹(20-26) 2-3 发，28 以上 2 发。
	 */
	public static double fractionForPower(float power) {
		if (power >= 28.0F) return 0.50;
		if (power >= 20.0F) return 0.40;
		if (power >= 15.0F) return 0.34;
		if (power >= 10.0F) return 0.22;
		if (power >= 6.0F) return 0.20;
		return 0.08;
	}

	public static boolean isTaovAi(long shipId) {
		return Boolean.TRUE.equals(taovMembership(shipId));
	}

	/** A failed roster query cannot confirm a kill in a replay. */
	public static boolean confirmedAbsent(long shipId) {
		return Boolean.FALSE.equals(taovMembership(shipId));
	}

	@Nullable private static Boolean taovMembership(long shipId) {
		if (shipId <= 0L) return null;
		ensureAi();
		Method m = isAiMethod;
		Object mgr = aiManager;
		if (m == null || mgr == null) return null;
		try {
			Object r = m.invoke(mgr, shipId);
			return r instanceof Boolean b ? b : null;
		} catch (Throwable t) {
			return null;
		}
	}

	private static void ensureAi() {
		if (RESOLVED.get()) return;
		synchronized (AiCombatMass.class) {
			if (RESOLVED.get()) return;
			try {
				Class<?> clz = Class.forName("com.verr1.taov.unstable.AIServer");
				Field f = clz.getField("MANAGER");
				Object mgr = f.get(null);
				if (mgr != null) {
					isAiMethod = mgr.getClass().getMethod("isAI", long.class);
					try {
						discardMethod = mgr.getClass().getMethod("discard", long.class);
					} catch (Throwable ignored) {
					}
					aiManager = mgr;
				}
			} catch (Throwable ignored) {
			}
			RESOLVED.set(aiManager != null && discardMethod != null && isAiMethod != null);
		}
	}

	private static long sourceKey(@Nullable Entity source) {
		// Source-less submunitions are independent events, not one shared zero-ID weapon.
		if (source == null) return java.util.concurrent.ThreadLocalRandom.current().nextLong();
		return source.getUUID().getLeastSignificantBits() ^ source.getUUID().getMostSignificantBits();
	}

    public static long primaryAiShip(ServerLevel level,Vec3 at){return VsPhysics.shipId(resolveAiShip(level,at,0));}

	private static long mix(long a, long b) {
		return a * 31L + b;
	}

	/**
	 * 爆心格未必在船体素上（引信/跳飞/近炸）。无制导巨炮弹也没有 {@code target_ship}。
	 * 先认爆心船，再认 preferred，再扫附近 TAOV AI。
	 */
	@Nullable
	private static Object resolveAiShip(ServerLevel sl, Vec3 at, long preferredShipId) {
		Object ship = VsPhysics.shipAt(sl, BlockPos.containing(at));
		long id = VsPhysics.shipId(ship);
		if (id > 0L && isTaovAi(id)) {
			return ship;
		}
		if (preferredShipId > 0L && isTaovAi(preferredShipId)) {
			Object pref = VS2ReflectionHelper.getLoadedShipById(sl, preferredShipId);
			if (pref == null) {
				pref = VS2ReflectionHelper.getShipById(sl, preferredShipId);
			}
			if (pref != null && nearShip(pref, at, HIT_NEAR_M)) {
				return pref;
			}
		}
		Object best = null;
		double bestDist = HIT_NEAR_M;
		for (VsShipCache.CachedShip cached : VsShipCache.queryAround(sl, at, HIT_NEAR_M + 48.0, Double.NEGATIVE_INFINITY)) {
			if (cached == null || cached.id() <= 0L || !isTaovAi(cached.id())) {
				continue;
			}
			Object raw = VS2ReflectionHelper.getLoadedShipById(sl, cached.id());
			if (raw == null) {
				raw = VS2ReflectionHelper.getShipById(sl, cached.id());
			}
			if (raw == null) {
				continue;
			}
			double dist = hullDist(raw, cached, at);
			if (dist < bestDist) {
				bestDist = dist;
				best = raw;
			}
		}
		return best;
	}

	private static double hullDist(Object ship, VsShipCache.CachedShip cached, Vec3 at) {
		try {
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box != null) {
				Vec3 c = new Vec3(
						Mth.clamp(at.x, box.minX, box.maxX),
						Mth.clamp(at.y, box.minY, box.maxY),
						Mth.clamp(at.z, box.minZ, box.maxZ));
				return c.distanceTo(at);
			}
		} catch (Throwable ignored) {
		}
		Vec3 pos = cached != null ? cached.pos() : VsPhysics.worldPos(ship);
		return pos == null ? Double.POSITIVE_INFINITY : pos.distanceTo(at);
	}

	private static boolean nearShip(@Nullable Object ship, Vec3 at, double radius) {
		if (ship == null || at == null) return false;
		try {
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box != null) return box.inflate(radius).contains(at);
			Vec3 pos = VsPhysics.worldPos(ship);
			return pos != null && pos.distanceToSqr(at) <= radius * radius;
		} catch (Throwable t) {
			return false;
		}
	}
}
