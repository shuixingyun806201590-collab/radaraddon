package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 体素/LOD 外围：<b>以本局运行中学到的基线为主</b>，不假设单人/多人绝对值。
 * <p>
 * 单人常态可能 6–7k，多人服可能完全不同——因此：
 * <ul>
 *   <li>PhysTPS 健康时对本局体素数做 EMA 基线（不落盘，换存档/进服重学）</li>
 *   <li>告警/休眠优先看「相对基线偏高多少」</li>
 *   <li>绝对阈值只作兜底，且会随基线抬高（避免多人高基线误触，也避免低基线永远达不到）</li>
 * </ul>
 */
public final class PhysicsVoxelGovernor {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static volatile boolean loaded;
    private static volatile boolean enabled = false;
    private static volatile int lastVoxelChunks = -1;
    /** 本局学习的常态体素（不持久化：单人/多人各自重学） */
    private static volatile double baselineVoxels = -1;
    private static volatile int baselineSamples;
    private static volatile int baseLod = -1;
    private static volatile int appliedLod = -1;
    private static volatile boolean bumped;
    private static volatile String lastNote = "";
    private static volatile long lastActionGt = -1;

    /** WARN 时：比基线高多少算异常（相对，SP/MP 通用） */
    private static volatile int warnAboveBaseline = 1500;
    /** FAR 休眠：比基线高多少 */
    private static volatile int farCalmAboveBaseline = 2000;
    /** 绝对兜底下限（仅当还没学到基线时用；学到后改用 max(此值, 基线×倍率)） */
    private static volatile int absoluteFloor = 12000;
    /** 相对基线的绝对暴涨倍率，如 1.5 = 基线 8000 → 有效绝对线 12000 */
    private static volatile double absoluteFactor = 1.5;
    /** 距玩家 ≤ 此值的船不参与体素/危急冷静（格） */
    private static volatile int nearPlayerCalmBlock = 72;

    private PhysicsVoxelGovernor() {}

    public static int lastVoxelChunks() { return lastVoxelChunks; }

    public static boolean isEnabled() {
        ensureLoaded();
        return enabled;
    }

    public static void setEnabled(boolean v) {
        ensureLoaded();
        enabled = v;
        saveCfg();
        if (!v) {
            try {
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                long gt = server == null ? 0 : server.overworld().getGameTime();
                restoreLod(gt, "手动关闭体素LOD");
            } catch (Throwable ignored) {
                restoreLod(0, "手动关闭体素LOD");
            }
        }
        lastNote = v ? "体素LOD：开" : "体素LOD：关";
    }

    public static double baselineVoxels() { return baselineVoxels; }

    public static int baselineSamples() { return baselineSamples; }

    public static String lastNote() { return lastNote == null ? "" : lastNote; }

    public static int nearPlayerCalmBlock() {
        ensureLoaded();
        return Math.max(32, nearPlayerCalmBlock);
    }

    public static void ensureLoaded() {
        if (loaded) return;
        synchronized (PhysicsVoxelGovernor.class) {
            if (loaded) return;
            loadCfg();
            loaded = true;
        }
    }

    /** 进维度/重开可重学（不把单人基线带到多人） */
    public static void resetBaseline() {
        baselineVoxels = -1;
        baselineSamples = 0;
        lastNote = "体素基线已重置（将按本局重学）";
    }

    /** 有效「暴涨」绝对线：有基线则随基线走 */
    public static int effectiveAbsoluteSpike() {
        ensureLoaded();
        if (baselineVoxels > 0 && baselineSamples >= 40) {
            return Math.max(absoluteFloor, (int) Math.round(baselineVoxels * absoluteFactor));
        }
        return absoluteFloor;
    }

    /** 是否体素异常偏高（相对本局基线；未学够基线时用 absoluteFloor） */
    public static boolean isVoxelElevated() {
        ensureLoaded();
        if (lastVoxelChunks < 0) return false;
        int spike = effectiveAbsoluteSpike();
        if (lastVoxelChunks >= spike) return true;
        if (baselineVoxels > 0 && baselineSamples >= 40
                && lastVoxelChunks >= baselineVoxels + farCalmAboveBaseline) {
            return true;
        }
        return false;
    }

