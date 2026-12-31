package com.yourname.radaraddon.vs2;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.UUID;

/**
 * 自动 A/B：原版外围（关极致/软调档/休眠并解冻）vs 本模组优化（全开+休眠闲船）。
 * 采 PhysTPS / 岛峰，自动给结论。不删船。
 */
public final class PhysBenchExperiment {

    private static volatile PhysBenchPhase phase = PhysBenchPhase.IDLE;
    private static volatile String statusLine = "";
    private static volatile String conclusion = "";
    private static volatile UUID notifier;
    private static volatile long phaseUntilGt;
    private static volatile int sampleSeconds = 40;
    private static final int WARM_SECONDS = 8;

    private static boolean savedExtreme;
    private static boolean savedSoft;
    private static boolean savedAutoSleep;
    private static boolean settingsSaved;

    private static double sumA, sumB;
    private static double minA = 999, minB = 999, maxA, maxB;
    private static int nA, nB;
    private static double islandSumA, islandSumB;
    private static int islandNA, islandNB;
    private static int shipsAtStart;

    private PhysBenchExperiment() {}

    public static PhysBenchPhase phase() { return phase; }
    public static String statusLine() { return statusLine == null ? "" : statusLine; }
    public static String conclusion() { return conclusion == null ? "" : conclusion; }
    public static boolean busy() {
        return phase != PhysBenchPhase.IDLE && phase != PhysBenchPhase.DONE;
    }

    /** 给 GUI / Snapshot 用的一行 */
    public static String guiLine() {
        if (busy()) return "【对比中】" + statusLine;
        if (phase == PhysBenchPhase.DONE && !conclusion.isEmpty()) return "【对比】" + conclusion;
        return "";
    }

    public static synchronized void clear(ServerLevel level) {
        if (settingsSaved && level != null) {
            restoreSettings(level);
        }
        resetState();
        statusLine = "对比已取消";
        conclusion = "";
    }

    /**
     * @param secondsPerPhase 每阶段采样秒数（不含预热），夹在 15–90
     */
    public static synchronized boolean start(ServerLevel level, ServerPlayer player, int secondsPerPhase) {
        if (level == null) return false;
        if (busy()) {
            statusLine = "已有对比在跑，先 /vsphys bench cancel";
            return false;
        }
        if (PhysScoreRunner.busy()) {
            statusLine = "请先结束跑分 /vsphys score cancel";
            return false;
        }
        sampleSeconds = Math.max(15, Math.min(90, secondsPerPhase));
        notifier = player == null ? null : player.getUUID();
        savedExtreme = PhysicsLoadGovernor.isExtremeMode();
        savedSoft = VSPhysicsSoftTuner.isEnabled();
        savedAutoSleep = ShipQosManager.isAutoSleep();
        settingsSaved = true;
        shipsAtStart = VS2ReflectionHelper.getAllShips(level).size();
        sumA = sumB = 0;
        minA = minB = 999;
        maxA = maxB = 0;
        nA = nB = 0;
        islandSumA = islandSumB = 0;
        islandNA = islandNB = 0;
        conclusion = "";
        phase = PhysBenchPhase.PREP_A;
        statusLine = String.format("准备原版阶段（每段%d秒+预热%d秒）船≈%d…",
                sampleSeconds, WARM_SECONDS, shipsAtStart);
        notify(level, "§b[对比] §f开始 A/B：先测「原版外围」，请尽量保持船在动/负载稳定。");
        enterVanilla(level);
        schedule(level, 2); // 短缓冲后进预热
        return true;
    }

    public static synchronized void tick(ServerLevel level) {
        if (level == null) return;
        if (phase == PhysBenchPhase.IDLE || phase == PhysBenchPhase.DONE) return;
        long gt = level.getGameTime();
        if (gt < phaseUntilGt) {
            // 采样阶段持续记账
            if (phase == PhysBenchPhase.SAMPLE_A || phase == PhysBenchPhase.SAMPLE_B) {
                sampleOnce(level, phase == PhysBenchPhase.SAMPLE_A);
            }
            updateProgress(level, gt);
            return;
        }
        switch (phase) {
            case PREP_A -> {
                phase = PhysBenchPhase.WARM_A;
                statusLine = "原版预热中…";
                schedule(level, WARM_SECONDS);
            }
            case WARM_A -> {
                phase = PhysBenchPhase.SAMPLE_A;
                statusLine = "采样原版 PhysTPS…";
                notify(level, "§e[对比] §f原版采样开始（" + sampleSeconds + "s）");
                schedule(level, sampleSeconds);
            }
            case SAMPLE_A -> {
                phase = PhysBenchPhase.PREP_B;
                statusLine = "切换到优化阶段…";
                enterOptimized(level);
                schedule(level, 2);
            }
            case PREP_B -> {
                phase = PhysBenchPhase.WARM_B;
                statusLine = "优化预热中…";
                schedule(level, WARM_SECONDS);
            }
            case WARM_B -> {
                phase = PhysBenchPhase.SAMPLE_B;
                statusLine = "采样优化 PhysTPS…";
                notify(level, "§a[对比] §f优化采样开始（" + sampleSeconds + "s）");
                schedule(level, sampleSeconds);
            }
            case SAMPLE_B -> finish(level);
            default -> {}
        }
    }

