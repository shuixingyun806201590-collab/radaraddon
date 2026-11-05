package com.yourname.radaraddon.aps;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 交战分配：优先拦截「瞄向本舰 / 高速接近本舰」的来袭弹。
 * 垂发拦截弹由 {@link ApsFireControl} 发射；近距末层由 {@link CiwsGunControl} 分给近防炮。
 * 台账在 {@link EcsEngageBook}，按维度和台址分开；“已在打”按维度全局查，同船多台不重复发射。
 * 目标消失只记失联，不记击杀，也不删已经飞出的拦截弹。拦截弹所在区段卸载不算拦截弹死亡。
 */
public final class ApsEngagementCoordinator {

    private static final int MAX_INFLIGHT = 8;
    private static final int AUTO_PER_TICK = 2;
    /** 来袭本舰：放宽到 45s / 400m（反导包线） */
    private static final double AUTO_TTI_INBOUND = 45;
    private static final double AUTO_DIST_INBOUND = 400;
    /** 一般接近：仍拦截 */
    private static final double AUTO_TTI_CLOSE = 28;
    private static final double AUTO_DIST_CLOSE = 400;

    private static final int ICPT_ALIVE = 0;
    private static final int ICPT_DEAD = 1;
    private static final int ICPT_UNKNOWN = 2;
    /** 拦截弹实体弱引用：int id 查不到时，用移除原因区分“区段卸载”与“已销毁”，用 UUID 找回重载后的实体。 */
    private static final Map<Integer, WeakReference<Entity>> INTERCEPTORS = new ConcurrentHashMap<>();

    private ApsEngagementCoordinator() {}

    private static EcsEngageBook.Station station(ServerLevel level, BlockPos pos) {
        return EcsEngageBook.station(level.dimension().location().toString(), pos);
    }

    private static Map<UUID, ApsEngagement> view(ServerLevel level, BlockPos ecsPos) {
        return EcsEngageBook.view(station(level, ecsPos));
    }

    public static void clear(ServerLevel level, BlockPos ecsPos) {
        if (level == null || ecsPos == null) return;
        for (ApsEngagement e : view(level, ecsPos).values()) INTERCEPTORS.remove(e.interceptorId());
        EcsEngageBook.clearStation(station(level, ecsPos));
    }

    public static void clearDimension(String dimension) {
        EcsEngageBook.clearDimension(dimension);
        INTERCEPTORS.values().removeIf(r -> {
            Entity e = r.get();
            return e == null || e.isRemoved();
        });
    }

    private static int interceptorState(ServerLevel level, int id) {
        Entity e = level.getEntity(id);
        if (e != null) return e.isAlive() ? ICPT_ALIVE : ICPT_DEAD;
        WeakReference<Entity> ref = INTERCEPTORS.get(id);
        Entity old = ref == null ? null : ref.get();
        if (old == null) return ICPT_UNKNOWN;
        Entity reloaded = level.getEntity(old.getUUID());
        if (reloaded != null) return reloaded.isAlive() ? ICPT_ALIVE : ICPT_DEAD;
        return old.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK ? ICPT_UNKNOWN : ICPT_DEAD;
    }

    /**
     * 威胁按逻辑身份解析：战役弹与运行时虚拟弹不在 {@code level.getEntity} 里（ECS-2 E0：旧版能看见却永远 invalidThreat）。
     * 拦截弹仍用 {@code level.getEntity}，它们是真实实体。
     */
    static Entity threatEntity(ServerLevel level, UUID threatId) {
        return com.yourname.radaraddon.ActiveMissileIndex.resolve(level, threatId);
    }

    private static boolean otherStationEngaged(ServerLevel level, BlockPos ecsPos, UUID threatId, long nowMs) {
        EcsEngageBook.Station by = EcsEngageBook.engagedBy(level.dimension().location().toString(), threatId, nowMs);
        return by != null && !by.equals(station(level, ecsPos));
    }