    public static void tick(long gameTime, MinecraftServer server) {
        ensureLoaded();
        if (server == null) return;
        if (!enabled) {
            if (bumped) restoreLod(gameTime, "体素LOD关→恢复lod");
            return;
        }
        if (PhysScoreRunner.busy() && !PhysScoreRunner.optsAllowed()) return;

        try {
            lastVoxelChunks = VS2ReflectionHelper.getLoadedVoxelChunks(server);
        } catch (Throwable t) {
            lastVoxelChunks = -1;
        }

        // 仅在健康时学本局基线（单人/多人各自一套内存态）
        double tps = PhysicsLoadGovernor.lastPhysTps();
        if (lastVoxelChunks > 0
                && PhysicsLoadGovernor.rawLoad() == PhysicsLoad.OK
                && tps >= 50) {
            if (baselineVoxels < 0) {
                baselineVoxels = lastVoxelChunks;
                baselineSamples = 1;
            } else {
                baselineVoxels = baselineVoxels * 0.98 + lastVoxelChunks * 0.02;
                if (baselineSamples < 1_000_000) baselineSamples++;
            }
        }

        if (!enabled || !PhysicsLoadGovernor.isExtremeMode() || !VSPhysicsSoftTuner.isEnabled()) {
            if (bumped) restoreLod(gameTime, "极致/软调档/LOD关→恢复lod");
            return;
        }

        PhysicsLoad load = PhysicsLoadGovernor.rawLoad();
        boolean haveBase = baselineVoxels > 0 && baselineSamples >= 40;
        boolean aboveWarn = haveBase && lastVoxelChunks > baselineVoxels + warnAboveBaseline;
        boolean spike = lastVoxelChunks >= effectiveAbsoluteSpike();
        // CRITICAL 始终允许抬 lod（跟体素绝对值无关）
        boolean pressure = load == PhysicsLoad.CRITICAL
                || (load == PhysicsLoad.WARN && (aboveWarn || spike))
                || spike;

        if (pressure) {
            bumpLod(gameTime);
        } else if (load == PhysicsLoad.OK && bumped) {
            if (lastActionGt >= 0 && gameTime - lastActionGt < 100) return;
            restoreLod(gameTime, "负载恢复→lod基线");
        }
    }

    private static void bumpLod(long gt) {
        if (lastActionGt >= 0 && gt - lastActionGt < 40) return;
        Object phys = physicsConfig();
        if (phys == null) return;
        try {
            Integer cur = readLod(phys);
            if (cur == null) {
                lastNote = "无 lodDetail API，跳过";
                return;
            }
            if (!bumped) baseLod = cur;
            int target = Math.min(16, Math.max(cur + 2, (baseLod > 0 ? baseLod : cur) + 4));
            if (appliedLod == target) return;
            if (!writeLod(phys, target)) return;
            appliedLod = target;
            bumped = true;
            lastActionGt = gt;
            lastNote = String.format("lod %d→%d (体素=%d 基线≈%.0f n=%d 暴涨线=%d)",
                    baseLod, target, lastVoxelChunks, baselineVoxels, baselineSamples,
                    effectiveAbsoluteSpike());
            LOGGER.info("[RadarAddon][VoxelGov] {}", lastNote);
        } catch (Throwable t) {
            lastNote = "lod bump失败:" + t.getClass().getSimpleName();
        }
    }

    private static void restoreLod(long gt, String why) {
        if (!bumped || baseLod < 0) {
            bumped = false;
            return;
        }
        Object phys = physicsConfig();
        if (phys == null) return;
        try {
            writeLod(phys, baseLod);
            lastNote = why + " lod=" + baseLod;
            LOGGER.info("[RadarAddon][VoxelGov] {}", lastNote);
        } catch (Throwable ignored) {}
        bumped = false;
        appliedLod = baseLod;
        lastActionGt = gt;
    }

