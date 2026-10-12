package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 自动归因：冻结嫌疑船前后对比 PhysTPS，推理该船是否拖物理。
 * 不删船；实验结束可自动解冻（未确认有罪时）。
 * <p>
 * 自动队列优先级：HOT / 最热岛船 / CLOSE / 高嫌疑分 / 施力密集。
 */
public final class PhysAttributionExperiment {

    public enum Phase { IDLE, BASELINE, FROZEN, DONE }

    private static volatile Phase phase = Phase.IDLE;
    private static volatile long targetShipId;
    private static volatile double tpsBefore = -1;
    private static volatile double tpsAfter = -1;
    private static volatile int waitLeft;
    private static volatile String conclusion = "";
    private static volatile boolean autoMode;
    private static volatile int autoTried;
    private static final int WAIT_TICKS = 40; // ~2s; diag tick every 5 game ticks
    private static final int MAX_AUTO = 4;
    private static volatile boolean wasFrozenBefore;
    private static final java.util.Set<Long> TRIED = new java.util.HashSet<>();

    private PhysAttributionExperiment() {}

    public static Phase phase() { return phase; }
    public static long targetShipId() { return targetShipId; }
    public static double tpsBefore() { return tpsBefore; }
    public static double tpsAfter() { return tpsAfter; }
    public static String conclusion() { return conclusion == null ? "" : conclusion; }
    public static boolean autoMode() { return autoMode; }

    public static synchronized void clear(ServerLevel level) {
        if (phase == Phase.FROZEN && targetShipId > 0 && !wasFrozenBefore) {
            ShipQosManager.unfreezeShip(level, targetShipId);
        }
        phase = Phase.IDLE;
        targetShipId = 0;
        tpsBefore = tpsAfter = -1;
        waitLeft = 0;
        conclusion = "";
        autoMode = false;
        autoTried = 0;
        wasFrozenBefore = false;
        TRIED.clear();
    }

    public static synchronized boolean start(ServerLevel level, long shipId, boolean auto) {
        if (shipId <= 0) return false;
        if (phase != Phase.IDLE && phase != Phase.DONE) {
            clear(level);
        }
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) {
            conclusion = "找不到船 #" + shipId;
            phase = Phase.DONE;
            return false;
        }
        autoMode = auto;
        targetShipId = shipId;
        TRIED.add(shipId);
        tpsBefore = tpsAfter = -1;
        wasFrozenBefore = ShipQosManager.isFrozen(shipId);
        waitLeft = WAIT_TICKS;
        phase = Phase.BASELINE;
        conclusion = "采样基线 PhysTPS 中… 目标 #" + shipId;
        return true;
    }

    /** 智能自动归因：按加权队列试嫌疑船 */
    public static synchronized boolean startAuto(ServerLevel level) {
        autoTried = 0;
        TRIED.clear();
        return startNextAuto(level);
    }

    private static boolean startNextAuto(ServerLevel level) {
        var snap = PhysicsTelemetry.snapshot(level);
        long hotIslandShip = snap.hottestIslandShipId();
        List<PhysicsTelemetryShipSample> ranked = new ArrayList<>();
        for (var s : snap.topSuspects()) {
            if (s.frozen() || TRIED.contains(s.id())) continue;
            // 有人在开的 ACTIVE 船降权但仍可测（放队列后部）
            ranked.add(s);
        }
        ranked.sort(Comparator.comparingDouble((PhysicsTelemetryShipSample s) ->
                attribPriority(s, hotIslandShip)).reversed());

        if (!ranked.isEmpty()) {
            autoTried++;
            var pick = ranked.get(0);
            boolean ok = start(level, pick.id(), true);
            if (ok) {
                conclusion = String.format("智能归因队列：试 #%d（%s）…",
                        pick.id(), pick.riskTag());
            }
            return ok;
        }
        phase = Phase.DONE;
        conclusion = "自动归因：没有可测的活跃嫌疑船";
        return false;
    }

    /** 越高越优先测 */
    static double attribPriority(PhysicsTelemetryShipSample s, long hotIslandShip) {
        double p = s.suspectScore();
        if (s.inducerHot()) p += 1000;
        if (hotIslandShip > 0 && s.id() == hotIslandShip) p += 300;
        if (s.islandHot()) p += 250;
        if (s.closePair() || s.closeWith() > 0) p += 150;
        p += (s.forceHits() + s.torqueHits()) * 3.0;
        p += Math.min(80, s.forceMag() / 100000.0);
        p += s.risk().ordinal() * 200.0;
        if ("ACTIVE".equals(s.life())) p -= 400; // 有人开船：后测
        if ("FAR".equals(s.life()) || "PARKED".equals(s.life())) p += 80;
        return p;
    }

    public static synchronized void tick(ServerLevel level) {
        if (phase == Phase.IDLE || phase == Phase.DONE) return;
        double tps = PhysicsLoadGovernor.lastPhysTps();
        if (waitLeft > 0) {
            waitLeft -= 5; // diag tick every 5 game ticks
            return;
        }
        if (phase == Phase.BASELINE) {
            tpsBefore = tps;
            if (!wasFrozenBefore) {
                ShipQosManager.freezeShip(level, targetShipId);
            }
            waitLeft = WAIT_TICKS;
            phase = Phase.FROZEN;
            conclusion = String.format("基线 PhysTPS=%.1f，已冻结 #%d，复测中…", tpsBefore, targetShipId);
            return;
        }
        if (phase == Phase.FROZEN) {
            tpsAfter = tps;
            double delta = (tpsAfter >= 0 && tpsBefore >= 0) ? (tpsAfter - tpsBefore) : 0;
            // 结合岛耗时：冻后若最热岛消失/总岛耗时明显下降，也算有罪
            var isle = PhysicsIslandTelemetry.peek();
            boolean islandDrop = isle.islandStepNsMax() > 0
                    && isle.hottestIslandShipId() != targetShipId
                    && delta >= 1.0;
            boolean guilty = delta >= 2.5
                    || (tpsBefore >= 0 && tpsBefore < 45 && tpsAfter >= tpsBefore + 1.5)
                    || islandDrop && delta >= 1.5;
            if (guilty) {
                conclusion = String.format(
                        "§a归因：#%d 高嫌疑 — 冻结后 PhysTPS %.1f → %.1f (Δ%+.1f)。建议保持冻结或智诊处理。",
                        targetShipId, tpsBefore, tpsAfter, delta);
                phase = Phase.DONE;
            } else {
                conclusion = String.format(
                        "§e归因：#%d 证据不足 — 冻结后 PhysTPS %.1f → %.1f (Δ%+.1f)。",
                        targetShipId, tpsBefore, tpsAfter, delta);
                if (!wasFrozenBefore) {
                    ShipQosManager.unfreezeShip(level, targetShipId);
                }
                if (autoMode && autoTried < MAX_AUTO) {
                    phase = Phase.IDLE;
                    if (startNextAuto(level)) return;
                }
                phase = Phase.DONE;
            }
        }
    }
}