    /**
     * 台账老化。雷达失效、台停机时也要调用，失联行和死拦截弹不能因为不扫描就一直挂着。
     */
    public static void age(ServerLevel level, BlockPos ecsPos) {
        if (level == null || ecsPos == null) return;
        Map<UUID, ApsEngagement> map = view(level, ecsPos);
        if (map.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ApsEngagement>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ApsEngagement> en = it.next();
            ApsEngagement e = en.getValue();
            int icpt = e.interceptorId() == 0 ? ICPT_DEAD : interceptorState(level, e.interceptorId());
            boolean icptFlying = icpt == ICPT_ALIVE
                    || (icpt == ICPT_UNKNOWN && now - e.launchedAtMs() <= EcsEngageBook.MAX_FLIGHT_MS);
            if (e.status() == ApsEngStatus.LOST) {
                if (EcsEngageBook.lostExpired(e, icptFlying, now)) {
                    INTERCEPTORS.remove(e.interceptorId());
                    it.remove();
                }
                continue;
            }
            Entity threat = threatEntity(level, en.getKey());
            if (threat == null || !threat.isAlive()) {
                ApsEngStatus next = EcsEngageBook.absent(e.status());
                if (next == null) {
                    INTERCEPTORS.remove(e.interceptorId());
                    it.remove();
                } else {
                    en.setValue(e.withStatus(next, now));
                    ApsDiagLog.event(level, ecsPos, "ENGAGE",
                            "LOST unconfirmed id=" + shortId(e.threatId()) + " icpt=" + e.interceptorId());
                }
                continue;
            }
            if (e.status() == ApsEngStatus.LAUNCHED && !icptFlying) {
                ApsDiagLog.event(level, ecsPos, "ENGAGE",
                        "LOST interceptorDead id=" + shortId(e.threatId()) + " icpt=" + e.interceptorId()
                                + (icpt == ICPT_UNKNOWN ? " (unloaded, flight cap)" : ""));
                INTERCEPTORS.remove(e.interceptorId());
                it.remove();
            }
        }
    }

    public static ApsEngStatus statusOf(ServerLevel level, BlockPos ecsPos, UUID threatId) {
        if (level == null || ecsPos == null || threatId == null) return ApsEngStatus.TRACK;
        ApsEngagement e = view(level, ecsPos).get(threatId);
        return e == null ? ApsEngStatus.TRACK : e.status();
    }