    private static void finish(ServerLevel level) {
        double avgA = nA > 0 ? sumA / nA : -1;
        double avgB = nB > 0 ? sumB / nB : -1;
        double islA = islandNA > 0 ? islandSumA / islandNA : -1;
        double islB = islandNB > 0 ? islandSumB / islandNB : -1;
        restoreSettings(level);
        phase = PhysBenchPhase.DONE;
        settingsSaved = false;

        if (avgA < 0 || avgB < 0 || nA < 3 || nB < 3) {
            conclusion = "样本不足，请有船活动时重试 /vsphys bench";
            statusLine = conclusion;
            notify(level, "§c[对比] §f" + conclusion);
            return;
        }

        double delta = avgB - avgA;
        double pct = avgA > 0.5 ? (delta / avgA) * 100.0 : 0;
        String verdict;
        if (delta >= 8 || pct >= 15) {
            verdict = "明显更好";
        } else if (delta >= 3 || pct >= 6) {
            verdict = "有改善";
        } else if (delta >= 1 || pct >= 2) {
            verdict = "略好";
        } else if (delta > -1.5) {
            verdict = "接近持平（负载可能偏轻）";
        } else {
            verdict = "未见优势（检查是否船已全冻/无活动）";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT,
                "%s | 原版均值%.1f (min%.0f–max%.0f n=%d) → 优化均值%.1f (min%.0f–max%.0f n=%d) | Δ%+.1f (%+.0f%%)",
                verdict, avgA, minA >= 999 ? 0 : minA, maxA, nA,
                avgB, minB >= 999 ? 0 : minB, maxB, nB, delta, pct));
        if (islA >= 0 && islB >= 0) {
            sb.append(String.format(Locale.ROOT, " | 岛峰均值 %.2f→%.2fms", islA, islB));
        }
        sb.append(" | 船≈").append(shipsAtStart);
        conclusion = sb.toString();
        statusLine = "完成 · " + verdict;
        notify(level, "§a[对比结论] §f" + conclusion);
    }

    private static void enterVanilla(ServerLevel level) {
        PhysicsLoadGovernor.setExtremeMode(false);
        VSPhysicsSoftTuner.setEnabled(false);
        ShipQosManager.setAutoSleepTransient(false);
        int u = ShipQosManager.unfreezeAll(level);
        statusLine = "原版外围：已解冻 " + u + " 艘，关极致/软调档/休眠";
    }

    private static void enterOptimized(ServerLevel level) {
        PhysicsLoadGovernor.setExtremeMode(true);
        VSPhysicsSoftTuner.setEnabled(true);
        ShipQosManager.setAutoSleepTransient(true);
        int s = ShipQosManager.sleepAllParked(level);
        statusLine = "优化外围：已休眠闲船 " + s + "，开极致/软调档/休眠";
        notify(level, "§b[对比] §f进入优化阶段（已休眠闲船 " + s + "）");
    }

    private static void restoreSettings(ServerLevel level) {
        PhysicsLoadGovernor.setExtremeMode(savedExtreme);
        VSPhysicsSoftTuner.setEnabled(savedSoft);
        ShipQosManager.setAutoSleepTransient(savedAutoSleep);
        // 不强制恢复每艘冻结态（避免把测试中的活动船冻回去）
        settingsSaved = false;
    }

    private static void sampleOnce(ServerLevel level, boolean phaseA) {
        double tps = -1;
        try {
            var server = level.getServer();
            if (server != null) tps = VS2ReflectionHelper.computePhysTps(server);
        } catch (Throwable ignored) {}
        if (tps < 0) tps = PhysicsLoadGovernor.lastPhysTps();
        if (tps >= 0) {
            if (phaseA) {
                sumA += tps;
                nA++;
                minA = Math.min(minA, tps);
                maxA = Math.max(maxA, tps);
            } else {
                sumB += tps;
                nB++;
                minB = Math.min(minB, tps);
                maxB = Math.max(maxB, tps);
            }
        }
        try {
            var snap = PhysicsIslandTelemetry.peek();
            if (snap != null && snap.islandStepNsMax() > 0) {
                double ms = snap.islandStepNsMax() / 1.0e6;
                if (phaseA) {
                    islandSumA += ms;
                    islandNA++;
                } else {
                    islandSumB += ms;
                    islandNB++;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void updateProgress(ServerLevel level, long gt) {
        long left = Math.max(0, phaseUntilGt - gt);
        double sec = left / 20.0;
        String tag = switch (phase) {
            case WARM_A -> "原版预热";
            case SAMPLE_A -> "原版采样";
            case WARM_B -> "优化预热";
            case SAMPLE_B -> "优化采样";
            default -> phase.name();
        };
        if (phase == PhysBenchPhase.SAMPLE_A && nA > 0) {
            statusLine = String.format(Locale.ROOT, "%s剩余%.0fs 均值%.1f n=%d", tag, sec, sumA / nA, nA);
        } else if (phase == PhysBenchPhase.SAMPLE_B && nB > 0) {
            statusLine = String.format(Locale.ROOT, "%s剩余%.0fs 均值%.1f n=%d", tag, sec, sumB / nB, nB);
        } else {
            statusLine = String.format(Locale.ROOT, "%s剩余%.0fs", tag, sec);
        }
    }

    private static void schedule(ServerLevel level, int seconds) {
        phaseUntilGt = level.getGameTime() + seconds * 20L;
    }

    private static void notify(ServerLevel level, String msg) {
        if (notifier == null || level.getServer() == null) return;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(notifier);
        if (p != null) p.displayClientMessage(Component.literal(msg), false);
    }

    private static void resetState() {
        phase = PhysBenchPhase.IDLE;
        phaseUntilGt = 0;
        notifier = null;
        settingsSaved = false;
        nA = nB = 0;
    }
}
