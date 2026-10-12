package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 提升物理流畅度：在物理/岛步进线程上提高优先级，并可选绑到指定 CPU 核。
 */
public final class PhysicsThreadBooster {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<Long> APPLIED = ConcurrentHashMap.newKeySet();
    /** 本线程是否已成功完成「提权+（若开启）亲和性」 */
    private static final ThreadLocal<Boolean> DONE_OK = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Integer> APPLIED_EPOCH = ThreadLocal.withInitial(() -> -1);
    private static final AtomicInteger HOOK_HITS = new AtomicInteger();

    private static volatile boolean loaded;
    private static volatile boolean boostPriority = false;
    private static volatile boolean affinityEnabled = false;
    private static volatile int affinityCore = -1;
    private static volatile int defaultsRev = 0;
    /** 本会话亲和性 API 不可用时放弃，避免每 tick 重试把 hooks 刷爆 */
    private static volatile boolean affinityGaveUp;
    private static volatile boolean lastAffinityOk;
    private static volatile boolean lastPriorityOk;
    private static volatile String lastStatus = "未应用（等物理步进触发）";
    private static volatile String lastAffError = "";
    /** 开关变化后让物理线程重新 apply */
    private static volatile int applyEpoch;

    private PhysicsThreadBooster() {}

    public static String status() {
        ensureLoaded();
        return lastStatus;
    }

    public static int hookHits() {
        return HOOK_HITS.get();
    }

    public static int appliedThreads() {
        return APPLIED.size();
    }

    public static boolean isBoostPriority() {
        ensureLoaded();
        return boostPriority;
    }

    public static boolean isAffinityEnabled() {
        ensureLoaded();
        return affinityEnabled;
    }

    public static void setBoostPriority(boolean v) {
        ensureLoaded();
        boostPriority = v;
        applyEpoch++;
        if (!v) restoreNamedThreadPriority();
        save();
        lastStatus = v ? "提权：开（等下一物理步进）" : "提权：关";
    }

    public static void setAffinityEnabled(boolean v) {
        ensureLoaded();
        affinityEnabled = v;
        if (v) affinityGaveUp = false;
        applyEpoch++;
        save();
        lastStatus = v ? "绑核：开（等下一物理步进）" : "绑核：关";
    }

    public static boolean isAffinityOk() {
        ensureLoaded();
        return lastAffinityOk && affinityEnabled && !affinityGaveUp;
    }

    public static int affinityCore() {
        ensureLoaded();
        return resolveCore();
    }

    /**
     * PhysBoost「已优化率」：配置项落地完整度（0–100），不是 FPS 增益。
     * 提权 / 绑核 / 钩子活跃按开启项加权。
     */
    public static int optimizedPercent() {
        ensureLoaded();
        int weight = 0;
        int score = 0;
        // 钩子：Mixin 是否真正进了物理路径
        weight += 20;
        if (HOOK_HITS.get() > 0) score += 20;
        if (boostPriority) {
            weight += 40;
            if (lastPriorityOk && !APPLIED.isEmpty()) score += 40;
            else if (!APPLIED.isEmpty()) score += 20;
        }
        if (affinityEnabled) {
            weight += 40;
            if (lastAffinityOk && !affinityGaveUp) score += 40;
            else if (affinityGaveUp && lastPriorityOk) score += 10; // 仅提权部分分
        }
        if (weight <= 0) return 0;
        return Math.min(100, (score * 100) / weight);
    }

    /** PhysTPS 相对目标 60 的达成率（0–100+，显示时通常封顶 100） */
    public static int physTpsAttainmentPercent(double physTps) {
        if (physTps < 0) return -1;
        return (int) Math.round(Math.min(120.0, (physTps / 60.0) * 100.0));
    }