    public static boolean tryEngage(ServerLevel level, BlockPos ecsPos, UUID threatId, boolean force) {
        if (level == null || threatId == null) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE", "FAIL null level/threat force=" + force);
            return false;
        }
        Entity threat = threatEntity(level, threatId);
        if (threat != null) {
            long ownShipId = 0L;
            Vec3 ownPos = com.yourname.radaraddon.vs2.VsShipCache.getRadarWorldPos(level, ecsPos);
            Object ownShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, ecsPos);
            if (ownShip != null) ownShipId = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ownShip);
            if (com.yourname.radaraddon.combat.IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, ownPos, threat)) {
                ApsDiagLog.event(level, ecsPos, "ENGAGE",
                        "FAIL iffOwnOrFriend id=" + shortId(threatId) + " force=" + force);
                return false;
            }
        }
        if (!ApsInterceptorGuidance.isValidThreat(threat)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE",
                    "FAIL invalidThreat id=" + shortId(threatId)
                            + " alive=" + (threat != null && threat.isAlive())
                            + " type=" + entityType(threat)
                            + " force=" + force);
            return false;
        }

        Map<UUID, ApsEngagement> map = view(level, ecsPos);
        long nowMs = System.currentTimeMillis();
        ApsEngagement cur = map.get(threatId);
        if (cur != null && (cur.status() == ApsEngStatus.LAUNCHED || cur.status() == ApsEngStatus.ASSIGNED)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE",
                    "SKIP alreadyEngaged id=" + shortId(threatId) + " st=" + cur.status() + " force=" + force);
            return false;
        }
        if (otherStationEngaged(level, ecsPos, threatId, nowMs)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE",
                    "SKIP engagedByOtherStation id=" + shortId(threatId) + " force=" + force);
            return false;
        }

        int inflight = 0;
        for (ApsEngagement e : map.values()) {
            if (e.status() == ApsEngStatus.LAUNCHED || e.status() == ApsEngStatus.ASSIGNED) inflight++;
        }
        if (inflight >= MAX_INFLIGHT) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE",
                    "FAIL maxInflight=" + inflight + "/" + MAX_INFLIGHT
                            + " id=" + shortId(threatId) + " force=" + force);
            return false;
        }

        Entity arrow = ApsFireControl.fireAtThreat(level, ecsPos, threatId);
        if (arrow == null) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE",
                    "FAIL fireReturnedNull id=" + shortId(threatId)
                            + " type=" + entityType(threat)
                            + " force=" + force);
            return false;
        }
        INTERCEPTORS.put(arrow.getId(), new WeakReference<>(arrow));
        map.put(threatId, new ApsEngagement(threatId, ApsEngStatus.LAUNCHED, arrow.getId(), nowMs));
        ApsDiagLog.event(level, ecsPos, "ENGAGE",
                "FIRE ok id=" + shortId(threatId)
                        + " type=" + entityType(threat)
                        + " icptEnt=" + arrow.getId()
                        + " force=" + force
                        + " inflight=" + (inflight + 1));
        return true;
    }

    /**
     * ECS-2 VLS launch: same validity / IFF / in-flight cap as {@link #tryEngage}, but a salvo or a
     * shoot-look-shoot follow-up may add a round while the book row is LAUNCHED (the ECS-2 ledger counts rounds).
     */
    public static Entity launchVls(ServerLevel level, BlockPos ecsPos, UUID threatId, java.util.Set<BlockPos> excluded) {
        if (level == null || ecsPos == null || threatId == null) return null;
        Entity threat = threatEntity(level, threatId);
        if (threat == null || !ApsInterceptorGuidance.isValidThreat(threat)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE", "FAIL ecs2 invalidThreat id=" + shortId(threatId));
            return null;
        }
        Object ownShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, ecsPos);
        long ownShipId = ownShip == null ? 0L : com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ownShip);
        Vec3 ownPos = com.yourname.radaraddon.vs2.VsShipCache.getRadarWorldPos(level, ecsPos);
        if (com.yourname.radaraddon.combat.IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, ownPos, threat)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE", "FAIL ecs2 iffOwnOrFriend id=" + shortId(threatId));
            return null;
        }
        Map<UUID, ApsEngagement> map = view(level, ecsPos);
        int inflight = 0;
        for (ApsEngagement e : map.values()) {
            if (e.status() == ApsEngStatus.LAUNCHED || e.status() == ApsEngStatus.ASSIGNED) inflight++;
        }
        if (inflight >= MAX_INFLIGHT && !map.containsKey(threatId)) {
            ApsDiagLog.event(level, ecsPos, "ENGAGE", "FAIL ecs2 maxInflight id=" + shortId(threatId));
            return null;
        }
        Entity arrow = ApsFireControl.fireAtThreat(level, ecsPos, threatId, excluded);
        if (arrow == null) return null;
        long nowMs = System.currentTimeMillis();
        INTERCEPTORS.put(arrow.getId(), new WeakReference<>(arrow));
        map.put(threatId, new ApsEngagement(threatId, ApsEngStatus.LAUNCHED, arrow.getId(), nowMs));
        ApsDiagLog.event(level, ecsPos, "ENGAGE", "FIRE ecs2 id=" + shortId(threatId) + " icptEnt=" + arrow.getId());
        return arrow;
    }

    /**
     * RAM-1: a launcher outside the bread VLS (SeaRAM) fired at an ECS track: enter it in this console's engagement book
     * the way {@link #launchVls} does, so other consoles and the book ageing see the threat as engaged.
     */
    public static void noteLaunch(ServerLevel level, BlockPos ecsPos, UUID threatId, Entity arrow) {
        if (level == null || ecsPos == null || threatId == null || arrow == null) return;
        INTERCEPTORS.put(arrow.getId(), new WeakReference<>(arrow));
        view(level, ecsPos).put(threatId, new ApsEngagement(threatId, ApsEngStatus.LAUNCHED, arrow.getId(), System.currentTimeMillis()));
        ApsDiagLog.event(level, ecsPos, "ENGAGE", "FIRE ecs2 ram id=" + shortId(threatId) + " icptEnt=" + arrow.getId());
    }

    /** Interceptor still flying; an unloaded one counts as flying (the ECS-2 ledger bounds it by time). */
    public static boolean interceptorFlying(ServerLevel level, int entityId) {
        if (level == null || entityId <= 0) return false;
        return interceptorState(level, entityId) != ICPT_DEAD;
    }

    /** True when another console of this dimension has a live interceptor on the threat. */
    public static boolean engagedElsewhere(ServerLevel level, BlockPos ecsPos, UUID threatId) {
        return level != null && ecsPos != null && otherStationEngaged(level, ecsPos, threatId, System.currentTimeMillis());
    }

    public static void tickAuto(ServerLevel level, BlockPos ecsPos, ApsMode mode,
                                Iterable<ApsThreatHint> threats) {
        age(level, ecsPos);
        Map<UUID, ApsEngagement> map = view(level, ecsPos);

        if (mode != ApsMode.AUTO) {
            if (ApsDiagLog.shouldWriteSummary(ecsPos, false)) {
                int n = 0;
                for (ApsThreatHint ignored : threats) n++;
                ApsDiagLog.event(level, ecsPos, "AUTO",
                        "SKIP mode=" + mode + " threats=" + n + " (need AUTO)");
            }
            return;
        }

        java.util.ArrayList<ApsThreatHint> ranked = new java.util.ArrayList<>();
        int skipEngaged = 0;
        int skipGate = 0;
        int skipGateLogged = 0;
        for (ApsThreatHint t : threats) {
            if (t == null || t.threatId() == null) continue;
            ApsEngStatus st = statusOf(level, ecsPos, t.threatId());
            if (st == ApsEngStatus.LAUNCHED || st == ApsEngStatus.ASSIGNED
                    || otherStationEngaged(level, ecsPos, t.threatId(), System.currentTimeMillis())) {
                skipEngaged++;
                continue;
            }
            Entity threatEnt = threatEntity(level, t.threatId());
            if (threatEnt != null && !ApsInterceptorGuidance.isValidThreat(threatEnt)) {
                continue;
            }
            String gate = autoGateReason(t, threatEnt);
            if (gate != null) {
                skipGate++;
                if (skipGateLogged < 4 && ApsDiagLog.shouldWriteSummary(ecsPos, false)) {
                    skipGateLogged++;
                    ApsDiagLog.event(level, ecsPos, "AUTO",
                            "SKIP gate id=" + shortId(t.threatId())
                                    + " reason=" + gate
                                    + " dist=" + fmt(t.distance())
                                    + " tti=" + fmt(t.ttiSec())
                                    + " close=" + t.closing()
                                    + " inbound=" + t.inboundToSelf()
                                    + " cSpd=" + fmt(t.closingSpeed())
                                    + " cpa=" + fmt(t.cpaM()));
                }
                continue;
            }
            ranked.add(t);
        }
        ranked.sort((a, b) -> {
            int ib = Boolean.compare(b.inboundToSelf(), a.inboundToSelf());
            if (ib != 0) return ib;
            int cl = Boolean.compare(b.closing(), a.closing());
            if (cl != 0) return cl;
            double ta = a.ttiSec() < 0 ? 999 : a.ttiSec();
            double tb = b.ttiSec() < 0 ? 999 : b.ttiSec();
            return Double.compare(ta, tb);
        });

        int fired = 0;
        int fireFail = 0;
        for (ApsThreatHint t : ranked) {
            if (fired >= AUTO_PER_TICK) break;
            if (ApsDiagLog.shouldWriteSummary(ecsPos, false)) {
                ApsDiagLog.event(level, ecsPos, "AUTO",
                    "TRY id=" + shortId(t.threatId())
                            + " dist=" + fmt(t.distance())
                            + " tti=" + fmt(t.ttiSec())
                            + " inbound=" + t.inboundToSelf()
                            + " close=" + t.closing()
                            + " cpa=" + fmt(t.cpaM())
                            + " cSpd=" + fmt(t.closingSpeed()));
            }
            if (tryEngage(level, ecsPos, t.threatId(), false)) {
                fired++;
            } else {
                fireFail++;
            }
        }

        boolean force = fired > 0 || fireFail > 0 || !ranked.isEmpty() || skipGate > 0;
        if (ApsDiagLog.shouldWriteSummary(ecsPos, force)) {
            ApsDiagLog.event(level, ecsPos, "AUTO",
                    "SUM mode=AUTO candidates=" + ranked.size()
                            + " fired=" + fired
                            + " fireFail=" + fireFail
                            + " skipEngaged=" + skipEngaged
                            + " skipGate=" + skipGate
                            + " mapSize=" + map.size());
        }
    }

    /** @return null 表示通过；否则为拒绝原因码 */
    private static String autoGateReason(ApsThreatHint t, Entity ent) {
        if (ApsInterceptorGuidance.isBallisticThreat(ent)) {
            if (t.distance() > ApsInterceptorGuidance.BALLISTIC_SEEK_M) {
                return "ballistic_dist>" + (int) ApsInterceptorGuidance.BALLISTIC_SEEK_M;
            }
            return null;
        }
        if (t.inboundToSelf()) {
            if (t.distance() > AUTO_DIST_INBOUND) {
                return "inbound_dist>" + (int) AUTO_DIST_INBOUND;
            }
            if (t.closing()) return null;
            if (t.ttiSec() >= 0 && t.ttiSec() <= AUTO_TTI_INBOUND) return null;
            return "inbound_notClosing_tti=" + fmt(t.ttiSec()) + "_need<= " + (int) AUTO_TTI_INBOUND;
        }
        if (!t.closing()) return "notClosing_notInbound";
        if (t.distance() > AUTO_DIST_CLOSE) return "close_dist>" + (int) AUTO_DIST_CLOSE;
        if (t.ttiSec() < 0) {
            if (t.cpaM() < 80 && t.closingSpeed() > 0.8) return null;
            return "noTti_cpa=" + fmt(t.cpaM()) + "_cSpd=" + fmt(t.closingSpeed())
                    + "_need_cpa<80&cSpd>0.8";
        }
        if (t.ttiSec() <= AUTO_TTI_CLOSE && t.cpaM() < 120) return null;
        return "close_tti=" + fmt(t.ttiSec()) + "_cpa=" + fmt(t.cpaM())
                + "_need_tti<=" + (int) AUTO_TTI_CLOSE + "&cpa<120";
    }

    private static String shortId(UUID id) {
        if (id == null) return "?";
        String s = id.toString();
        return s.length() > 8 ? s.substring(0, 8) : s;
    }

    private static String entityType(Entity e) {
        if (e == null) return "null";
        var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return key != null ? key.toString() : e.getClass().getSimpleName();
    }

    private static String fmt(double v) {
        if (!Double.isFinite(v)) return "NaN";
        return String.format("%.1f", v);
    }

    /**
     * @param inboundToSelf 是否判定为打击本舰（NBT 目标 / 轨迹 CPA）
     * @param closingSpeed  接近速率（块/tick）
     * @param cpaM          预计脱靶距
     */

}
