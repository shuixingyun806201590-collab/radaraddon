package com.yourname.radaraddon.vs2;

/**
 * VS 2.3 外围负载极限调控：根据官方 PhysTPS + Krunch 岛峰分级，驱动休眠策略与施力削峰。
 * <ul>
 *   <li>OK — PhysTPS≥warn 且岛峰&lt;warnMs</li>
 *   <li>WARN — PhysTPS&lt;45 或岛峰≥8ms（阈值见 phys_soft.json）</li>
 *   <li>CRITICAL — PhysTPS&lt;30 或岛峰≥25ms</li>
 * </ul>
 * {@link #rawLoad()} 始终反映真实负载（供软调档）；{@link #load()} 在极致模式关时对施力削峰返回 OK。
 * 不改 Krunch；不自动删船。
 */
public final class PhysicsLoadGovernor {

    /** 极致模式默认关（专用服/单人一致）；需要时由 phys_soft / 指令再开 */
    private static volatile boolean extremeMode = false;
    private static volatile boolean integratedDefaultsApplied;
    private static volatile double lastPhysTps = -1;
    private static volatile double lastIslandPeakMs;
    private static volatile long gameTime;
    private static volatile int lastEmergencyFrozen;
    private static volatile long lastEmergencyAt = -1;
    private static volatile String lastNote = "";
    private static volatile int critStreak;
    private static volatile int okStreak;
    private static volatile long lastCriticalCalmAt = -1;

    private PhysicsLoadGovernor() {}

    public static boolean isExtremeMode() { return extremeMode; }

    public static void setExtremeMode(boolean v) {
        extremeMode = v;
        lastNote = v ? "极致外围优化：开" : "极致外围优化：关（软调档仍可按岛峰工作）";
    }

    public static void note(String msg) {
        if (msg != null && !msg.isEmpty()) lastNote = msg;
    }

    public static void publish(ServerLevelAccess access) {
        if (access == null) return;
        gameTime = access.gameTime();
        if (access.physTps() >= 0) lastPhysTps = access.physTps();
        sampleIslandPeak();
        updateCritStreak();
        VSPhysicsSoftTuner.tick(gtSafe());
    }

    /** 简化入口：遥测直接推 TPS，并采样岛峰 */
    public static void publishPhysTps(long gt, double physTps) {
        applyIntegratedDefaultsOnce();
        gameTime = gt;
        if (physTps >= 0) lastPhysTps = physTps;
        sampleIslandPeak();
        updateCritStreak();
        VSPhysicsSoftTuner.tick(gt);
        try {
            // 体素/LOD 外围随负载
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            PhysicsVoxelGovernor.tick(gt, server);
        } catch (Throwable ignored) {}
    }