    /** 一行给人看的摘要：已优化率 + 拆解 */
    public static String optimizedSummary(double physTps) {
        ensureLoaded();
        int opt = optimizedPercent();
        int attain = physTpsAttainmentPercent(physTps);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("已优化率 %d%%", opt));
        sb.append(String.format("（钩子%s 提权%s 绑核%s）",
                HOOK_HITS.get() > 0 ? "✓" : "×",
                !boostPriority ? "关" : (lastPriorityOk ? "✓" : "…"),
                !affinityEnabled ? "关" : (lastAffinityOk && !affinityGaveUp ? "✓"
                        : (affinityGaveUp ? "失败" : "…"))));
        if (attain >= 0) {
            sb.append(String.format(" | PhysTPS达成 %d%%", Math.min(100, attain)));
        }
        return sb.toString();
    }

    public static void ensureLoaded() {
        if (loaded) return;
        synchronized (PhysicsThreadBooster.class) {
            if (loaded) return;
            load();
            loaded = true;
        }
    }

    /** 物理线程 / 岛 / world.preStep 入口 */
    public static void applyToCurrentThread() {
        ensureLoaded();
        if (!boostPriority && !affinityEnabled) return;
        if (Boolean.TRUE.equals(DONE_OK.get()) && APPLIED_EPOCH.get() == applyEpoch) return;

        HOOK_HITS.incrementAndGet();
        Thread t = Thread.currentThread();
        long tid = t.getId();
        try {
            if (boostPriority) {
                try {
                    t.setPriority(Thread.MAX_PRIORITY);
                    lastPriorityOk = t.getPriority() >= Thread.MAX_PRIORITY - 1;
                } catch (Throwable ignored) {
                    lastPriorityOk = false;
                }
                tryNativeThreadPriority();
            } else {
                lastPriorityOk = false;
            }
            boolean affOk = true;
            if (affinityEnabled && !affinityGaveUp) {
                affOk = bindCurrentThreadAffinity(resolveCore());
                lastAffinityOk = affOk;
                if (!affOk) {
                    APPLIED.add(tid);
                    if (affinityGaveUp) {
                        // 仅提权也算完成，停止重试
                        DONE_OK.set(true);
                        APPLIED_EPOCH.set(applyEpoch);
                        lastStatus = String.format("已提权「%s」pri=%d aff关(%s) 优化%d%% hooks=%d",
                                safeName(t.getName()), t.getPriority(),
                                lastAffError.isEmpty() ? "?" : lastAffError,
                                optimizedPercent(), HOOK_HITS.get());
                        return;
                    }
                    // 瞬时失败：下次步进再试
                    lastStatus = String.format("提权中「%s」pri=%d core=%d aff失败:%s 优化%d%% hooks=%d",
                            safeName(t.getName()), t.getPriority(), resolveCore(),
                            lastAffError.isEmpty() ? "?" : lastAffError,
                            optimizedPercent(), HOOK_HITS.get());
                    return;
                }
            } else if (!affinityEnabled) {
                lastAffinityOk = false;
            }
            DONE_OK.set(true);
            APPLIED_EPOCH.set(applyEpoch);
            APPLIED.add(tid);
            lastStatus = String.format("已应用「%s」pri=%d core=%s aff=%s 优化%d%% hits=%d",
                    safeName(t.getName()), t.getPriority(),
                    (affinityEnabled && !affinityGaveUp) ? Integer.toString(resolveCore()) : "关",
                    (affinityEnabled && !affinityGaveUp) ? "ok" : "关",
                    optimizedPercent(), HOOK_HITS.get());
            if (APPLIED.size() <= 6) {
                LOGGER.info("[RadarAddon][PhysBoost] {}", lastStatus);
            }
        } catch (Throwable ex) {
            lastStatus = "提升失败: " + ex.getClass().getSimpleName() + " " + ex.getMessage();
            LOGGER.warn("[RadarAddon][PhysBoost] {}", lastStatus);
        }
    }

    /** 扫名线程提权；并刷新状态文案（供 /vsphys boost） */
    public static String sweepNamedThreads() {
        ensureLoaded();
        if (!boostPriority && !affinityEnabled) {
            return lastStatus;
        }
        int n = 0;
        StringBuilder names = new StringBuilder();
        try {
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if (t == null || t.getName() == null) continue;
                String lower = t.getName().toLowerCase();
                if (!(lower.contains("phys") || lower.contains("krunch") || lower.contains("valkyrie")
                        || lower.contains("vs-") || lower.contains("vs_")
                        || lower.contains("pipeline"))) continue;
                n++;
                if (names.length() < 80) {
                    if (names.length() > 0) names.append(',');
                    names.append(safeName(t.getName()));
                }
                if (boostPriority) {
                    try {
                        t.setPriority(Thread.MAX_PRIORITY);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}

        if (DONE_OK.get() || !APPLIED.isEmpty()) {
            // 保留已应用状态
            return lastStatus + " | 名线程扫到" + n;
        }
        if (n > 0) {
            lastStatus = String.format("已提权名线程×%d（%s）；亲和性等物理步进 hooks=%d",
                    n, names, HOOK_HITS.get());
        } else {
            lastStatus = String.format("未扫到phys名线程；hooks=%d（若一直0=Mixin未进物理） core=%d",
                    HOOK_HITS.get(), resolveCore());
        }
        return lastStatus;
    }

    private static String safeName(String n) {
        if (n == null) return "?";
        return n.length() > 24 ? n.substring(0, 23) + "…" : n;
    }

    private static int resolveCore() {
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int c = affinityCore;
        if (c < 0) c = Math.max(0, cores - 1);
        if (c >= cores) c = cores - 1;
        return c;
    }

    /** Windows: THREAD_PRIORITY_HIGHEST = 2, TIME_CRITICAL = 15 */
    private static void tryNativeThreadPriority() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.contains("win")) return;
        try {
            Class<?> k32c = Class.forName("com.sun.jna.platform.win32.Kernel32");
            Object k32 = k32c.getField("INSTANCE").get(null);
            Object handle = k32c.getMethod("GetCurrentThread").invoke(k32);
            // SetThreadPriority(HANDLE, int)
            k32c.getMethod("SetThreadPriority",
                    Class.forName("com.sun.jna.platform.win32.WinNT$HANDLE"),
                    int.class).invoke(k32, handle, 15); // TIME_CRITICAL
        } catch (Throwable t) {
            try {
                Class<?> k32c = Class.forName("com.sun.jna.platform.win32.Kernel32");
                Object k32 = k32c.getField("INSTANCE").get(null);
                Object handle = k32c.getMethod("GetCurrentThread").invoke(k32);
                for (var m : k32c.getMethods()) {
                    if (!"SetThreadPriority".equals(m.getName()) || m.getParameterCount() != 2) continue;
                    m.invoke(k32, handle, 2); // HIGHEST
                    break;
                }
            } catch (Throwable ignored) {}
        }
    }

    private static boolean bindCurrentThreadAffinity(int coreIndex) {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.contains("win")) {
            lastAffError = "非Windows";
            affinityGaveUp = true;
            return false;
        }
        int cores = Runtime.getRuntime().availableProcessors();
        if (coreIndex < 0 || coreIndex >= cores) {
            lastAffError = "核号越界";
            return false;
        }
        // 超过 63 的核需要 GROUP_AFFINITY，普通 mask 不够
        if (coreIndex >= 63) {
            lastAffError = "核≥63需处理器组API";
            affinityGaveUp = true;
            return false;
        }
        long mask = 1L << coreIndex;
        try {
            if (tryKernel32InterfaceAffinity(mask)) {
                lastAffError = "";
                return true;
            }
            // MC 自带 jna-platform 的 Kernel32 常不声明 SetThreadAffinityMask，改走 dll 直调
            if (tryNativeLibraryAffinity(mask)) {
                lastAffError = "";
                return true;
            }
            lastAffError = "无SetThreadAffinityMask";
            affinityGaveUp = true;
        } catch (ClassNotFoundException e) {
            lastAffError = "无JNA";
            affinityGaveUp = true;
        } catch (Throwable t) {
            lastAffError = t.getClass().getSimpleName()
                    + (t.getMessage() != null ? ":" + t.getMessage() : "");
            // UnsatisfiedLink / NoSuchMethod 等视为永久失败
            String msg = lastAffError.toLowerCase();
            if (msg.contains("unsatisfied") || msg.contains("nosuch") || msg.contains("not found")) {
                affinityGaveUp = true;
            }
        }
        return false;
    }

    /** jna-platform Kernel32.INSTANCE（若方法存在） */
    private static boolean tryKernel32InterfaceAffinity(long mask) throws Exception {
        Class<?> k32c;
        try {
            k32c = Class.forName("com.sun.jna.platform.win32.Kernel32");
        } catch (ClassNotFoundException e) {
            return false;
        }
        Object k32 = k32c.getField("INSTANCE").get(null);
        Object handle = k32c.getMethod("GetCurrentThread").invoke(k32);
        for (var m : k32c.getMethods()) {
            if (!"SetThreadAffinityMask".equals(m.getName()) || m.getParameterCount() != 2) continue;
            Class<?> p1 = m.getParameterTypes()[1];
            Object arg1;
            if (p1 == long.class || p1 == Long.TYPE || p1 == Long.class) {
                arg1 = mask;
            } else if (p1.getName().contains("ULONG_PTR") || p1.getName().contains("UINT_PTR")) {
                arg1 = p1.getConstructor(long.class).newInstance(mask);
            } else {
                continue;
            }
            Object prev = m.invoke(k32, handle, arg1);
            if (prev instanceof Number num && num.longValue() == 0L) {
                lastAffError = "WinError(mask被拒)";
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * 直接从 kernel32.dll 取 SetThreadAffinityMask。
     * 不依赖 jna-platform 是否声明该方法。
     */
    private static boolean tryNativeLibraryAffinity(long mask) throws Exception {
        Class<?> nativeLibraryClz = Class.forName("com.sun.jna.NativeLibrary");
        Class<?> functionClz = Class.forName("com.sun.jna.Function");
        Object lib = nativeLibraryClz.getMethod("getInstance", String.class).invoke(null, "kernel32");
        Object getCurrentThread = lib.getClass().getMethod("getFunction", String.class)
                .invoke(lib, "GetCurrentThread");
        Object setAffinity = lib.getClass().getMethod("getFunction", String.class)
                .invoke(lib, "SetThreadAffinityMask");

        Object handle = functionClz.getMethod("invokePointer", Object[].class)
                .invoke(getCurrentThread, (Object) new Object[0]);
        Object prevObj = functionClz.getMethod("invokeLong", Object[].class)
                .invoke(setAffinity, (Object) new Object[]{handle, Long.valueOf(mask)});
        long prev = prevObj instanceof Number n ? n.longValue() : 0L;
        if (prev == 0L) {
            int err = 0;
            try {
                Object getLastError = lib.getClass().getMethod("getFunction", String.class)
                        .invoke(lib, "GetLastError");
                Object errObj = functionClz.getMethod("invokeInt", Object[].class)
                        .invoke(getLastError, (Object) new Object[0]);
                if (errObj instanceof Number n) err = n.intValue();
            } catch (Throwable ignored) {}
            lastAffError = err != 0 ? "WinError" + err : "WinError(mask被拒)";
            return false;
        }
        return true;
    }

    private static void restoreNamedThreadPriority() {
        try {
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if (t == null || t.getName() == null) continue;
                String lower = t.getName().toLowerCase();
                if (!(lower.contains("phys") || lower.contains("krunch") || lower.contains("valkyrie")
                        || lower.contains("vs-") || lower.contains("vs_")
                        || lower.contains("pipeline"))) continue;
                try {
                    t.setPriority(Thread.NORM_PRIORITY);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        APPLIED.clear();
        lastPriorityOk = false;
    }

    private static void save() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_thread.json");
            Files.createDirectories(path.getParent());
            PhysicsThreadBoosterCfg cfg = new PhysicsThreadBoosterCfg();
            cfg.defaultsRev = Math.max(1, defaultsRev);
            cfg.boostPriority = boostPriority;
            cfg.affinityEnabled = affinityEnabled;
            cfg.affinityCore = affinityCore;
            try (Writer w = Files.newBufferedWriter(path)) {
                GSON.toJson(cfg, w);
            }
        } catch (Exception e) {
            LOGGER.warn("[RadarAddon][PhysBoost] 写配置失败: {}", e.toString());
        }
    }

    private static void load() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_thread.json");
            Files.createDirectories(path.getParent());
            if (!Files.isRegularFile(path)) {
                PhysicsThreadBoosterCfg cfg = new PhysicsThreadBoosterCfg();
                cfg.defaultsRev = 1;
                try (Writer w = Files.newBufferedWriter(path)) {
                    GSON.toJson(cfg, w);
                }
                applyCfg(cfg);
                LOGGER.info("[RadarAddon][PhysBoost] 已写默认配置 {}", path.toAbsolutePath());
                return;
            }
            try (Reader r = Files.newBufferedReader(path)) {
                PhysicsThreadBoosterCfg cfg = GSON.fromJson(r, PhysicsThreadBoosterCfg.class);
                if (cfg != null) applyCfg(cfg);
            }
        } catch (Exception e) {
            LOGGER.warn("[RadarAddon][PhysBoost] 读配置失败，用默认: {}", e.toString());
            applyCfg(new PhysicsThreadBoosterCfg());
        }
    }

    public static void migrateDefaultOff() {
        ensureLoaded();
    }

    private static void applyCfg(PhysicsThreadBoosterCfg cfg) {
        if (cfg == null) cfg = new PhysicsThreadBoosterCfg();
        affinityCore = cfg.affinityCore;
        if (cfg.defaultsRev < 1) {
            boostPriority = false;
            affinityEnabled = false;
            defaultsRev = 1;
            save();
            return;
        }
        boostPriority = cfg.boostPriority;
        affinityEnabled = cfg.affinityEnabled;
        defaultsRev = cfg.defaultsRev;
        // 绑核默认 json 为关；是否启用由 vsphys「开关」页 / 配置决定（不再在集成服强行覆盖）
    }
}