    private static Integer readLod(Object phys) {
        for (String m : new String[]{"getLodDetail", "getShipLod", "getLod"}) {
            try {
                Object v = phys.getClass().getMethod(m).invoke(phys);
                if (v instanceof Number n) return n.intValue();
            } catch (Throwable ignored) {}
        }
        for (String f : new String[]{"lodDetail", "shipLod", "lod"}) {
            try {
                var field = phys.getClass().getField(f);
                Object v = field.get(phys);
                if (v instanceof Number n) return n.intValue();
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean writeLod(Object phys, int value) {
        for (String m : new String[]{"setLodDetail", "setShipLod", "setLod"}) {
            try {
                phys.getClass().getMethod(m, int.class).invoke(phys, value);
                return true;
            } catch (Throwable ignored) {}
        }
        for (String f : new String[]{"lodDetail", "shipLod", "lod"}) {
            try {
                var field = phys.getClass().getField(f);
                field.setInt(phys, value);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static Object physicsConfig() {
        try {
            Class<?> cfg = Class.forName("org.valkyrienskies.core.impl.config.VSCoreConfig");
            Object instance = null;
            try {
                instance = cfg.getField("INSTANCE").get(null);
            } catch (NoSuchFieldException ignored) {}
            Object server = null;
            if (instance != null) {
                try {
                    server = instance.getClass().getField("SERVER").get(instance);
                } catch (NoSuchFieldException e) {
                    try {
                        server = cfg.getMethod("getSERVER").invoke(instance);
                    } catch (Throwable ignored) {}
                }
            }
            if (server == null) {
                try {
                    server = cfg.getField("SERVER").get(null);
                } catch (Throwable ignored) {}
            }
            if (server == null) return null;
            return server.getClass().getMethod("getPhysics").invoke(server);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void loadCfg() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_voxel.json");
            Files.createDirectories(path.getParent());
            if (!Files.isRegularFile(path)) {
                PhysicsVoxelGovernorCfg cfg = new PhysicsVoxelGovernorCfg();
                cfg.defaultsRev = 1;
                cfg.autoLod = Boolean.FALSE;
                try (Writer w = Files.newBufferedWriter(path)) {
                    GSON.toJson(cfg, w);
                }
                applyCfg(cfg);
                return;
            }
            try (Reader r = Files.newBufferedReader(path)) {
                PhysicsVoxelGovernorCfg cfg = GSON.fromJson(r, PhysicsVoxelGovernorCfg.class);
                if (cfg != null) applyCfg(cfg);
            }
        } catch (Exception e) {
            applyCfg(new PhysicsVoxelGovernorCfg());
        }
    }

    public static void migrateDefaultOff() {
        ensureLoaded();
    }

    private static void applyCfg(PhysicsVoxelGovernorCfg cfg) {
        if (cfg == null) cfg = new PhysicsVoxelGovernorCfg();
        if (cfg.warnAboveBaseline > 0) warnAboveBaseline = cfg.warnAboveBaseline;
        if (cfg.farCalmAboveBaseline > 0) farCalmAboveBaseline = cfg.farCalmAboveBaseline;
        if (cfg.absoluteFloor > 0) absoluteFloor = cfg.absoluteFloor;
        if (cfg.absoluteFactor > 1.0) absoluteFactor = cfg.absoluteFactor;
        if (cfg.nearPlayerCalmBlock > 0) nearPlayerCalmBlock = cfg.nearPlayerCalmBlock;
        if (cfg.defaultsRev < 1) {
            enabled = false;
            saveCfg();
            return;
        }
        if (cfg.autoLod != null) enabled = cfg.autoLod;
    }

    private static void saveCfg() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_voxel.json");
            Files.createDirectories(path.getParent());
            PhysicsVoxelGovernorCfg cfg = new PhysicsVoxelGovernorCfg();
            cfg.defaultsRev = 1;
            cfg.autoLod = enabled;
            cfg.warnAboveBaseline = warnAboveBaseline;
            cfg.farCalmAboveBaseline = farCalmAboveBaseline;
            cfg.absoluteFloor = absoluteFloor;
            cfg.absoluteFactor = absoluteFactor;
            cfg.nearPlayerCalmBlock = nearPlayerCalmBlock;
            try (Writer w = Files.newBufferedWriter(path)) {
                GSON.toJson(cfg, w);
            }
        } catch (Exception e) {
            LOGGER.warn("[RadarAddon][VoxelGov] 写配置失败: {}", e.toString());
        }
    }

}
