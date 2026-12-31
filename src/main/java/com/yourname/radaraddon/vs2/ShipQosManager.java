package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 船只 QoS + 极致外围休眠。
 * <p>
 * <b>铁律（单人/多人一致）</b>：
 * <ul>
 *   <li>休眠只靠 {@code setStatic}；禁止用 FROZEN 拦推力、禁止周期性清速度</li>
 *   <li>setStatic 失败则不记 FROZEN（避免「能 VMod/能漂、旋翼深度控假死」）</li>
 *   <li>有人/近玩家 → 立即解冻并 unset static</li>
 *   <li>仅 NaN/Inf 非法态进 INVALID 并拦力；查船失败不得当非法</li>
 * </ul>
 */
public final class ShipQosManager {

    public enum Life { ACTIVE, STANDBY, PARKED, FAR }

    /** 冻结原因：决定是否允许自动解冻 */
    public enum FreezeReason {
        IDLE,
        EMERGENCY,
        CRITICAL_CALM,
        CLOSE_PAIR,
        INVALID,
        MANUAL,
        EXPERIMENT
    }

    /** 约 2 分钟（20 TPS）— 仅作 OK 负载下 PARKED 默认 */
    public static final int IDLE_FREEZE_TICKS = 20 * 60 * 2;
    public static final double IDLE_SPEED_EPS = 0.05;
    public static final int CHECK_INTERVAL = 20; // 1s，过载时反应更快
    /** 非法冲量阈值（牛顿量级粗门槛，防 NaN/爆炸力污染） */
    public static final double INVALID_FORCE_MAG = 1.0e15;
    /**
     * 探针 2026-10-18：健康 ACM 最大约 1.8e7 N；≥1e12 会在数十毫秒内把船送到百万格外。
     * 按质量限制加速度，避免 683 kg 装配中机体吃到万吨级推力。
     */
    public static final double RUNAWAY_FORCE_MAG = 1.0e12;
    public static final double RUNAWAY_ACCEL = 5000.0;

    private static final Set<Long> FROZEN = ConcurrentHashMap.newKeySet();
    private static final Map<Long, FreezeReason> REASONS = new ConcurrentHashMap<>();
    private static final Map<Long, Long> IDLE_SINCE = new ConcurrentHashMap<>();
    private static final Set<Long> INVALID = ConcurrentHashMap.newKeySet();
    private static final Map<Long, Long> LAST_CONTROL_WAKE_GT = new ConcurrentHashMap<>();
    /** 非服务端线程（VS 物理线程 / ControlCraft 施力）请求的唤醒，服务端 tick 里统一执行。 */
    private static final Set<Long> PENDING_CONTROL_WAKES = ConcurrentHashMap.newKeySet();
    /**
     * Ships whose VS static flag QoS itself turned on. Only these are ever made dynamic again by QoS, control wake,
     * "unfreeze all" or server stop. VS saves isStatic with the ship, so a station / parked ship a player set static
     * (VS command, VMod) must never be cleared by us (user 10-21 review: every stop and every boarding cleared it).
     */
    private static final Set<Long> OWN_STATIC = ConcurrentHashMap.newKeySet();
    private static volatile boolean autoSleepParked = false;
    private static volatile long lastRecoveryUnfreezeAt = -1;
    private static volatile long lastClosePairCalmAt = -1;
    private static volatile long lastAutoSafeAt = -1;

    private ShipQosManager() {}

    public static boolean isAutoSleep() { return autoSleepParked; }