    private static void applyIntegratedDefaultsOnce() {
        if (integratedDefaultsApplied) return;
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                // 单人/专用服一致：极致默认关，避免 PhysTPS/岛峰误冻 + 推力假死
                extremeMode = false;
                // 自动休眠默认关：远船 setStatic 可手动开；默认与单人体验对齐
                // Server startup sets the default. A first diagnostic sample must not undo a user toggle.
                lastNote = server.isDedicatedServer()
                        ? "专用服：极致/自动休眠默认关（防推力假死）"
                        : "单人：极致/自动休眠默认关";
            }
            integratedDefaultsApplied = true;
        } catch (Throwable ignored) {}
    }

    private static long gtSafe() {
        return gameTime;
    }

    private static void sampleIslandPeak() {
        try {
            PhysicsIslandSnap snap = PhysicsIslandTelemetry.peek();
            if (snap != null) {
                lastIslandPeakMs = snap.islandStepNsMax() / 1.0e6;
            }
        } catch (Throwable ignored) {}
    }

    private static void updateCritStreak() {
        PhysicsLoad raw = rawLoad();
        if (raw == PhysicsLoad.CRITICAL) {
            critStreak++;
            okStreak = 0;
        } else if (raw == PhysicsLoad.OK) {
            okStreak++;
            critStreak = 0;
        } else {
            critStreak = 0;
            okStreak = 0;
        }
        // 刷新热诱导器集合供物理线程削峰
        ShipForceLedger.refreshHotInducers(raw != PhysicsLoad.OK);
    }

    public static double lastPhysTps() { return lastPhysTps; }

    public static double lastIslandPeakMs() { return lastIslandPeakMs; }

    public static int critStreak() { return critStreak; }

    public static int okStreak() { return okStreak; }

    public static long gameTime() { return gameTime; }

    /**
     * 真实负载（PhysTPS ∪ 岛峰），不受极致模式开关影响。
     * 跑分采样中由调用方自行忽略。
     */
    public static PhysicsLoad rawLoad() {
        VSPhysicsSoftTuner.ensureLoaded();
        double warnTps = VSPhysicsSoftTuner.warnPhysTps();
        double critTps = VSPhysicsSoftTuner.critPhysTps();
        double warnIsle = VSPhysicsSoftTuner.warnIslandMs();
        double critIsle = VSPhysicsSoftTuner.critIslandMs();

        PhysicsLoad byTps = PhysicsLoad.OK;
        if (lastPhysTps >= 0) {
            if (lastPhysTps < critTps) byTps = PhysicsLoad.CRITICAL;
            else if (lastPhysTps < warnTps) byTps = PhysicsLoad.WARN;
        }

        PhysicsLoad byIsle = PhysicsLoad.OK;
        if (lastIslandPeakMs >= critIsle) byIsle = PhysicsLoad.CRITICAL;
        else if (lastIslandPeakMs >= warnIsle) byIsle = PhysicsLoad.WARN;

        return worse(byTps, byIsle);
    }

    private static PhysicsLoad worse(PhysicsLoad a, PhysicsLoad b) {
        if (a == PhysicsLoad.CRITICAL || b == PhysicsLoad.CRITICAL) return PhysicsLoad.CRITICAL;
        if (a == PhysicsLoad.WARN || b == PhysicsLoad.WARN) return PhysicsLoad.WARN;
        return PhysicsLoad.OK;
    }

    /**
     * 极致外围用的负载：关极致时施力削峰/紧急休眠计时视为 OK；
     * 开极致时与 {@link #rawLoad()} 相同（含岛峰）。
     */
    public static PhysicsLoad load() {
        if (!extremeMode) return PhysicsLoad.OK;
        return rawLoad();
    }

    /** 施力倍率：过载时削峰；热诱导器额外再削 */
    public static double forceScale() {
        if (!extremeMode) return 1.0;
        return switch (load()) {
            case CRITICAL -> 0.35;
            case WARN -> 0.65;
            default -> 1.0;
        };
    }

    /** 对热诱导船额外削峰（叠在 forceScale 上） */
    public static double inducerScale(long shipId) {
        double base = forceScale();
        if (!extremeMode || shipId <= 0) return base;
        if (load() == PhysicsLoad.OK) return 1.0;
        if (!ShipForceLedger.isHotInducer(shipId)) return base;
        return load() == PhysicsLoad.CRITICAL ? base * 0.4 : base * 0.7;
    }

    /**
     * 是否允许本 tick 施加新力。过载时按 applier 哈希分槽，降施力频率。
     * 热诱导器在 CRITICAL 下分槽更稀。
     */
    public static boolean allowForceThisTick(Object key) {
        return allowForceThisTick(key, 0L);
    }

    public static boolean allowForceThisTick(Object key, long shipId) {
        if (!extremeMode) return true;
        PhysicsLoad lv = load();
        if (lv == PhysicsLoad.OK) return true;
        int period = lv == PhysicsLoad.CRITICAL ? 4 : 2;
        if (shipId > 0 && ShipForceLedger.isHotInducer(shipId) && lv == PhysicsLoad.CRITICAL) {
            period = 8;
        }
        int slot = key == null ? 0 : (System.identityHashCode(key) & 0x7fffffff) % period;
        return (gameTime % period) == slot;
    }

    /** 物理线程：本船本帧是否应跳过 flush（仅非法隔离 / 极致热诱导稀释） */
    public static boolean shouldSkipForceFlush(long shipId) {
        if (shipId <= 0) return false;
        if (ShipQosManager.isInvalid(shipId)) return true;
        if (!extremeMode) return false;
        PhysicsLoad lv = load();
        if (lv == PhysicsLoad.OK) return false;
        if (ShipForceLedger.isHotInducer(shipId) && lv == PhysicsLoad.CRITICAL) {
            return (shipId + gameTime) % 3 != 0;
        }
        return false;
    }

    public static boolean allowDust() {
        return load() != PhysicsLoad.CRITICAL;
    }

    public static void recordEmergency(int frozen) {
        lastEmergencyFrozen = frozen;
        lastEmergencyAt = gameTime;
        if (frozen > 0) {
            lastNote = "紧急休眠 " + frozen + " 艘 @ PhysTPS "
                    + (lastPhysTps < 0 ? "?" : String.format(java.util.Locale.ROOT, "%.0f", lastPhysTps))
                    + " 岛峰" + String.format(java.util.Locale.ROOT, "%.1fms", lastIslandPeakMs);
        }
    }

    public static void recordCriticalCalm(int calmed) {
        lastCriticalCalmAt = gameTime;
        if (calmed > 0) {
            lastEmergencyFrozen = calmed;
            lastEmergencyAt = gameTime;
            lastNote = "危急收尾 " + calmed + " 艘 @ PhysTPS "
                    + (lastPhysTps < 0 ? "?" : String.format(java.util.Locale.ROOT, "%.0f", lastPhysTps))
                    + " 岛峰" + String.format(java.util.Locale.ROOT, "%.1fms", lastIslandPeakMs);
        }
    }

    public static int lastEmergencyFrozen() { return lastEmergencyFrozen; }

    public static long lastEmergencyAt() { return lastEmergencyAt; }

    public static long lastCriticalCalmAt() { return lastCriticalCalmAt; }

    public static String lastNote() { return lastNote == null ? "" : lastNote; }

    /** 闲船休眠所需静止 tick（随负载收紧） */
    public static long idleTicksRequired(ShipQosManager.Life life) {
        PhysicsLoad lv = load();
        if (!extremeMode) {
            if (life == ShipQosManager.Life.FAR) return 20L * 60;
            if (life == ShipQosManager.Life.PARKED) {
                return ShipQosManager.IDLE_FREEZE_TICKS;
            }
            return Long.MAX_VALUE;
        }
        return switch (lv) {
            case CRITICAL -> switch (life) {
                case FAR, PARKED -> 0L;
                case STANDBY -> 20L * 3; // 3s
                default -> Long.MAX_VALUE; // ACTIVE 有人/在动不冻
            };
            case WARN -> switch (life) {
                case FAR -> 20L * 5;
                case PARKED -> 20L * 15;
                case STANDBY -> 20L * 45;
                default -> Long.MAX_VALUE;
            };
            default -> switch (life) {
                case FAR -> 20L * 30;
                case PARKED -> ShipQosManager.IDLE_FREEZE_TICKS;
                default -> Long.MAX_VALUE;
            };
        };
    }

    /** 是否应对闲置船做紧急批量休眠 */
    public static boolean shouldEmergencySleep() {
        if (!extremeMode) return false;
        PhysicsLoad lv = load();
        return lv == PhysicsLoad.WARN || lv == PhysicsLoad.CRITICAL;
    }

    /** 紧急休眠是否包含 STANDBY */
    public static boolean emergencyIncludesStandby() {
        return extremeMode && load() == PhysicsLoad.CRITICAL;
    }

    /**
     * CRITICAL 连续足够久 → 分级 forceCalm（FAR/PARK）。
     * 不依赖极致模式（治压测后卡在低 PhysTPS）；跑分采样中由 QoS 侧跳过。
     */
    public static boolean shouldCriticalCalm() {
        VSPhysicsSoftTuner.ensureLoaded();
        return critStreak >= VSPhysicsSoftTuner.critCalmTicks();
    }

    /**
     * CRITICAL 持续更久 → 自动执行 SAFE 止血建议（不开跑分/归因）。
     */
    public static boolean shouldAutoSafeAdvice() {
        if (!extremeMode) return false;
        VSPhysicsSoftTuner.ensureLoaded();
        return critStreak >= Math.max(60, VSPhysicsSoftTuner.critCalmTicks() * 2);
    }

    /** 供 publish 的轻量访问口（避免循环依赖时用方法引用） */
    public interface ServerLevelAccess {
        long gameTime();
        double physTps();
    }
}
