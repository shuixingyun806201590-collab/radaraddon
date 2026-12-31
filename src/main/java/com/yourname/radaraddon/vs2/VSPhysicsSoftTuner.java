package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 社区实证的 VS 软调档（不改 Krunch 源码）：
 * <ul>
 *   <li>WARN / CRITICAL 档临时调整 subSteps 和 iterations，保持基线物理速度。仅显式启用时在 CRITICAL 档切换 JACOBI</li>
 *   <li>与极致模式解耦：只要软调档开即可按 {@link PhysicsLoadGovernor#rawLoad()} 工作</li>
 *   <li>恢复 OK 后带回基线（有迟滞，避免抖档）</li>
 *   <li>可选一键 synchronizePhysics（治帧队列警告）</li>
 * </ul>
 */
public final class VSPhysicsSoftTuner {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static volatile boolean loaded;
    private static volatile boolean enabled = false;
    private static boolean sleepDedicated = true, sleepIntegrated;
    static double farShipSleepDist = 256, farShipWakeDist = 180;

    static void startSleep(boolean dedicated) {
        ensureLoaded();
        ShipQosManager.setAutoSleepTransient(dedicated ? sleepDedicated : sleepIntegrated);
    }

    static void saveSleep(boolean dedicated, boolean on) {
        ensureLoaded();
        if (dedicated) sleepDedicated = on;
        else sleepIntegrated = on;
        saveCfg();
    }
    private static volatile boolean allowJacobiOnCritical = false;
    private static volatile double warnPhysTps = 45;
    private static volatile double critPhysTps = 30;
    private static volatile double warnIslandMs = 8;
    private static volatile double critIslandMs = 25;
    private static volatile int critCalmTicks = 30; // ~1.5s @20TPS
    private static volatile boolean calmIncludeParked = true;
    private static volatile boolean captureDone;
    private static volatile int baseSubSteps = -1;
    private static volatile int baseIterations = -1;
    private static volatile double basePhysicsSpeed = 1.0;
    private static volatile Object baseSolver; // enum constant
    private static volatile String appliedTier = "BASE";
    private static volatile String lastNote = "未调档";
    private static volatile long lastApplyGt = -1;
    /** 迟滞：raw 负载连续保持才切换档位 */
    private static volatile PhysicsLoad stickyRaw = PhysicsLoad.OK;
    private static volatile int stickyStreak;
    private static volatile PhysicsLoad heldTier = PhysicsLoad.OK;
    /** 最低档地板：究极压测/回升时可锁 CRITICAL，防抖回升 */
    private static volatile PhysicsLoad loadFloor = PhysicsLoad.OK;
    private static volatile int lastAppliedSub = -1;
    private static volatile int lastAppliedIt = -1;

    private VSPhysicsSoftTuner() {}

    /** 锁住最低负载档（如 CRITICAL）；传 OK 清除 */
    public static void setLoadFloor(PhysicsLoad floor) {
        ensureLoaded();
        loadFloor = floor == null ? PhysicsLoad.OK : floor;
        lastNote = "软调档地板=" + loadFloor;
    }

    public static PhysicsLoad loadFloor() {
        ensureLoaded();
        return loadFloor;
    }

    public static void ensureLoaded() {
        if (loaded) return;
        synchronized (VSPhysicsSoftTuner.class) {
            if (loaded) return;
            loadCfg();
            loaded = true;
        }
    }

    public static boolean isEnabled() {
        ensureLoaded();
        return enabled;
    }

    public static void setEnabled(boolean v) {
        ensureLoaded();
        enabled = v;
        saveCfg();
        if (!v) {
            restoreBaseline("手动关闭软调档");
        }
        lastNote = v ? "软调档：开" : "软调档：关（已尝试恢复基线）";
    }

    /** 跑分 A/B 临时开关：不写盘，避免污染 phys_soft.json */
    public static void setEnabledTransient(boolean v) {
        ensureLoaded();
        enabled = v;
        if (!v && captureDone && !"BASE".equals(appliedTier)) {
            restoreBaseline("跑分临时关软调档");
        }
        lastNote = v ? "软调档：临时开" : "软调档：临时关";
    }

    public static double warnPhysTps() { ensureLoaded(); return warnPhysTps; }
    public static double critPhysTps() { ensureLoaded(); return critPhysTps; }
    public static double warnIslandMs() { ensureLoaded(); return warnIslandMs; }
    public static double critIslandMs() { ensureLoaded(); return critIslandMs; }
    public static int critCalmTicks() { ensureLoaded(); return Math.max(10, critCalmTicks); }
    public static boolean calmIncludeParked() { ensureLoaded(); return calmIncludeParked; }

    public static String status() {
        ensureLoaded();
        return String.format("%s | %s | %s",
                enabled ? "开" : "关",
                appliedTier,
                lastNote);
    }

    public static String detailLine() {
        ensureLoaded();
        Object phys = physicsConfig();
        if (phys == null) return "软调档 无VS PhysicsConfig";
        try {
            int ss = (Integer) phys.getClass().getMethod("getSubSteps").invoke(phys);
            int it = (Integer) phys.getClass().getMethod("getIterations").invoke(phys);
            double spd = ((Number) phys.getClass().getMethod("getPhysicsSpeed").invoke(phys)).doubleValue();
            Object sol = phys.getClass().getMethod("getSolver").invoke(phys);
            return String.format("软调档 %s 档=%s sub=%d it=%d spd=%.2f sol=%s 岛阈%.0f/%.0f",
                    enabled ? "开" : "关", appliedTier, ss, it, spd,
                    sol == null ? "?" : sol.toString(),
                    warnIslandMs, critIslandMs);
        } catch (Throwable t) {
            return "软调档 " + status();
        }
    }

    public static boolean isSafeAndSoundPresent() {
        try {
            return ModList.get() != null && (
                    ModList.get().isLoaded("vssafeandsound")
                            || ModList.get().isLoaded("vs_safe_and_sound")
                            || ModList.get().isLoaded("safeandsound"));
        } catch (Throwable t) {
            return classPresent("com.lancas.vssafeandsound.VSSafeAndSoundMod")
                    || classPresent("com.lancas.vs_safe_and_sound.VSSafeAndSound");
        }
    }

    /** 由服务器 tick / 遥测调用：按 rawLoad 软调档；迟滞防抖 + 可选地板锁 */
    public static void tick(long gameTime) {
        ensureLoaded();
        if (!enabled) {
            if (captureDone && !"BASE".equals(appliedTier)) {
                restoreBaseline("软调档关→恢复");
            }
            return;
        }
        if (PhysScoreRunner.busy() && !PhysScoreRunner.optsAllowed()) return;

        if (!captureBaseline()) return;

        PhysicsLoad raw = PhysicsLoadGovernor.rawLoad();
        if (raw == stickyRaw) stickyStreak++;
        else {
            stickyRaw = raw;
            stickyStreak = 1;
        }

        PhysicsLoad desired = heldTier;
        if (loadFloor == PhysicsLoad.CRITICAL) {
            desired = PhysicsLoad.CRITICAL;
        } else if (stickyRaw == PhysicsLoad.CRITICAL && stickyStreak >= 3) {
            desired = PhysicsLoad.CRITICAL;
        } else if (stickyRaw == PhysicsLoad.WARN && stickyStreak >= 5) {
            if (heldTier != PhysicsLoad.CRITICAL || stickyStreak >= 120) {
                desired = PhysicsLoad.WARN;
            }
        } else if (stickyRaw == PhysicsLoad.OK && stickyStreak >= 120) {
            if (!(heldTier == PhysicsLoad.CRITICAL && stickyStreak < 160)) {
                desired = PhysicsLoad.OK;
            }
        } else if (heldTier == PhysicsLoad.CRITICAL
                && stickyRaw != PhysicsLoad.CRITICAL && stickyStreak >= 100) {
            desired = stickyRaw == PhysicsLoad.WARN
                    ? PhysicsLoad.WARN : PhysicsLoad.OK;
        }

        if (loadFloor.ordinal() > desired.ordinal()) {
            desired = loadFloor;
        }

        int cooldown = desired == PhysicsLoad.CRITICAL ? 40 : 30;
        if (lastApplyGt >= 0 && gameTime - lastApplyGt < cooldown) return;

        int wantSub;
        int wantIt;
        double wantSpd;
        Object wantSol;
        String why;
        double isle = PhysicsLoadGovernor.lastIslandPeakMs();
        if (desired == PhysicsLoad.CRITICAL) {
            wantSub = Math.max(5, scaleDown(baseSubSteps, 0.50));
            wantIt = Math.max(2, scaleDown(baseIterations, 0.50));
            wantSpd = basePhysicsSpeed;
            wantSol = allowJacobiOnCritical ? jacobiSolver() : baseSolver;
            why = String.format("危急(岛峰%.1fms)%s→温和兜底", isle,
                    loadFloor == PhysicsLoad.CRITICAL ? "·锁" : "");
        } else if (desired == PhysicsLoad.WARN) {
            wantSub = Math.max(6, scaleDown(baseSubSteps, 0.70));
            wantIt = Math.max(3, scaleDown(baseIterations, 0.75));
            wantSpd = basePhysicsSpeed;
            wantSol = baseSolver;
            why = String.format("告警(岛峰%.1fms)→轻度软降档", isle);
        } else {
            wantSub = baseSubSteps;
            wantIt = baseIterations;
            wantSpd = basePhysicsSpeed;
            wantSol = baseSolver;
            why = "负载恢复→基线";
        }

        if (desired == heldTier && wantSub == lastAppliedSub && wantIt == lastAppliedIt
                && ((desired == PhysicsLoad.OK && "BASE".equals(appliedTier))
                || (desired != PhysicsLoad.OK && !"BASE".equals(appliedTier)))) {
            return;
        }

        PhysicsLoad prevHeld = heldTier;
        heldTier = desired;
        applyTier(desired == PhysicsLoad.OK ? "BASE"
                        : (desired == PhysicsLoad.CRITICAL ? "CRIT" : "WARN"),
                wantSub, wantIt, wantSpd, wantSol, gameTime, why);
        lastAppliedSub = wantSub;
        lastAppliedIt = wantIt;
        // 软调档回到 OK：通知 QoS 阶梯解冻
        if (prevHeld != PhysicsLoad.OK && desired == PhysicsLoad.OK) {
            try {
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                if (server != null) {
                    for (var level : server.getAllLevels()) {
                        ShipQosManager.onSoftRecovery(level);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * 社区常用：synchronizePhysics=true 可缓解帧队列警告（不保证涨 PhysTPS）。
     * @return 结果文案
     */
    public static String setSynchronizePhysics(boolean value) {
        ensureLoaded();
        try {
            Object server = vsCoreServer();
            if (server == null) return "§c未找到 VSCoreConfig.SERVER";
            Object pt = server.getClass().getMethod("getPt").invoke(server);
            if (pt == null) return "§c未找到 PhysicsThreadSettings";
            pt.getClass().getMethod("setSynchronizePhysics", boolean.class).invoke(pt, value);
            lastNote = "synchronizePhysics=" + value;
            LOGGER.info("[RadarAddon][SoftTuner] synchronizePhysics={}", value);
            return value
                    ? "§a已开 synchronizePhysics（社区治帧队列常用；可能略增主线程耦合）"
                    : "§e已关 synchronizePhysics";
        } catch (Throwable t) {
            return "§c设置失败: " + t.getClass().getSimpleName();
        }
    }

    public static Boolean getSynchronizePhysics() {
        try {
            Object server = vsCoreServer();
            if (server == null) return null;
            Object pt = server.getClass().getMethod("getPt").invoke(server);
            if (pt == null) return null;
            return (Boolean) pt.getClass().getMethod("getSynchronizePhysics").invoke(pt);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int scaleDown(int base, double factor) {
        if (base <= 0) base = 20;
        return Math.max(1, (int) Math.round(base * factor));
    }

    private static void applyTier(String tier, int sub, int it, double spd, Object solver, long gt, String why) {
        Object phys = physicsConfig();
        if (phys == null) return;
        try {
            phys.getClass().getMethod("setSubSteps", int.class).invoke(phys, sub);
            phys.getClass().getMethod("setIterations", int.class).invoke(phys, it);
            phys.getClass().getMethod("setPhysicsSpeed", double.class).invoke(phys, spd);
            if (solver != null) {
                try {
                    Method setSol = phys.getClass().getMethod("setSolver", solver.getClass());
                    setSol.invoke(phys, solver);
                } catch (NoSuchMethodException e) {
                    Object cur = phys.getClass().getMethod("getSolver").invoke(phys);
                    if (cur != null && solver.toString().equals(cur.toString())) {
                        // already
                    } else if (cur != null) {
                        Object matched = matchEnum(cur.getClass(), solver.toString());
                        if (matched != null) {
                            phys.getClass().getMethod("setSolver", cur.getClass()).invoke(phys, matched);
                        }
                    }
                }
            }
            appliedTier = tier;
            lastApplyGt = gt;
            lastNote = why + String.format(" sub=%d it=%d spd=%.2f", sub, it, spd);
            if (!tier.equals("BASE")) {
                LOGGER.info("[RadarAddon][SoftTuner] {}", lastNote);
            }
        } catch (Throwable t) {
            lastNote = "调档失败:" + t.getClass().getSimpleName();
            LOGGER.warn("[RadarAddon][SoftTuner] {}", lastNote);
        }
    }

    private static void restoreBaseline(String why) {
        if (!captureDone) return;
        applyTier("BASE", baseSubSteps, baseIterations, basePhysicsSpeed, baseSolver, lastApplyGt, why);
        heldTier = PhysicsLoad.OK;
        stickyStreak = 0;
        lastAppliedSub = baseSubSteps;
        lastAppliedIt = baseIterations;
    }

    private static boolean captureBaseline() {
        if (captureDone) return true;
        Object phys = physicsConfig();
        if (phys == null) return false;
        try {
            baseSubSteps = (Integer) phys.getClass().getMethod("getSubSteps").invoke(phys);
            baseIterations = (Integer) phys.getClass().getMethod("getIterations").invoke(phys);
            basePhysicsSpeed = ((Number) phys.getClass().getMethod("getPhysicsSpeed").invoke(phys)).doubleValue();
            baseSolver = phys.getClass().getMethod("getSolver").invoke(phys);
            captureDone = true;
            appliedTier = "BASE";
            lastNote = String.format("已捕获基线 sub=%d it=%d spd=%.2f",
                    baseSubSteps, baseIterations, basePhysicsSpeed);
            LOGGER.info("[RadarAddon][SoftTuner] {}", lastNote);
            return true;
        } catch (Throwable t) {
            lastNote = "捕获基线失败:" + t.getClass().getSimpleName();
            return false;
        }
    }

    private static Object jacobiSolver() {
        try {
            Object phys = physicsConfig();
            if (phys == null) return null;
            Object cur = phys.getClass().getMethod("getSolver").invoke(phys);
            if (cur == null) return null;
            Object j = matchEnum(cur.getClass(), "JACOBI");
            return j != null ? j : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object matchEnum(Class<?> enumClz, String name) {
        if (enumClz == null || name == null || !enumClz.isEnum()) return null;
        for (Object c : enumClz.getEnumConstants()) {
            if (name.equalsIgnoreCase(String.valueOf(c))) return c;
        }
        return null;
    }

    private static Object physicsConfig() {
        try {
            Object server = vsCoreServer();
            if (server == null) return null;
            return server.getClass().getMethod("getPhysics").invoke(server);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object vsCoreServer() {
        try {
            Class<?> cfg = Class.forName("org.valkyrienskies.core.impl.config.VSCoreConfig");
            Object instance = null;
            try {
                instance = cfg.getField("INSTANCE").get(null);
            } catch (NoSuchFieldException ignored) {}
            if (instance != null) {
                try {
                    return instance.getClass().getField("SERVER").get(instance);
                } catch (NoSuchFieldException e) {
                    try {
                        return cfg.getMethod("getSERVER").invoke(instance);
                    } catch (Throwable ignored) {}
                }
            }
            try {
                return cfg.getField("SERVER").get(null);
            } catch (NoSuchFieldException ignored) {}
            for (Class<?> n : cfg.getDeclaredClasses()) {
                if (n.getSimpleName().equals("Server")) {
                    try {
                        return n.getField("INSTANCE").get(null);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean classPresent(String name) {
        try {
            Class.forName(name, false, VSPhysicsSoftTuner.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void loadCfg() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_soft.json");
            Files.createDirectories(path.getParent());
            if (!Files.isRegularFile(path)) {
                VSPhysicsSoftTunerCfg cfg = new VSPhysicsSoftTunerCfg();
                cfg.defaultsRev = 4;
                try (Writer w = Files.newBufferedWriter(path)) {
                    GSON.toJson(cfg, w);
                }
                applyCfg(cfg);
                return;
            }
            VSPhysicsSoftTunerCfg cfg;
            try (Reader r = Files.newBufferedReader(path)) {
                cfg = GSON.fromJson(r, VSPhysicsSoftTunerCfg.class);
            }
            if (cfg != null) {
                applyCfg(cfg);
                if (cfg.defaultsRev < 4) saveCfg();
            }
        } catch (Exception e) {
            LOGGER.warn("[RadarAddon][SoftTuner] 读配置失败: {}", e.toString());
            applyCfg(new VSPhysicsSoftTunerCfg());
        }
    }

    private static void saveCfg() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_soft.json");
            Files.createDirectories(path.getParent());
            VSPhysicsSoftTunerCfg cfg = snapshotCfg();
            try (Writer w = Files.newBufferedWriter(path)) {
                GSON.toJson(cfg, w);
            }
        } catch (Exception e) {
            LOGGER.warn("[RadarAddon][SoftTuner] 写配置失败: {}", e.toString());
        }
    }

    static volatile VSPhysicsSoftTunerCfg options = new VSPhysicsSoftTunerCfg();

    private static VSPhysicsSoftTunerCfg snapshotCfg() {
        VSPhysicsSoftTunerCfg cfg = options;
        cfg.defaultsRev = 4;
        cfg.enabled = enabled;
        cfg.autoSleepOnDedicated = sleepDedicated;
        cfg.autoSleepOnIntegrated = sleepIntegrated;
        cfg.farShipSleepDist = farShipSleepDist;
        cfg.farShipWakeDist = farShipWakeDist;
        cfg.allowJacobiOnCritical = allowJacobiOnCritical;
        cfg.warnPhysTps = warnPhysTps;
        cfg.critPhysTps = critPhysTps;
        cfg.warnIslandMs = warnIslandMs;
        cfg.critIslandMs = critIslandMs;
        cfg.critCalmTicks = critCalmTicks;
        cfg.calmIncludeParked = calmIncludeParked;
        return cfg;
    }

    public static void migrateDefaultOff() {
        ensureLoaded();
    }

    private static void applyCfg(VSPhysicsSoftTunerCfg cfg) {
        if (cfg == null) cfg = new VSPhysicsSoftTunerCfg();
        cfg.terrainVoxelMarginBlocks = Math.max(16, Math.min(512, cfg.terrainVoxelMarginBlocks));
        cfg.terrainVoxelPlayerChunks = Math.max(0, Math.min(8, cfg.terrainVoxelPlayerChunks));
        cfg.terrainVoxelEvictSec = Math.min(86400, cfg.terrainVoxelEvictSec);
        cfg.giantBuoyancyCacheStride = Math.max(1, Math.min(8, cfg.giantBuoyancyCacheStride));
        if (!(cfg.giantBuoyancyCacheMinMass > 0)) cfg.giantBuoyancyCacheMinMass = 50000;
        if (!(cfg.giantBuoyancyCacheMinBox > 0)) cfg.giantBuoyancyCacheMinBox = 80000;
        if (!(cfg.giantShipVoxelSimplifyMinBox > 0)) cfg.giantShipVoxelSimplifyMinBox = 80000;
        if (!(cfg.dockAnchorMinBox > 0)) cfg.dockAnchorMinBox = 80000;
        cfg.dockAnchorHoldTicks = Math.max(1, cfg.dockAnchorHoldTicks);
        cfg.dockAnchorCooldownTicks = Math.max(1, cfg.dockAnchorCooldownTicks);
        options = cfg;
        allowJacobiOnCritical = cfg.defaultsRev >= 2 && cfg.allowJacobiOnCritical;
        if (cfg.warnPhysTps > 0) warnPhysTps = cfg.warnPhysTps;
        if (cfg.critPhysTps > 0) critPhysTps = cfg.critPhysTps;
        if (cfg.warnIslandMs > 0) warnIslandMs = cfg.warnIslandMs;
        if (cfg.critIslandMs > 0) critIslandMs = cfg.critIslandMs;
        if (cfg.critCalmTicks > 0) critCalmTicks = cfg.critCalmTicks;
        calmIncludeParked = cfg.calmIncludeParked;
        enabled = cfg.defaultsRev >= 1 && cfg.enabled;
        sleepDedicated = cfg.autoSleepOnDedicated;
        sleepIntegrated = cfg.autoSleepOnIntegrated;
        farShipSleepDist = Double.isFinite(cfg.farShipSleepDist) && cfg.farShipSleepDist >= 74 ? cfg.farShipSleepDist : 256;
        double wake = Double.isFinite(cfg.farShipWakeDist) ? cfg.farShipWakeDist : 180;
        farShipWakeDist = Math.max(72, Math.min(farShipSleepDist - 1, wake));
    }
}