    public static void setAutoSleep(boolean v) {
        setAutoSleepTransient(v);
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) VSPhysicsSoftTuner.saveSleep(server.isDedicatedServer(), v);
    }

    static void setAutoSleepTransient(boolean v) {
        if (!v && (autoSleepParked || IdleShipGate.tracking())) {
            IdleShipGate.disabled();
            IDLE_SINCE.clear();
        }
        autoSleepParked = v;
    }

    public static boolean isFrozen(long id) { return FROZEN.contains(id); }

    public static boolean isInvalid(long id) { return INVALID.contains(id); }

    public static FreezeReason reason(long id) {
        return REASONS.getOrDefault(id, FROZEN.contains(id) ? FreezeReason.IDLE : null);
    }

    public static long idleTicks(ServerLevel level, long shipId) {
        Long since = IDLE_SINCE.get(shipId);
        if (since == null) return 0;
        return Math.max(0, level.getGameTime() - since);
    }

    public static Life classify(ServerLevel level, Object ship, Vec3 shipPos) {
        if (shipPos == null && ship == null) return Life.FAR;
        boolean occupied = isOccupied(level, ship);
        double nearestPlayer = nearestPlayerDist(level, ship, shipPos);
        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        double speed = vel == null ? 0 : vel.length();
        if (occupied || speed >= 0.08) return Life.ACTIVE;
        if (nearestPlayer <= 64) return Life.STANDBY;
        if (nearestPlayer > 160) return Life.FAR;
        return Life.PARKED;
    }

    /** VS's ship list spans every dimension; QoS judges a ship only against its own dimension's players. */
    private static List<Object> shipsOf(ServerLevel level) {
        List<Object> all = VS2ReflectionHelper.getAllShips(level);
        List<Object> out = new ArrayList<>(all.size());
        for (Object ship : all) {
            if (ship != null && VS2ReflectionHelper.isShipInDimension(ship, level)) out.add(ship);
        }
        return out;
    }

    public static boolean isOccupied(ServerLevel level, Object ship) {
        if (ship == null || level == null) return false;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        for (Player p : level.players()) {
            Object at = VS2ReflectionHelper.getShipManagingPos(level,
                    net.minecraft.core.BlockPos.containing(p.position()));
            if (at != null && VS2ReflectionHelper.getShipId(at) == shipId) {
                return true;
            }
            // 大船 / AABB 略偏：外扩加大；再用点到盒距离兜底
            if (aabb != null) {
                if (aabb.inflate(16.0).contains(p.position())) return true;
                double d = distancePointToAabb(p.position(), aabb);
                if (d <= 8.0) return true;
            }
        }
        return false;
    }

    /** TAOV AI 船 slug 形如 ai_9 / ai_684，自动休眠/救急一律跳过 */
    public static boolean isAiNamedShip(Object ship) {
        if (ship == null) return false;
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        if (slug == null || slug.isBlank()) return false;
        String s = slug.trim().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("ai_");
    }

    public static boolean freezeShip(ServerLevel level, long shipId) {
        return freezeShip(level, shipId, FreezeReason.MANUAL);
    }

    public static boolean freezeShip(ServerLevel level, long shipId, FreezeReason reason) {
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return false;
        return markFrozen(level, ship, shipId, reason == null ? FreezeReason.MANUAL : reason);
    }

    /**
     * 非法姿态/速度：清速 + static，记入 INVALID，有人也不自动解冻。
     */
    public static boolean freezeInvalid(ServerLevel level, long shipId) {
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return false;
        INVALID.add(shipId);
        return markFrozen(level, ship, shipId, FreezeReason.INVALID);
    }

    public static boolean unfreezeShip(ServerLevel level, long shipId) {
        return IdleShipGate.wakeGroup(level, shipId);
    }

    static boolean unfreezeOne(ServerLevel level, long shipId) {
        Object ship = IdleShipGate.lastHandle(shipId);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (OWN_STATIC.contains(shipId) && !VsPhysics.isStaticHeld(shipId)
                && (ship == null || !clearOwnStatic(ship, shipId))) return false;
        IdleShipGate.woke(shipId);
        FROZEN.remove(shipId);
        REASONS.remove(shipId);
        IDLE_SINCE.remove(shipId);
        // 手动解冻也可清非法标记（玩家明确操作）
        INVALID.remove(shipId);
        if (ship == null) return false;
        if (VsPhysics.isStaticHeld(shipId)) OWN_STATIC.remove(shipId);
        return !VsPhysics.isStaticHeld(shipId);
    }

    /** Undo a static flag QoS set. Any other static ship is left alone. */
    private static boolean clearOwnStatic(Object ship, long shipId) {
        if (!OWN_STATIC.contains(shipId)) return false;
        if (VsPhysics.isStaticHeld(shipId)) {
            // an activity / arena / campaign hold took this ship over: its owner decides when it moves
            OWN_STATIC.remove(shipId);
            return false;
        }
        if (!IdleShipGate.sleeping(shipId) && VsPhysics.isStaticNow(ship)) VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
        boolean ok = trySetStatic(ship, false);
        ok = ok && !VsPhysics.isStaticNow(ship);
        if (ok) OWN_STATIC.remove(shipId);
        return ok;
    }

    /**
     * Server stopping: hand back every ship QoS froze (dynamic again, as before it was frozen) so a temporary freeze
     * is not saved as a permanent static flag, then forget all session state (ship ids are per world). Ships made
     * static by anything else keep their flag.
     */
    public static int releaseOwnFreezes(net.minecraft.server.MinecraftServer server) {
        int n = OWN_STATIC.size();
        IdleShipGate.releaseAll();
        n -= OWN_STATIC.size();
        if (server != null && !OWN_STATIC.isEmpty()) {
            for (Long id : java.util.List.copyOf(OWN_STATIC)) {
                if (id == null) continue;
                for (ServerLevel level : server.getAllLevels()) {
                    Object ship = VS2ReflectionHelper.getShipById(level, id);
                    if (ship == null) continue;
                    if (clearOwnStatic(ship, id)) n++;
                    break;
                }
            }
        }
        IdleShipGate.clear();
        OWN_STATIC.clear();
        FROZEN.clear();
        REASONS.clear();
        INVALID.clear();
        IDLE_SINCE.clear();
        LAST_CONTROL_WAKE_GT.clear();
        PENDING_CONTROL_WAKES.clear();
        return n;
    }

    /**
     * 一键解冻（管理员 / 跑分）：解冻 QoS 冻住的船，并释放外部静态锁（活动/竞技场/战役冻结）连同它们锁住的船。
     * 只动这两类：玩家自己设 static 的船（VS 指令、VMod）不清，正在飞的船不清速度
     * （10-21 审查：旧版对全服每条船清速 + unset static，关服和进世界也会调用）。
     */
    public static int unfreezeAll(ServerLevel level) {
        if (level == null) return 0;
        int n = 0;
        for (Long id : java.util.List.copyOf(FROZEN)) {
            if (id != null && unfreezeShip(level, id)) n++;
        }
        for (Long id : java.util.List.copyOf(OWN_STATIC)) {
            Object ship = id == null ? null : VS2ReflectionHelper.getShipById(level, id);
            if (ship != null && clearOwnStatic(ship, id)) n++;
        }
        FROZEN.clear();
        REASONS.clear();
        INVALID.clear();
        IDLE_SINCE.clear();
        // 管理员救急：连外部静态锁一起释放，并放开被锁的船
        for (Long id : VsPhysics.releaseAllStaticHoldIds()) {
            Object ship = id == null ? null : VS2ReflectionHelper.getShipById(level, id);
            if (ship == null) continue;
            VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
            if (trySetStatic(ship, false)) n++;
        }
        return n;
    }

    /** 一键休眠：仅 FAR/远距 PARK，近玩家/有人/AI 一律跳过 */
    public static int sleepAllParked(ServerLevel level) {
        return parkNow(level, FreezeReason.IDLE);
    }

    /** A one-shot operator/benchmark request still checks motion, contacts and ownership. */
    static boolean isolate(ServerLevel level,long id) {
        Object ship=VsPhysics.loadedShipById(level,id);
        return ship!=null && !IdleShipGate.contacts(VsPhysics.loadedShips(level)).contains(id)
                && markFrozen(level,ship,id,FreezeReason.EXPERIMENT,true);
    }

    private static int parkNow(ServerLevel level, FreezeReason reason) {
        if (!VsPhysics.isLiveLevel(level)) return 0;
        var loaded = VsPhysics.loadedShips(level);
        var nearby = IdleShipGate.contacts(loaded);
        int n = 0;
        for (Object ship : loaded) {
            long id = VsPhysics.shipId(ship);
            if (id <= 0 || nearby.contains(id) || !calmEligible(level, ship, true)) continue;
            if (markFrozen(level, ship, id, reason, true)) n++;
        }
        return n;
    }

    public static int forceCalmAll(ServerLevel level) {
        return parkNow(level, FreezeReason.EMERGENCY);
    }

    /**
     * 按距离分级强制收尾（忽略当前速度）。
     */
    /**
     * 真服防误伤：有人船 / 近玩家（含体素暴涨加严）不冷静。
     * {@code includeParked} 控制是否允许 PARKED。
     */
    public static boolean calmEligible(ServerLevel level, Object ship, boolean includeParked) {
        if (ship == null || level == null) return false;
        if (isAiNamedShip(ship)) return false;
        if (isOccupied(level, ship)) return false;
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        Life life = classifyByDistance(level, ship, pos);
        if (life == Life.ACTIVE || life == Life.STANDBY) return false;
        if (life == Life.PARKED && !includeParked) return false;
        double near = nearestPlayerDist(level, ship, pos);
        int block = PhysicsVoxelGovernor.nearPlayerCalmBlock();
        // 体素暴涨时把保护区扩到 max(block, 96)，避免玩家视野边/大船被冻
        if (PhysicsVoxelGovernor.isVoxelElevated()) {
            block = Math.max(block, 96);
        } else {
            block = Math.max(block, 72); // 默认保护区加大，防大船船心误判
        }
        if (near <= block) return false;
        return life == Life.FAR || life == Life.PARKED;
    }

    public static double nearestPlayerDist(ServerLevel level, Vec3 shipPos) {
        return nearestPlayerDist(level, null, shipPos);
    }

    /** 优先用船 AABB 到玩家的最短距离（大船不能只看船心）。 */
    public static double nearestPlayerDist(ServerLevel level, Object ship, Vec3 shipPos) {
        if (level == null) return Double.MAX_VALUE;
        AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        double nearest = Double.MAX_VALUE;
        for (Player p : level.players()) {
            double d;
            if (aabb != null) {
                d = distancePointToAabb(p.position(), aabb);
            } else if (shipPos != null) {
                d = p.position().distanceTo(shipPos);
            } else {
                continue;
            }
            if (d < nearest) nearest = d;
        }
        return nearest;
    }

    private static double distancePointToAabb(Vec3 p, AABB box) {
        double dx = Math.max(box.minX - p.x, Math.max(0.0, p.x - box.maxX));
        double dy = Math.max(box.minY - p.y, Math.max(0.0, p.y - box.maxY));
        double dz = Math.max(box.minZ - p.z, Math.max(0.0, p.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static int forceCalmByLife(ServerLevel level, boolean includeParked) {
        if (level == null) return 0;
        int n = 0;
        for (Object ship : shipsOf(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (!calmEligible(level, ship, includeParked)) continue;
            if (calmOne(level, ship, id, FreezeReason.CRITICAL_CALM)) n++;
        }
        return n;
    }

    private static boolean calmOne(ServerLevel level, Object ship, long id, FreezeReason reason) {
        return markFrozen(level, ship, id, reason == null ? FreezeReason.CRITICAL_CALM : reason);
    }

    private static boolean markFrozen(ServerLevel level, Object ship, long id, FreezeReason reason) {
        return markFrozen(level, ship, id, reason, false);
    }

    private static boolean markFrozen(ServerLevel level, Object ship, long id, FreezeReason reason, boolean oneShot) {
        boolean automatic = reason != FreezeReason.MANUAL && reason != FreezeReason.INVALID;
        if (automatic) {
            // Include emergency paths. A hot island or high pressure alone never proves a hull is idle.
            if ((!oneShot && !IdleShipGate.ready(level, id, 200)) || !IdleShipGate.eligibleNow(level, id)) return false;
            ship = VsPhysics.loadedShipById(level, id);
            if (ship == null) return false;
        }
        // 自动路径不冻 AI 船；诊断台手动冻结 / 非法隔离仍允许
        if (isAiNamedShip(ship)
                && reason != FreezeReason.MANUAL
                && reason != FreezeReason.INVALID) {
            return false;
        }
        // EM-1：起落架压在别的船甲板上（或挂在弹射器上）的两艘船不自动冻结——冻住一边、另一边照开会把飞机甩掉
        if (DeckRegistry.linked(id)
                && reason != FreezeReason.MANUAL
                && reason != FreezeReason.INVALID) {
            return false;
        }
        if (!automatic && IdleShipGate.inIsland(id)) {
            boolean released = unfreezeShip(level, id);
            if (reason == FreezeReason.INVALID) INVALID.add(id);
            if (!released) return false;
        }
        return setFrozen(level, ship, id, reason);
    }

    static boolean freezeFar(ServerLevel level, Object ship, long id) {
        return setFrozen(level, ship, id, FreezeReason.IDLE);
    }

    private static boolean setFrozen(ServerLevel level, Object ship, long id, FreezeReason reason) {
        boolean automatic = reason != FreezeReason.MANUAL && reason != FreezeReason.INVALID;
        try {
            // Already static and not by us (player station, VMod, a hold): nothing to freeze, and recording it would
            // make a later unfreeze clear someone else's flag. INVALID still records it to block forces.
            boolean wasStatic = !OWN_STATIC.contains(id) && VsPhysics.isStaticNow(ship);
            if (wasStatic && reason != FreezeReason.INVALID) return false;
            // 先 static：失败则不记 FROZEN（除非非法隔离必须钉死）
            boolean staticOk = !wasStatic && trySetStatic(ship, true);
            if (staticOk && automatic && !VsPhysics.isStaticNow(ship)) {
                trySetStatic(ship, false);
                return false;
            }
            if (staticOk) OWN_STATIC.add(id);
            if (!staticOk && reason != FreezeReason.INVALID && reason != FreezeReason.MANUAL) {
                return false;
            }
            if (!automatic) {
                VS2ReflectionHelper.setShipVelocityQuiet(ship, Vec3.ZERO);
            }
            FROZEN.add(id);
            REASONS.put(id, reason);
            if (automatic) {
                IdleShipGate.slept(id, level, ship);
                if (PENDING_CONTROL_WAKES.contains(id) || IdleShipGate.interrupted(id)) {
                    unfreezeShip(level, id);
                    return false;
                }
            }
            else IdleShipGate.woke(id); // a manual/invalid hold now owns this flag
            IDLE_SINCE.remove(id);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 仅按「有人 / 距玩家」分类，忽略速度。
     */
    public static Life classifyByDistance(ServerLevel level, Object ship, Vec3 shipPos) {
        if (shipPos == null && ship == null) return Life.FAR;
        if (isOccupied(level, ship)) return Life.ACTIVE;
        double nearestPlayer = nearestPlayerDist(level, ship, shipPos);
        if (nearestPlayer <= 64) return Life.STANDBY; // 大船保护半径加大
        if (nearestPlayer > 160) return Life.FAR;
        return Life.PARKED;
    }

    /**
     * CRITICAL：清速休眠最热岛上所有已映射无人船（整簇），再可选收 FAR。
     */
    public static int forceCalmHottestIsland(ServerLevel level, int maxShips) {
        if (level == null || maxShips <= 0) return 0;
        int n = 0;
        Set<Long> hot = PhysicsIslandTelemetry.hottestIslandShipIds();
        long hotRep = 0;
        try {
            var snap = PhysicsIslandTelemetry.peek();
            if (snap != null) hotRep = snap.hottestIslandShipId();
        } catch (Throwable ignored) {}

        List<Object> ships = new ArrayList<>(shipsOf(level));
        // FAR 优先，减轻有人附近误伤
        ships.sort(Comparator.comparingInt(s -> {
            Life l = classifyByDistance(level, s, VS2ReflectionHelper.getShipPos(s));
            return switch (l) {
                case FAR -> 0;
                case PARKED -> 1;
                case STANDBY -> 2;
                default -> 3;
            };
        }));

        for (Object ship : ships) {
            if (n >= maxShips) break;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            // 热岛整簇也遵守近玩家保护（不再只看 isOccupied）
            if (!calmEligible(level, ship, true)) continue;
            boolean onHot = (hot != null && hot.contains(id))
                    || (hotRep > 0 && id == hotRep)
                    || PhysicsIslandTelemetry.isHottestIslandShip(id);
            if (!onHot) continue;
            if (calmOne(level, ship, id, FreezeReason.CRITICAL_CALM)) n++;
        }
        return n;
    }

    /**
     * 近距巨盒对：冻掉无人侧（优先 FAR/PARK），减轻互卡。
     */
    public static int forceCalmClosePairs(ServerLevel level, int maxPairs) {
        if (level == null || maxPairs <= 0) return 0;
        int n = 0;
        Set<Long> done = ConcurrentHashMap.newKeySet();
        for (var pair : PhysicsTelemetry.closePairsSnapshot(level)) {
            if (n >= maxPairs) break;
            long a = pair[0];
            long b = pair[1];
            if (a <= 0 || b <= 0) continue;
            if (done.contains(a) || done.contains(b)) continue;
            Object sa = VS2ReflectionHelper.getShipById(level, a);
            Object sb = VS2ReflectionHelper.getShipById(level, b);
            if (sa == null || sb == null) continue;
            long pick = pickClosePairVictim(level, sa, a, sb, b);
            if (pick <= 0) continue;
            Object ship = pick == a ? sa : sb;
            // 近玩家保护：拆对也不能冻身边船（否则 VMod/驾驶立刻废）
            if (!calmEligible(level, ship, true)) continue;
            if (calmOne(level, ship, pick, FreezeReason.CLOSE_PAIR)) {
                done.add(a);
                done.add(b);
                n++;
            }
        }
        return n;
    }

    private static long pickClosePairVictim(ServerLevel level, Object sa, long a, Object sb, long b) {
        boolean oa = isOccupied(level, sa);
        boolean ob = isOccupied(level, sb);
        if (oa && ob) return 0;
        if (oa) return b;
        if (ob) return a;
        Life la = classifyByDistance(level, sa, VS2ReflectionHelper.getShipPos(sa));
        Life lb = classifyByDistance(level, sb, VS2ReflectionHelper.getShipPos(sb));
        int saScore = lifeCalmPriority(la);
        int sbScore = lifeCalmPriority(lb);
        if (saScore != sbScore) return saScore < sbScore ? a : b;
        // 体积更大的优先冻（巨盒更贵）
        double va = aabbVolume(VS2ReflectionHelper.getShipAABB(sa));
        double vb = aabbVolume(VS2ReflectionHelper.getShipAABB(sb));
        return va >= vb ? a : b;
    }

    private static int lifeCalmPriority(Life l) {
        return switch (l) {
            case FAR -> 0;
            case PARKED -> 1;
            case STANDBY -> 2;
            default -> 3;
        };
    }

    private static double aabbVolume(AABB aabb) {
        if (aabb == null) return 0;
        return aabb.getXsize() * aabb.getYsize() * aabb.getZsize();
    }

    /**
     * 紧急休眠：按负载冻结 FAR/PARK（危急时含闲置 STANDBY）。
     */
    public static int emergencySleep(ServerLevel level) {
        if (!autoSleepParked) return 0;
        // STANDBY 永不进紧急休眠（近玩家）；只冻 FAR/远 PARK
        int n = 0;
        for (Object ship : shipsOf(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0 || FROZEN.contains(id)) continue;
            if (!calmEligible(level, ship, true)) continue;
            Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
            double speed = vel == null ? 0 : vel.length();
            if (speed >= IDLE_SPEED_EPS) continue;
            if (freezeShip(level, id, FreezeReason.EMERGENCY)) n++;
        }
        PhysicsLoadGovernor.recordEmergency(n);
        return n;
    }

    /** 扫描并隔离非法船；并自动解除「姿态已正常」的误伤隔离 */
    public static int containInvalidShips(ServerLevel level) {
        if (level == null) return 0;
        int n = 0;
        for (Object ship : shipsOf(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (!VS2ReflectionHelper.isShipPhysicallyValid(ship)) {
                if (freezeInvalid(level, id)) n++;
            } else if (INVALID.contains(id)) {
                // 查船失败曾被误标为非法：姿态已正常则解除，恢复推力
                FreezeReason fr = REASONS.get(id);
                if (fr == FreezeReason.INVALID || fr == null) {
                    unfreezeShip(level, id);
                }
            }
        }
        return n;
    }

    /**
     * 负载回升后阶梯解冻：每批最多 {@code max} 艘，优先 FAR 的应急/危急/拆对。
     * 不碰 INVALID / MANUAL / IDLE（IDLE 由有人上船解冻）。
     */
    public static int stagedRecoveryUnfreeze(ServerLevel level, int max) {
        if (level == null || max <= 0) return 0;
        EnumSet<FreezeReason> ok = EnumSet.of(
                FreezeReason.EMERGENCY, FreezeReason.CRITICAL_CALM, FreezeReason.CLOSE_PAIR);
        List<long[]> candidates = new ArrayList<>();
        for (Long id : java.util.List.copyOf(FROZEN)) {
            if (id == null || id <= 0) continue;
            FreezeReason r = REASONS.get(id);
            if (r == null || !ok.contains(r)) continue;
            if (INVALID.contains(id)) continue;
            Object ship = VS2ReflectionHelper.getShipById(level, id);
            if (ship == null) continue;
            Life life = classifyByDistance(level, ship, VS2ReflectionHelper.getShipPos(ship));
            candidates.add(new long[]{id, lifeCalmPriority(life)});
        }
        candidates.sort(Comparator.comparingLong(a -> a[1]));
        int n = 0;
        for (long[] c : candidates) {
            if (n >= max) break;
            // 有人的交给 occupied 分支；这里只解冻无人应急船
            Object ship = VS2ReflectionHelper.getShipById(level, c[0]);
            if (ship != null && isOccupied(level, ship)) continue;
            if (unfreezeShip(level, c[0])) n++;
        }
        return n;
    }

    /** 软调档回到 OK 时由 SoftTuner 回调 */
    public static void onSoftRecovery(ServerLevel level) {
        if (level == null) return;
        long gt = level.getGameTime();
        if (lastRecoveryUnfreezeAt >= 0 && gt - lastRecoveryUnfreezeAt < 40) return;
        int n = stagedRecoveryUnfreeze(level, 4);
        lastRecoveryUnfreezeAt = gt;
        if (n > 0) {
            PhysicsLoadGovernor.note("回升解冻 " + n + " 艘");
        }
    }

    public static void serverTick(ServerLevel level) {
        if (!VS2ReflectionHelper.isVS2Present()) return;

        long gt = level.getGameTime();
        boolean scoreBlocks = PhysScoreRunner.busy() && !PhysScoreRunner.optsAllowed();

        // 非法态优先隔离（跑分也不放过，避免污染采样）
        containInvalidShips(level);

        // CRITICAL：热岛整簇 + 近距拆对 + 分级 forceCalm
        if (!scoreBlocks && autoSleepParked && PhysicsLoadGovernor.shouldCriticalCalm()) {
            long lastCalm = PhysicsLoadGovernor.lastCriticalCalmAt();
            if (lastCalm < 0 || gt - lastCalm >= 40) {
                boolean includeParked = VSPhysicsSoftTuner.calmIncludeParked();
                int n = forceCalmHottestIsland(level, 24);
                if (lastClosePairCalmAt < 0 || gt - lastClosePairCalmAt >= 60) {
                    int cp = forceCalmClosePairs(level, 4);
                    if (cp > 0) lastClosePairCalmAt = gt;
                    n += cp;
                }
                n += forceCalmByLife(level, includeParked);
                PhysicsLoadGovernor.recordCriticalCalm(n);
            }
        }

        // 体素暴涨：优先 FAR；若同时 WARN+ 再扫热岛
        if (!scoreBlocks && autoSleepParked && PhysicsLoadGovernor.isExtremeMode()
                && PhysicsVoxelGovernor.isVoxelElevated()
                && PhysicsLoadGovernor.rawLoad() != PhysicsLoad.OK) {
            long last = PhysicsLoadGovernor.lastEmergencyAt();
            if (last < 0 || gt - last >= 60) {
                int n = forceCalmByLife(level, false); // 只 FAR
                if (PhysicsLoadGovernor.rawLoad() == PhysicsLoad.CRITICAL
                        || PhysicsLoadGovernor.rawLoad() == PhysicsLoad.WARN) {
                    n += forceCalmHottestIsland(level, 12);
                }
                if (n > 0) PhysicsLoadGovernor.recordEmergency(n);
            }
        }

        // PhysTPS 告警：立刻批量冻闲船
        if (!scoreBlocks && autoSleepParked && PhysicsLoadGovernor.shouldEmergencySleep()) {
            long last = PhysicsLoadGovernor.lastEmergencyAt();
            if (last < 0 || gt - last >= 40 || PhysicsLoadGovernor.lastEmergencyFrozen() == 0) {
                emergencySleep(level);
            }
        }

        // CRIT 持久：自动执行 SAFE 止血项（不开跑分/归因）
        if (!scoreBlocks && PhysicsLoadGovernor.shouldAutoSafeAdvice()) {
            if (lastAutoSafeAt < 0 || gt - lastAutoSafeAt >= 200) {
                int n = PhysicsAdvisor.executeAutoSafe(level, null);
                lastAutoSafeAt = gt;
                if (n > 0) PhysicsLoadGovernor.note("自动SAFE×" + n);
            }
        }

        // 负载 OK 阶梯回升解冻
        if (!scoreBlocks && PhysicsLoadGovernor.okStreak() >= 100) {
            if (lastRecoveryUnfreezeAt < 0 || gt - lastRecoveryUnfreezeAt >= 40) {
                int n = stagedRecoveryUnfreeze(level, 4);
                if (n > 0) {
                    lastRecoveryUnfreezeAt = gt;
                    PhysicsLoadGovernor.note("回升解冻 " + n + " 艘");
                }
            }
        }

        // seen covers every dimension (the pruning below must not drop another dimension's freezes);
        // the loop itself only judges this dimension's ships against this dimension's players
        if (!autoSleepParked && FROZEN.isEmpty() && OWN_STATIC.isEmpty() && INVALID.isEmpty()) return;
        Set<Long> seen = new java.util.HashSet<>();
        List<Object> all = VS2ReflectionHelper.getAllShips(level);
        if (all.isEmpty()) return;
        for (Object any : all) {
            long anyId = VS2ReflectionHelper.getShipId(any);
            if (anyId > 0) seen.add(anyId);
        }

        for (Object ship : all) {
            if (!VsPhysics.isShipInDimension(level, ship)) continue;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            if (DockAnchor.anchored(id)) continue;
            if (!FROZEN.contains(id) && !OWN_STATIC.contains(id) && !IdleShipGate.candidate(id)) {
                IDLE_SINCE.remove(id);
                continue;
            }

            // 已被自动冻住的 AI 船：立刻解冻，避免旧会话残留
            if (isAiNamedShip(ship) && FROZEN.contains(id) && !INVALID.contains(id)
                    && REASONS.get(id) != FreezeReason.MANUAL) {
                unfreezeShip(level, id);
                continue;
            }

            boolean occupied = isOccupied(level, ship);
            Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
            double speed = vel == null ? 0 : vel.length();
            boolean still = speed < IDLE_SPEED_EPS;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            Life life = classify(level, ship, pos);

            if (occupied) {
                IDLE_SINCE.remove(id);
                // 非法态：有人也不自动解冻，避免再次污染
                if (FROZEN.contains(id) && !INVALID.contains(id)
                        && REASONS.get(id) != FreezeReason.INVALID
                        && REASONS.get(id) != FreezeReason.MANUAL) {
                    // 必须走完整解冻：只清 FROZEN 不清 static → 旋翼/深度控「有力不动」
                    unfreezeShip(level, id);
                } else if (!INVALID.contains(id) && REASONS.get(id) != FreezeReason.MANUAL) {
                    // 标记已空但仍可能残留我们设的 static（上次解冻失败）；别人设的 static 不动
                    clearOwnStatic(ship, id);
                }
                continue;
            }

            // 靠近玩家的非手动/非法冻结：自动解冻（含 IDLE/休眠停泊误伤）
            if (FROZEN.contains(id) && !INVALID.contains(id)) {
                FreezeReason fr = REASONS.get(id);
                if (fr != FreezeReason.MANUAL && fr != FreezeReason.INVALID) {
                    Life near = classifyByDistance(level, ship, pos);
                    if (near == Life.ACTIVE || near == Life.STANDBY) {
                        unfreezeShip(level, id);
                        continue;
                    }
                }
            } else if (!INVALID.contains(id)) {
                // 近玩家且未标记冻结：仍清我们残留的 static，避免施力被 VS 静船吞掉
                if (OWN_STATIC.contains(id)) {
                    Life near = classifyByDistance(level, ship, pos);
                    if (near == Life.ACTIVE || near == Life.STANDBY) {
                        clearOwnStatic(ship, id);
                    }
                }
            }

            if (!still) {
                IDLE_SINCE.remove(id);
                continue;
            }

            if (FROZEN.contains(id)) {
                // 休眠只靠 setStatic，禁止周期性清速度——否则 VMod/浮力还在时
                // 旋翼与深度控算出的力会被下一秒清速抵消，表现为「LINK 有力但不下潜/不抬」。
                continue;
            }

            if (!autoSleepParked || scoreBlocks) {
                IDLE_SINCE.remove(id);
                continue;
            }

            long need = PhysicsLoadGovernor.idleTicksRequired(life);
            if (need == Long.MAX_VALUE) {
                IDLE_SINCE.remove(id);
                continue;
            }

            // 体素压力只缩短等待，仍需通过连续静止和近玩家检查。
            if (PhysicsVoxelGovernor.isVoxelElevated() && life == Life.FAR
                    && PhysicsLoadGovernor.rawLoad() != PhysicsLoad.OK
                    && calmEligible(level, ship, false)) {
                need = 0;
            }

            IDLE_SINCE.putIfAbsent(id, gt);
            long idleFor = gt - IDLE_SINCE.getOrDefault(id, gt);
            if (idleFor >= need && IdleShipGate.ready(level, id, need)) {
                freezeShip(level, id, FreezeReason.IDLE);
            }
        }

        FROZEN.removeIf(id -> !seen.contains(id) && !OWN_STATIC.contains(id));
        REASONS.keySet().removeIf(id -> !FROZEN.contains(id));
        INVALID.removeIf(id -> !seen.contains(id));
        IDLE_SINCE.keySet().removeIf(id -> !seen.contains(id));
        LAST_CONTROL_WAKE_GT.keySet().removeIf(id -> !seen.contains(id));
    }

    /**
     * 冻结/解冻：委托 {@link VsPhysics#setStatic}（船 + PhysShip + GameTickForceApplier 一体）。
     */
    private static boolean trySetStatic(Object ship, boolean value) {
        // 外部静态锁（活动冻结 / 竞技场待命）不归 QoS 管：自动解冻与清残留 static 都跳过
        if (!value && VsPhysics.isStaticHeld(VS2ReflectionHelper.getShipId(ship))) return false;
        return VsPhysics.setStatic(ship, value, false);
    }

    /**
     * 施力路径是否允许清 static：手动冻结 / 非法隔离 / 外部静态锁都不允许。
     * 只读并发集合，任意线程可调。
     */
    public static boolean mayClearStatic(long shipId) {
        if (shipId <= 0) return true;
        if (INVALID.contains(shipId)) return false;
        if (REASONS.get(shipId) == FreezeReason.MANUAL) return false;
        return !VsPhysics.isStaticHeld(shipId);
    }

    /** 关服：丢弃未执行的排队唤醒（船 id 只在本世界有效）。 */
    static void clearPendingControlWakes() {
        PENDING_CONTROL_WAKES.clear();
    }

    /** 服务端每 tick 调：执行物理线程等非主线程排队的控制唤醒。 */
    public static void drainPendingControlWakes() {
        if (PENDING_CONTROL_WAKES.isEmpty()) return;
        java.util.Iterator<Long> it = PENDING_CONTROL_WAKES.iterator();
        while (it.hasNext()) {
            Long id = it.next();
            it.remove();
            if (id != null && id > 0) {
                ensureAwakeForControl(id);
            }
        }
    }

    /** 施力前公开入口 → {@link VsPhysics#wake} */
    public static void unsetStaticForControl(Object ship) {
        VsPhysics.wake(ship);
    }

    public static int countByLife(ServerLevel level, Life want) {
        int n = 0;
        for (Object ship : shipsOf(level)) {
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (classify(level, ship, pos) == want) n++;
        }
        return n;
    }

    /**
     * 仅非法隔离才丢弃施力。
     * 不要用 FROZEN 拦力：休眠应靠 setStatic；FROZEN 与 static 一旦不同步
     *（VMod 拖得动、还能漂，但旋翼/深度控 GUI 出力却不动）就会整船推力假死。
     */
    public static boolean shouldBlockForces(long shipId) {
        return shipId > 0 && INVALID.contains(shipId);
    }

    public static boolean isForceMagnitudeInvalid(double mag) {
        return !Double.isFinite(mag) || Math.abs(mag) >= INVALID_FORCE_MAG;
    }

    /** 质量未知时只拦绝对爆炸力；有质量则拦超过 {@link #RUNAWAY_ACCEL} 的冲量。 */
    public static boolean isRunawayForce(double mag, double massKg) {
        if (!Double.isFinite(mag) || Math.abs(mag) >= RUNAWAY_FORCE_MAG) {
            return true;
        }
        if (massKg > 1.0 && Double.isFinite(massKg) && massKg < 1.0e12) {
            return Math.abs(mag) > massKg * RUNAWAY_ACCEL;
        }
        return false;
    }

    /**
     * 旋翼/深度控/舵机施力前唤醒：清自动冻结并 unset static。
     * 手动冻结、非法隔离、外部静态锁不唤醒。返回是否允许继续施力。
     * 非服务端线程（VS 物理线程等）只排队，由 {@link #drainPendingControlWakes} 在服务端 tick 执行。
     */
    public static boolean ensureAwakeForControl(long shipId) {
        if (shipId <= 0) return true;
        IslandScheduler.cancel(shipId);
        IdleShipGate.activity(shipId);
        if (!mayClearStatic(shipId)) return false;
        boolean frozen = FROZEN.contains(shipId);
        // Not frozen by QoS and no static flag of ours left: a static ship is someone else's choice, nothing to wake.
        if (!frozen && !OWN_STATIC.contains(shipId)) return !shouldBlockForces(shipId);
        var current = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (current != null && !current.isSameThread()) {
            PENDING_CONTROL_WAKES.add(shipId);
            return !shouldBlockForces(shipId);
        }
        // 非冻结时每秒最多清一次残留 static，避免每 tick 反射
        if (!frozen) {
            long gt = PhysicsLoadGovernor.gameTime();
            Long last = LAST_CONTROL_WAKE_GT.putIfAbsent(shipId, gt);
            if (last != null) {
                if (gt - last < 20) return true;
                LAST_CONTROL_WAKE_GT.put(shipId, gt);
            }
        }
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return !frozen;
            for (ServerLevel level : server.getAllLevels()) {
                Object ship = VS2ReflectionHelper.getShipById(level, shipId);
                if (ship == null) continue;
                if (frozen) {
                    unfreezeShip(level, shipId);
                } else {
                    clearOwnStatic(ship, shipId);
                }
                LAST_CONTROL_WAKE_GT.put(shipId, PhysicsLoadGovernor.gameTime());
                return !shouldBlockForces(shipId);
            }
        } catch (Throwable ignored) {}
        return !shouldBlockForces(shipId);
    }
}
