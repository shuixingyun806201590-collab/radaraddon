package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * PhysScore {@value #PROTOCOL} — 模拟多人服逐档加压（真服化）：
 * <pre>
 * 档1 闲置混用：少数人巡航，其余停泊；活跃名单会轮换（上下船）
 * 档2 少人开船：巡航+轻对撞混合
 * 档3 多人使用：船队互撞为主
 * 档4 究极压力：全船硬撞
 * 回升：记达到 PhysTPS≥45/≥55 的秒数
 * A=无优化；B=有优化（闲船休眠+软调档锁）
 * </pre>
 */
public final class PhysScoreRunner {

    public static final String PROTOCOL = "PHYSCORE_MP_v5";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private enum DriveStyle { CRUISE, MIXED, BRAWL, ULTIMATE }

    /** 四档：人数感 / 风格 / 驱动力度 / 时长 */
    private static final Gear[] GEARS = {
            new Gear(1, "闲置混用", 2, 0.55, 20, DriveStyle.CRUISE),
            new Gear(2, "少人开船", 4, 0.80, 22, DriveStyle.MIXED),
            new Gear(3, "多人使用", 8, 1.00, 28, DriveStyle.BRAWL),
            // 究极：驱动上限 32→16，少假活跃；B 侧硬冻其余
            new Gear(4, "究极压力", 16, 1.25, 35, DriveStyle.ULTIMATE),
    };

    private static final int WARM_SECONDS = 8;
    private static final int COOL_SECONDS = 8;
    private static final int RECOVER_SECONDS = 35;

    public enum Phase {
        IDLE,
        PREP_A, WARM_A, GEAR_A, RECOVER_A,
        COOL,
        PREP_B, WARM_B, GEAR_B, RECOVER_B,
        DONE
    }

    private static volatile Phase phase = Phase.IDLE;
    private static volatile String statusLine = "";
    private static volatile String lastResult = "";
    private static volatile String lastVerdict = "";
    private static volatile UUID notifier;
    private static volatile long phaseUntilGt;
    private static volatile boolean abMode = true;
    private static volatile int gearIndex;
    private static volatile double durationScale = 1.0;

    private static boolean savedExtreme, savedSoft, savedAutoSleep, settingsSaved;
    private static volatile boolean optsAllowed;

    private static Acc stressA = new Acc();
    private static Acc stressB = new Acc();
    private static Acc recoverA = new Acc();
    private static Acc recoverB = new Acc();
    private static final Acc[] gearAccA = new Acc[GEARS.length];
    private static final Acc[] gearAccB = new Acc[GEARS.length];
    private static int ships;
    private static int lastDriven;
    private static int lastScore;
    private static int bestScore;
    private static String bestDetail = "";
    private static Cert lastCert;
    private static Cert pairSlot;
    /** 真服轮换：当前「有人开」的船 id */
    private static final List<Long> activeRoster = new ArrayList<>();
    private static long rosterNextRefreshGt;

    static {
        for (int i = 0; i < GEARS.length; i++) {
            gearAccA[i] = new Acc();
            gearAccB[i] = new Acc();
        }
        loadBest();
    }

    private PhysScoreRunner() {}

    public static Phase phase() { return phase; }
    public static boolean busy() { return phase != Phase.IDLE && phase != Phase.DONE; }
    public static boolean optsAllowed() { return optsAllowed && busy(); }
    public static String statusLine() { return statusLine == null ? "" : statusLine; }
    public static String lastResult() { return lastResult == null ? "" : lastResult; }
    public static String lastVerdict() { return lastVerdict == null ? "" : lastVerdict; }
    public static int lastScore() { return lastScore; }
    public static int bestScore() { return bestScore; }
    public static Cert lastCert() { return lastCert; }

    public static String guiLine() {
        if (busy()) return "【跑分中】" + statusLine;
        if (!lastResult.isEmpty()) return "【跑分】" + lastResult;
        if (bestScore > 0) return "【跑分】本机纪录 " + bestScore + "  · /vsphys score";
        return "";
    }

    public static synchronized void clear(ServerLevel level) {
        // onStop calls this for every level on every shutdown: with no run there is nothing of ours to undo
        boolean active = settingsSaved || phase != Phase.IDLE;
        if (settingsSaved && level != null) restore();
        if (active && level != null) ShipQosManager.unfreezeAll(level);
        VSPhysicsSoftTuner.setLoadFloor(PhysicsLoad.OK);
        phase = Phase.IDLE;
        phaseUntilGt = 0;
        settingsSaved = false;
        optsAllowed = false;
        activeRoster.clear();
        statusLine = "跑分已取消";
    }

    /**
     * @param secondsHint 60–180，用于拉长/缩短各档时长（默认约等于 scale=1）
     */
    public static synchronized boolean start(ServerLevel level, ServerPlayer player, int secondsHint) {
        return startInternal(level, player, secondsHint, true);
    }

    public static synchronized boolean startSolo(ServerLevel level, ServerPlayer player, int secondsHint) {
        return startInternal(level, player, secondsHint, false);
    }

    private static boolean startInternal(ServerLevel level, ServerPlayer player, int secondsHint, boolean ab) {
        if (level == null) return false;
        if (busy()) {
            statusLine = "跑分进行中";
            return false;
        }
        if (PhysBenchExperiment.busy()) {
            statusLine = "请先结束自动对比";
            return false;
        }
        abMode = ab;
        // 100s 基准总硬压时长 → scale
        durationScale = Math.max(0.7, Math.min(1.8, Math.max(60, Math.min(180, secondsHint)) / 100.0));
        notifier = player == null ? null : player.getUUID();
        savedExtreme = PhysicsLoadGovernor.isExtremeMode();
        savedSoft = VSPhysicsSoftTuner.isEnabled();
        savedAutoSleep = ShipQosManager.isAutoSleep();
        settingsSaved = true;
        ships = VS2ReflectionHelper.getAllShips(level).size();
        stressA = new Acc();
        stressB = new Acc();
        recoverA = new Acc();
        recoverB = new Acc();
        for (int i = 0; i < GEARS.length; i++) {
            gearAccA[i] = new Acc();
            gearAccB[i] = new Acc();
        }
        gearIndex = 0;
        lastDriven = 0;
        lastResult = "";
        lastVerdict = "";
        lastScore = 0;
        lastCert = null;
        optsAllowed = false;

        applyOpts(false);
        int u = ShipQosManager.unfreezeAll(level);
        // 开局先把「没人用」的船清干净，再按档位解冻驱动
        ShipQosManager.forceCalmAll(level);

        phase = Phase.PREP_A;
        int est = estimateSeconds(ab);
        statusLine = String.format("多人逐档 解冻后再收尾闲船 船≈%d…", ships);
        if (ab) {
            notify(level, String.format(
                    "§b[跑分] §f%s | 模拟多人：档1闲置→档2少人→档3多人→档4究极 → 回升 | A无优化/B有优化 | 约%ds",
                    PROTOCOL, est));
        } else {
            notify(level, String.format(
                    "§b[跑分] §f单边多人逐档（外围全关）约%ds。第三方mod：关/开各solo再 diff", est));
        }
        notify(level, "§7档位: ①巡航闲置 ②少人混合 ③多人互撞 ④究极 → 回升曲线(≥45/≥55秒)");
        schedule(level, 2);
        return true;
    }

    private static int estimateSeconds(boolean ab) {
        int g = 0;
        for (Gear gear : GEARS) g += gearSec(gear);
        int one = WARM_SECONDS + g + RECOVER_SECONDS;
        return ab ? one * 2 + COOL_SECONDS + 6 : one + 4;
    }

    private static int gearSec(Gear g) {
        return Math.max(12, (int) Math.round(g.seconds * durationScale));
    }

    public static synchronized String diffText() {
        if (lastCert != null && "AB".equals(lastCert.mode)) {
            return lastCert.summaryLine == null ? lastResult : lastCert.summaryLine;
        }
        if (pairSlot != null && lastCert != null && "SOLO".equals(lastCert.mode)) {
            return formatPairDiff(pairSlot, lastCert);
        }
        if (lastCert == null) return "尚无证明；先 /vsphys score";
        return "需要两次 solo 对照后 /vsphys score diff";
    }

    private static void applyOpts(boolean on) {
        optsAllowed = on;
        PhysicsLoadGovernor.setExtremeMode(on);
        VSPhysicsSoftTuner.setEnabledTransient(on);
        ShipQosManager.setAutoSleepTransient(on);
    }

    /**
     * 真服化驱动：按档位风格（巡航/混合/互撞/究极）+ 活跃名单轮换（模拟上下船）。
     */
    private static void autoDrive(ServerLevel level, int driveCap, double intensity, boolean calmRest) {
        Gear g = (gearIndex >= 0 && gearIndex < GEARS.length) ? GEARS[gearIndex] : GEARS[0];
        long gt = level.getGameTime();
        List<ShipDist> cands = new ArrayList<>();
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            if (ship == null) continue;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) continue;
            cands.add(new ShipDist(ship, id, pos, nearestPlayerDist(level, pos)));
        }
        if (cands.isEmpty()) {
            lastDriven = 0;
            return;
        }

        // 每 8s 轮换「有人开」的船（真服上下船）
        if (gt >= rosterNextRefreshGt || activeRoster.isEmpty()) {
            refreshRoster(cands, driveCap, gt);
            rosterNextRefreshGt = gt + 160;
        }

        java.util.Set<Long> active = new java.util.HashSet<>(activeRoster);
        List<ShipDist> driveList = new ArrayList<>();
        for (ShipDist s : cands) {
            if (active.contains(s.id)) driveList.add(s);
        }
        // 名单位不齐时按近距补齐
        if (driveList.size() < Math.min(driveCap, cands.size())) {
            cands.sort(Comparator.comparingDouble(s -> s.nearest));
            for (ShipDist s : cands) {
                if (driveList.size() >= driveCap) break;
                if (active.contains(s.id)) continue;
                driveList.add(s);
                active.add(s.id);
            }
        }

        for (ShipDist s : cands) {
            if (active.contains(s.id)) continue;
            if (calmRest) {
                // B 究极：硬冻假活跃（CRITICAL_CALM），其余档普通休眠
                if (g.style == DriveStyle.ULTIMATE) {
                    ShipQosManager.freezeShip(level, s.id, ShipQosManager.FreezeReason.CRITICAL_CALM);
                } else {
                    ShipQosManager.freezeShip(level, s.id, ShipQosManager.FreezeReason.IDLE);
                }
            } else {
                VS2ReflectionHelper.setShipVelocityQuiet(s.ship, Vec3.ZERO);
                forceUnsetStatic(s.ship);
            }
        }

        if (driveList.isEmpty()) {
            lastDriven = 0;
            return;
        }

        int driven = 0;
        DriveStyle style = g.style;
        for (int i = 0; i < driveList.size(); i++) {
            ShipDist s = driveList.get(i);
            ShipQosManager.unfreezeShip(level, s.id);
            forceUnsetStatic(s.ship);
            Vec3 vel = velocityForStyle(style, driveList, i, gt, intensity, driveCap);
            VS2ReflectionHelper.setShipVelocityQuiet(s.ship, vel);
            try {
                VS2RecoilHelper.applyRecoilQuiet(s.ship, vel.scale(0.25 * intensity));
            } catch (Throwable ignored) {}
            driven++;
        }
        lastDriven = driven;
    }

    private static void refreshRoster(List<ShipDist> cands, int driveCap, long gt) {
        activeRoster.clear();
        List<ShipDist> shuffled = new ArrayList<>(cands);
        // 近玩家优先，再掺一点随机；究极档缩小有效驱动，少假活跃
        shuffled.sort(Comparator.comparingDouble(s -> s.nearest + ((gt + s.id) % 7) * 3.0));
        int cap = Math.min(driveCap, shuffled.size());
        Gear g = (gearIndex >= 0 && gearIndex < GEARS.length) ? GEARS[gearIndex] : null;
        if (g != null && g.style == DriveStyle.ULTIMATE) {
            // 究极：最多驱动「船数/4」与 driveCap 的较小者，其余硬冻
            cap = Math.min(cap, Math.max(4, shuffled.size() / 4));
            cap = Math.min(cap, driveCap);
        }
        int skip = (int) ((gt / 160) % 3);
        for (int i = skip; i < shuffled.size() && activeRoster.size() < cap; i++) {
            activeRoster.add(shuffled.get(i).id);
        }
        for (int i = 0; i < shuffled.size() && activeRoster.size() < cap; i++) {
            long id = shuffled.get(i).id;
            if (!activeRoster.contains(id)) activeRoster.add(id);
        }
    }

    private static Vec3 velocityForStyle(DriveStyle style, List<ShipDist> driveList, int i,
                                         long gt, double intensity, int driveCap) {
        ShipDist s = driveList.get(i);
        double ph = gt * 0.15 + i * 1.3;
        switch (style) {
            case CRUISE -> {
                // 缓速巡航：水平绕圈 + 轻颠簸（像有人开着逛）
                double yaw = ph * 0.4 + i;
                Vec3 fwd = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
                double speed = (3.5 + 1.5 * Math.sin(ph)) * intensity;
                return fwd.scale(speed).add(0, 0.4 * Math.sin(ph * 0.5) * intensity, 0);
            }
            case MIXED -> {
                if ((i & 1) == 0) {
                    double yaw = ph * 0.35 + i;
                    return new Vec3(Math.cos(yaw), 0.2 * Math.sin(ph), Math.sin(yaw))
                            .scale((5.0 + 2.0 * Math.sin(ph)) * intensity);
                }
                // 奇数船轻拉向偶数伙伴
                ShipDist mate = driveList.get(i - 1);
                Vec3 to = mate.pos.subtract(s.pos);
                double dist = to.length();
                Vec3 dir = dist > 0.5 ? to.scale(1.0 / dist) : new Vec3(1, 0, 0);
                return dir.scale(6.0 * intensity).add(0, Math.sin(ph) * intensity, 0);
            }
            case BRAWL -> {
                // 两两对撞
                int mateIdx = (i % 2 == 0) ? Math.min(i + 1, driveList.size() - 1) : i - 1;
                ShipDist mate = driveList.get(mateIdx);
                Vec3 to = mate.pos.subtract(s.pos);
                double dist = to.length();
                Vec3 dir = dist > 0.5 ? to.scale(1.0 / dist) : new Vec3(1, 0, 0);
                Vec3 side = new Vec3(-dir.z, 0, dir.x);
                if (side.lengthSqr() > 1e-6) side = side.normalize();
                double smash = (9.0 + 4.0 * Math.sin(ph)) * intensity;
                return dir.scale(smash).add(side.scale(5.0 * Math.cos(ph) * intensity));
            }
            default -> {
                // ULTIMATE：拉向质心硬撞
                double cx = 0, cy = 0, cz = 0;
                for (ShipDist d : driveList) {
                    cx += d.pos.x;
                    cy += d.pos.y;
                    cz += d.pos.z;
                }
                int n = driveList.size();
                Vec3 center = new Vec3(cx / n, cy / n, cz / n);
                Vec3 to = center.subtract(s.pos);
                double dist = to.length();
                Vec3 dir = dist > 0.5 ? to.scale(1.0 / dist) : new Vec3(1, 0, 0);
                Vec3 side = new Vec3(-dir.z, 0, dir.x);
                if (side.lengthSqr() < 1e-6) side = new Vec3(0, 0, 1);
                else side = side.normalize();
                double pull = (8.0 + 5.0 * Math.sin(ph)) * intensity * 1.15;
                double orbit = 11.0 * Math.cos(ph * 1.25) * intensity;
                if ((i & 1) == 1) orbit = -orbit;
                return dir.scale(pull).add(side.scale(orbit)).add(0, 3.0 * Math.sin(ph * 0.65) * intensity, 0);
            }
        }
    }

    private static double nearestPlayerDist(ServerLevel level, Vec3 pos) {
        double best = Double.MAX_VALUE;
        for (Player p : level.players()) {
            double d = p.position().distanceTo(pos);
            if (d < best) best = d;
        }
        return best;
    }

    private static void forceUnsetStatic(Object ship) {
        VsPhysics.setStatic(ship, false);
    }

    public static synchronized void tick(ServerLevel level) {
        if (level == null || phase == Phase.IDLE || phase == Phase.DONE) return;
        long gt = level.getGameTime();
        if (gt < phaseUntilGt) {
            boolean onA = phase == Phase.GEAR_A || phase == Phase.WARM_A;
            boolean onB = phase == Phase.GEAR_B || phase == Phase.WARM_B;
            if ((onA || onB) && gearIndex >= 0 && gearIndex < GEARS.length) {
                Gear g = GEARS[gearIndex];
                boolean calmRest = onB; // B 闲船休眠；A 闲船只刹不住 static
                if (phase == Phase.WARM_A || phase == Phase.GEAR_A
                        || phase == Phase.WARM_B || phase == Phase.GEAR_B) {
                    autoDrive(level, g.driveCap, g.intensity, calmRest);
                }
            }
            if (phase == Phase.GEAR_A && gearIndex < GEARS.length) {
                sampleInto(level, gearAccA[gearIndex]);
                sampleInto(level, stressA);
            }
            if (phase == Phase.GEAR_B && gearIndex < GEARS.length) {
                sampleInto(level, gearAccB[gearIndex]);
                sampleInto(level, stressB);
            }
            if (phase == Phase.RECOVER_A) sampleRecover(level, recoverA);
            if (phase == Phase.RECOVER_B) sampleRecover(level, recoverB);
            updateProgress(gt);
            return;
        }
        switch (phase) {
            case PREP_A -> {
                gearIndex = 0;
                phase = Phase.WARM_A;
                statusLine = "A无优化·预热 档1…";
                schedule(level, WARM_SECONDS);
            }
            case WARM_A -> beginGear(level, true);
            case GEAR_A -> advanceGearOrRecover(level, true);
            case RECOVER_A -> {
                if (!abMode) {
                    finishSolo(level);
                    return;
                }
                phase = Phase.COOL;
                int n = ShipQosManager.forceCalmAll(level);
                statusLine = "段间冷却…";
                notify(level, "§b[跑分] §fA四档结束，冷却" + COOL_SECONDS + "s（收尾" + n + "）→B有优化");
                schedule(level, COOL_SECONDS);
            }
            case COOL -> {
                phase = Phase.PREP_B;
                applyOpts(true);
                ShipQosManager.forceCalmAll(level);
                statusLine = "B有优化·准备…";
                notify(level, "§a[跑分] §f进入B：优化全开；闲船可休眠，活跃船逐档加压");
                schedule(level, 2);
            }
            case PREP_B -> {
                gearIndex = 0;
                phase = Phase.WARM_B;
                statusLine = "B有优化·预热 档1…";
                schedule(level, WARM_SECONDS);
            }
            case WARM_B -> beginGear(level, false);
            case GEAR_B -> advanceGearOrRecover(level, false);
            case RECOVER_B -> finishAb(level);
            default -> {}
        }
    }

    private static void beginGear(ServerLevel level, boolean sideA) {
        if (gearIndex >= GEARS.length) {
            startRecover(level, sideA);
            return;
        }
        Gear g = GEARS[gearIndex];
        if (sideA) gearAccA[gearIndex].reset();
        else gearAccB[gearIndex].reset();
        activeRoster.clear();
        rosterNextRefreshGt = 0;
        // B 究极档：锁软调档深降，防抖
        if (!sideA && g.style == DriveStyle.ULTIMATE) {
            VSPhysicsSoftTuner.setLoadFloor(PhysicsLoad.CRITICAL);
        }
        phase = sideA ? Phase.GEAR_A : Phase.GEAR_B;
        int sec = gearSec(g);
        statusLine = String.format("%s档%d·%s…", sideA ? "A" : "B", g.id, g.label);
        String side = sideA ? "A·无优化" : "B·有优化";
        notify(level, String.format("§e[跑分] §f%s 档%d/%d %s | %s 驱动≤%d 强度%.0f%% | %ds",
                side, g.id, GEARS.length, g.label, g.style.name(), g.driveCap, g.intensity * 100, sec));
        schedule(level, sec);
    }

    private static void advanceGearOrRecover(ServerLevel level, boolean sideA) {
        Acc[] arr = sideA ? gearAccA : gearAccB;
        Gear g = GEARS[gearIndex];
        ScoreCard card = scoreOf(arr[gearIndex], ships);
        notify(level, String.format(Locale.ROOT,
                "§7[档%d·%s] TPS均值%.1f min%.0f 岛峰%.0fms 驱动%d %s",
                g.id, g.label, card.avgTps, card.minTps, card.peakIslandMs, lastDriven,
                sideA ? "A" : "B"));
        gearIndex++;
        if (gearIndex >= GEARS.length) {
            startRecover(level, sideA);
        } else {
            // 短缓冲再进下一档
            phase = sideA ? Phase.WARM_A : Phase.WARM_B;
            statusLine = String.format("%s→档%d…", sideA ? "A" : "B", GEARS[gearIndex].id);
            schedule(level, 3);
        }
    }

    private static void startRecover(ServerLevel level, boolean sideA) {
        if (sideA) {
            recoverA.reset();
            recoverA.recoverStartGt = level.getGameTime();
        } else {
            recoverB.reset();
            recoverB.recoverStartGt = level.getGameTime();
            // 回升期继续锁软调档，直到结束再清
            VSPhysicsSoftTuner.setLoadFloor(PhysicsLoad.CRITICAL);
            int n = ShipQosManager.forceCalmHottestIsland(level, 8);
            n += ShipQosManager.forceCalmByLife(level, true);
            notify(level, "§a[跑分] §fB究极档结束，收尾" + n + "后测回升曲线");
        }
        if (sideA) {
            notify(level, "§e[跑分] §fA究极档结束，停驱动测回升曲线（无优化）");
        }
        phase = sideA ? Phase.RECOVER_A : Phase.RECOVER_B;
        statusLine = (sideA ? "A" : "B") + "回升…";
        schedule(level, RECOVER_SECONDS);
    }

    private static void finishSolo(ServerLevel level) {
        ScoreCard stress = scoreOf(stressA, ships);
        ScoreCard rec = scoreOf(recoverA, ships);
        restore();
        phase = Phase.DONE;
        ShipQosManager.unfreezeAll(level);
        lastScore = stress.score;
        lastResult = buildGearSummary(false) + String.format(Locale.ROOT,
                " | 回升TPS%.1f 岛峰%.0f ≥45:%s ≥55:%s | %s",
                rec.avgTps, rec.peakIslandMs, fmtSec(rec.secTo45), fmtSec(rec.secTo55), PROTOCOL);
        lastVerdict = "单段完成";
        statusLine = "完成 solo";
        Cert c = buildCert("SOLO", stress, null, rec, null, lastResult, stress.valid);
        if (lastCert != null && "SOLO".equals(lastCert.mode)) pairSlot = lastCert;
        else if (pairSlot == null) pairSlot = c;
        lastCert = c;
        saveCert(c);
        notify(level, "§a[跑分] §f" + lastResult);
        LOGGER.info("[RadarAddon][PhysScore] solo {}", lastResult);
    }

    private static void finishAb(ServerLevel level) {
        ScoreCard sA = scoreOf(stressA, ships);
        ScoreCard sB = scoreOf(stressB, ships);
        ScoreCard rA = scoreOf(recoverA, ships);
        ScoreCard rB = scoreOf(recoverB, ships);
        restore();
        phase = Phase.DONE;
        ShipQosManager.unfreezeAll(level);

        double dRecTps = rB.avgTps - rA.avgTps;
        double dRecIsle = rA.peakIslandMs - rB.peakIslandMs;
        double dStressTps = sB.avgTps - sA.avgTps;
        double dStressIsle = sA.peakIslandMs - sB.peakIslandMs;
        int dScore = sB.score - sA.score;
        String verdict = compareVerdict(dRecTps, dRecIsle, dStressTps, dStressIsle, dScore, sA.valid,
                rA.secTo45, rB.secTo45, rA.secTo55, rB.secTo55);
        lastVerdict = verdict;
        lastScore = sB.score;

        String gears = buildGearSummary(true);
        lastResult = String.format(Locale.ROOT,
                "%s | 回升TPS %.1f→%.1f (Δ%+.1f) 岛峰%.0f→%.0f | 回升≥45 %s→%s ≥55 %s→%s | 全程硬压均TPS %.1f→%.1f | MSPT峰值 %.0f→%.0f | 同岛船峰值 %d→%d | %s | 船%d | %s",
                verdict, rA.avgTps, rB.avgTps, dRecTps, rA.peakIslandMs, rB.peakIslandMs,
                fmtSec(rA.secTo45), fmtSec(rB.secTo45), fmtSec(rA.secTo55), fmtSec(rB.secTo55),
                sA.avgTps, sB.avgTps, sA.peakMspt, sB.peakMspt,
                sA.peakIslandShips, sB.peakIslandShips, gears, ships, PROTOCOL);
        statusLine = "完成 " + verdict;

        Cert c = buildCert("AB", sA, sB, rA, rB, lastResult, sA.valid);
        c.deltaTps = dRecTps;
        c.deltaIslandPeakMs = dRecIsle;
        c.deltaStressTps = dStressTps;
        c.deltaStressIslandMs = dStressIsle;
        c.deltaScore = dScore;
        c.verdict = verdict;
        lastCert = c;
        saveCert(c);
        if (sB.valid && sB.score > bestScore) {
            bestScore = sB.score;
            bestDetail = lastResult;
            saveBest();
        }
        notify(level, "§a[跑分·证明] §f" + lastResult);
        notify(level, "§7→ config/radaraddon/phys_score_cert.json");
        LOGGER.info("[RadarAddon][PhysScore] AB {}", lastResult);
    }

    private static String buildGearSummary(boolean ab) {
        StringBuilder sb = new StringBuilder("分档");
        for (int i = 0; i < GEARS.length; i++) {
            ScoreCard a = scoreOf(gearAccA[i], ships);
            sb.append(String.format(Locale.ROOT, " %d)%.0f", GEARS[i].id, a.avgTps));
            if (ab) {
                ScoreCard b = scoreOf(gearAccB[i], ships);
                sb.append(String.format(Locale.ROOT, "→%.0f", b.avgTps));
            }
        }
        return sb.toString();
    }

    private static Cert buildCert(String mode, ScoreCard sA, ScoreCard sB, ScoreCard rA, ScoreCard rB,
                                  String summary, boolean valid) {
        Cert c = new Cert();
        c.protocol = PROTOCOL;
        c.mode = mode;
        c.time = Instant.now().toString();
        c.ships = ships;
        c.recoverSeconds = RECOVER_SECONDS;
        c.driven = lastDriven;
        c.a = sA.toLeg("A_or_solo_stress");
        c.aRecover = rA == null ? null : rA.toLeg("A_or_solo_recover");
        c.b = sB == null ? null : sB.toLeg("B_stress");
        c.bRecover = rB == null ? null : rB.toLeg("B_recover");
        if (rA != null) {
            c.aSecTo45 = rA.secTo45;
            c.aSecTo55 = rA.secTo55;
        }
        if (rB != null) {
            c.bSecTo45 = rB.secTo45;
            c.bSecTo55 = rB.secTo55;
        }
        c.gears = new ArrayList<>();
        for (int i = 0; i < GEARS.length; i++) {
            GearSnap gs = new GearSnap();
            gs.id = GEARS[i].id;
            gs.label = GEARS[i].label;
            gs.driveCap = GEARS[i].driveCap;
            gs.a = scoreOf(gearAccA[i], ships).toLeg("A_g" + GEARS[i].id);
            if (abMode || "AB".equals(mode)) {
                gs.b = scoreOf(gearAccB[i], ships).toLeg("B_g" + GEARS[i].id);
            }
            c.gears.add(gs);
        }
        c.summaryLine = summary;
        c.valid = valid;
        return c;
    }

    private static String compareVerdict(double dRecTps, double dRecIsle,
                                        double dStressTps, double dStressIsle, int dScore,
                                        boolean aValid,
                                        int a45, int b45, int a55, int b55) {
        if (!aValid) return "A段压测无效 — 结论不可用";
        int hits = 0;
        if (dRecTps >= 5) hits += 2;
        else if (dRecTps >= 2) hits++;
        if (dRecIsle >= 100) hits += 2;
        else if (dRecIsle >= 40) hits++;
        if (dStressTps >= 3) hits++;
        if (dStressIsle >= 80) hits++;
        if (dScore >= 300) hits++;
        double midBoost = 0;
        for (int i = 0; i < Math.min(3, GEARS.length); i++) {
            midBoost += scoreOf(gearAccB[i], ships).avgTps - scoreOf(gearAccA[i], ships).avgTps;
        }
        if (midBoost / 3.0 >= 4) hits++;
        // 回升曲线：更快摸到 45/55
        if (b45 >= 0 && (a45 < 0 || b45 + 2 < a45)) hits++;
        if (b55 >= 0 && (a55 < 0 || b55 + 3 < a55)) hits++;
        if (hits >= 3 || dRecTps >= 10) return "本模组优化有效";
        if (hits >= 2 || dRecTps >= 3) return "本模组优化有改善";
        if (hits == 1 || dRecTps >= 1) return "本模组优化有改善（弱）";
        if (Math.abs(dRecTps) < 1.5) return "接近持平";
        return "未见本模组优势";
    }

    private static void sampleInto(ServerLevel level, Acc acc) {
        double tps = -1;
        try {
            var server = level.getServer();
            if (server != null) tps = VS2ReflectionHelper.computePhysTps(server);
        } catch (Throwable ignored) {}
        if (tps < 0) tps = PhysicsLoadGovernor.lastPhysTps();
        if (tps >= 0) {
            acc.sumTps += tps;
            acc.nTps++;
            acc.minTps = Math.min(acc.minTps, tps);
            acc.maxTps = Math.max(acc.maxTps, tps);
            if (acc.tpsSamples.size() < 2400) acc.tpsSamples.add(tps);
        }
        try {
            var server = level.getServer();
            if (server != null) {
                float mspt = server.getAverageTickTime();
                if (Float.isFinite(mspt) && mspt >= 0) {
                    acc.sumMspt += mspt;
                    acc.nMspt++;
                    if (mspt > acc.peakMspt) acc.peakMspt = mspt;
                }
            }
        } catch (Throwable ignored) {}
        try {
            var snap = PhysicsIslandTelemetry.peek();
            if (snap != null) {
                double ms = snap.islandStepNsMax() / 1.0e6;
                if (ms > 0) {
                    acc.sumIsland += ms;
                    acc.nIsland++;
                    if (ms > acc.peakIslandMs) acc.peakIslandMs = ms;
                }
                int bodies = snap.islandBodyCountMax();
                if (bodies > acc.peakIslandBodies) acc.peakIslandBodies = bodies;
            }
            int islandShips = PhysicsIslandTelemetry.hottestIslandShipIds().size();
            if (islandShips > acc.peakIslandShips) acc.peakIslandShips = islandShips;
        } catch (Throwable ignored) {}
    }

    private static ScoreCard scoreOf(Acc acc, int shipCount) {
        ScoreCard c = new ScoreCard();
        if (acc == null || acc.nTps < 5) {
            c.valid = false;
            c.grade = "E";
            c.nTps = acc == null ? 0 : acc.nTps;
            c.peakIslandMs = acc == null ? 0 : acc.peakIslandMs;
            c.secTo45 = acc == null ? -1 : acc.secTo45;
            c.secTo55 = acc == null ? -1 : acc.secTo55;
            if (acc != null) {
                c.avgMspt = acc.nMspt > 0 ? acc.sumMspt / acc.nMspt : 0;
                c.peakMspt = acc.peakMspt;
                c.peakIslandShips = acc.peakIslandShips;
                c.peakIslandBodies = acc.peakIslandBodies;
                fillTpsPercentiles(acc, c);
            }
            return c;
        }
        c.avgTps = acc.sumTps / acc.nTps;
        c.minTps = acc.minTps >= 999 ? 0 : acc.minTps;
        c.maxTps = acc.maxTps;
        c.peakIslandMs = acc.peakIslandMs;
        c.avgIslandMs = acc.nIsland > 0 ? acc.sumIsland / acc.nIsland : 0;
        c.nTps = acc.nTps;
        c.secTo45 = acc.secTo45;
        c.secTo55 = acc.secTo55;
        c.avgMspt = acc.nMspt > 0 ? acc.sumMspt / acc.nMspt : 0;
        c.peakMspt = acc.peakMspt;
        c.peakIslandShips = acc.peakIslandShips;
        c.peakIslandBodies = acc.peakIslandBodies;
        fillTpsPercentiles(acc, c);
        double isl = Math.max(c.avgIslandMs, c.peakIslandMs);
        boolean weak = c.peakIslandMs < 1.0 && c.minTps >= 55;
        c.valid = !weak;
        double tpsRatio = clamp(c.avgTps / 60.0, 0, 1.05);
        double minRatio = clamp(c.minTps / 60.0, 0, 1);
        double stability = c.avgTps > 1 ? clamp(c.minTps / c.avgTps, 0, 1) : 0;
        double islandScore = clamp(1.0 - isl / 20.0, 0, 1);
        double shipBonus = 1.0 + 0.09 * (Math.log(1 + Math.max(0, shipCount)) / Math.log(2));
        double core = 0.45 * tpsRatio + 0.25 * minRatio + 0.15 * stability + 0.15 * islandScore;
        int score = (int) Math.round(clamp(10000.0 * core * shipBonus, 0, 12000));
        if (weak) score = Math.min(score, 5000);
        c.score = score;
        c.grade = gradeOf(score);
        return c;
    }

    private static void fillTpsPercentiles(Acc acc, ScoreCard c) {
        if (acc.tpsSamples.isEmpty()) return;
        double[] arr = new double[acc.tpsSamples.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = acc.tpsSamples.get(i);
        java.util.Arrays.sort(arr);
        c.p50Tps = percentile(arr, 0.50);
        c.p95Tps = percentile(arr, 0.95);
    }

    private static double percentile(double[] sortedAsc, double p) {
        if (sortedAsc.length == 0) return 0;
        if (sortedAsc.length == 1) return sortedAsc[0];
        double idx = p * (sortedAsc.length - 1);
        int lo = (int) Math.floor(idx);
        int hi = (int) Math.ceil(idx);
        if (lo == hi) return sortedAsc[lo];
        double f = idx - lo;
        return sortedAsc[lo] * (1 - f) + sortedAsc[hi] * f;
    }

    private static String gradeOf(int score) {
        if (score >= 9000) return "S";
        if (score >= 7500) return "A";
        if (score >= 6000) return "B";
        if (score >= 4500) return "C";
        if (score >= 3000) return "D";
        return "E";
    }

    private static void updateProgress(long gt) {
        double sec = Math.max(0, phaseUntilGt - gt) / 20.0;
        String tag = switch (phase) {
            case WARM_A -> "A预热";
            case GEAR_A -> gearIndex < GEARS.length
                    ? "A档" + GEARS[gearIndex].id + "·" + GEARS[gearIndex].label : "A";
            case RECOVER_A -> "A回升";
            case COOL -> "冷却";
            case WARM_B -> "B预热";
            case GEAR_B -> gearIndex < GEARS.length
                    ? "B档" + GEARS[gearIndex].id + "·" + GEARS[gearIndex].label : "B";
            case RECOVER_B -> "B回升";
            default -> phase.name();
        };
        Acc cur = null;
        if (phase == Phase.GEAR_A && gearIndex < GEARS.length) cur = gearAccA[gearIndex];
        if (phase == Phase.GEAR_B && gearIndex < GEARS.length) cur = gearAccB[gearIndex];
        if (phase == Phase.RECOVER_A) cur = recoverA;
        if (phase == Phase.RECOVER_B) cur = recoverB;
        if (cur != null && cur.nTps > 0) {
            statusLine = String.format(Locale.ROOT, "%s %.0fs TPS%.1f 岛峰%.0f 驱动%d",
                    tag, sec, cur.sumTps / cur.nTps, cur.peakIslandMs, lastDriven);
        } else {
            statusLine = String.format(Locale.ROOT, "%s %.0fs 驱动%d", tag, sec, lastDriven);
        }
    }

    private static void restore() {
        PhysicsLoadGovernor.setExtremeMode(savedExtreme);
        VSPhysicsSoftTuner.setLoadFloor(PhysicsLoad.OK);
        VSPhysicsSoftTuner.setEnabledTransient(savedSoft);
        ShipQosManager.setAutoSleepTransient(savedAutoSleep);
        settingsSaved = false;
        optsAllowed = false;
        activeRoster.clear();
    }

    private static String fmtSec(int sec) {
        return sec < 0 ? "未达" : (sec + "s");
    }

    private static void sampleRecover(ServerLevel level, Acc acc) {
        sampleInto(level, acc);
        if (acc.recoverStartGt <= 0) acc.recoverStartGt = level.getGameTime();
        double now = -1;
        try {
            var server = level.getServer();
            if (server != null) now = VS2ReflectionHelper.computePhysTps(server);
        } catch (Throwable ignored) {}
        if (now < 0) now = PhysicsLoadGovernor.lastPhysTps();
        if (now < 0) return;
        int elapsed = (int) ((level.getGameTime() - acc.recoverStartGt) / 20L);
        if (acc.secTo45 < 0 && now >= 45) acc.secTo45 = elapsed;
        if (acc.secTo55 < 0 && now >= 55) acc.secTo55 = elapsed;
    }

    private static void schedule(ServerLevel level, int seconds) {
        phaseUntilGt = level.getGameTime() + seconds * 20L;
    }

    private static void notify(ServerLevel level, String msg) {
        if (notifier == null || level.getServer() == null) return;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(notifier);
        if (p != null) p.displayClientMessage(Component.literal(msg), false);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String formatPairDiff(Cert a, Cert b) {
        if (a.aRecover == null || b.aRecover == null) return "对照缺回升数据";
        double dTps = b.aRecover.avgTps - a.aRecover.avgTps;
        double dIsle = a.aRecover.peakIslandMs - b.aRecover.peakIslandMs;
        String v = compareVerdict(dTps, dIsle, 0, 0, 0, a.valid, -1, -1, -1, -1);
        return String.format(Locale.ROOT,
                "SOLO对照 %s | 回升TPS %.1f→%.1f (Δ%+.1f) | %s",
                v, a.aRecover.avgTps, b.aRecover.avgTps, dTps, PROTOCOL);
    }

    private static void loadBest() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_score.json");
            if (!Files.isRegularFile(path)) return;
            try (Reader r = Files.newBufferedReader(path)) {
                Persist p = GSON.fromJson(r, Persist.class);
                if (p != null) {
                    bestScore = p.bestScore;
                    bestDetail = p.bestDetail == null ? "" : p.bestDetail;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void saveBest() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_score.json");
            Files.createDirectories(path.getParent());
            Persist p = new Persist();
            p.bestScore = bestScore;
            p.bestDetail = bestDetail;
            try (Writer w = Files.newBufferedWriter(path)) {
                GSON.toJson(p, w);
            }
        } catch (Throwable t) {
            LOGGER.warn("[RadarAddon][PhysScore] 保存纪录失败: {}", t.toString());
        }
    }

    private static void saveCert(Cert c) {
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("radaraddon");
            Files.createDirectories(dir);
            try (Writer w = Files.newBufferedWriter(dir.resolve("phys_score_cert.json"))) {
                GSON.toJson(c, w);
            }
            try (Writer w = Files.newBufferedWriter(dir.resolve("phys_score_history.jsonl"),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND)) {
                w.write(GSON.toJson(c));
                w.write("\n");
            }
        } catch (Throwable t) {
            LOGGER.warn("[RadarAddon][PhysScore] 保存证明失败: {}", t.toString());
        }
    }

    private record Gear(int id, String label, int driveCap, double intensity, int seconds, DriveStyle style) {}
    private record ShipDist(Object ship, long id, Vec3 pos, double nearest) {}

    private static final class Acc {
        double sumTps, minTps = 999, maxTps, sumIsland, peakIslandMs;
        int nTps, nIsland;
        long recoverStartGt;
        int secTo45 = -1;
        int secTo55 = -1;
        double sumMspt, peakMspt;
        int nMspt;
        int peakIslandShips;
        int peakIslandBodies;
        final java.util.ArrayList<Double> tpsSamples = new java.util.ArrayList<>();

        void reset() {
            sumTps = 0;
            minTps = 999;
            maxTps = 0;
            nTps = 0;
            sumIsland = 0;
            nIsland = 0;
            peakIslandMs = 0;
            recoverStartGt = 0;
            secTo45 = -1;
            secTo55 = -1;
            sumMspt = 0;
            peakMspt = 0;
            nMspt = 0;
            peakIslandShips = 0;
            peakIslandBodies = 0;
            tpsSamples.clear();
        }
    }

    private static final class ScoreCard {
        boolean valid;
        int score;
        String grade = "E";
        double avgTps, minTps, maxTps, peakIslandMs, avgIslandMs;
        int nTps;
        int secTo45 = -1;
        int secTo55 = -1;
        double avgMspt, peakMspt;
        double p50Tps, p95Tps;
        int peakIslandShips, peakIslandBodies;

        CertLeg toLeg(String name) {
            CertLeg L = new CertLeg();
            L.name = name;
            L.valid = valid;
            L.score = score;
            L.grade = grade;
            L.avgTps = avgTps;
            L.minTps = minTps;
            L.maxTps = maxTps;
            L.peakIslandMs = peakIslandMs;
            L.avgIslandMs = avgIslandMs;
            L.samples = nTps;
            L.secTo45 = secTo45;
            L.secTo55 = secTo55;
            L.avgMspt = avgMspt;
            L.peakMspt = peakMspt;
            L.p50Tps = p50Tps;
            L.p95Tps = p95Tps;
            L.peakIslandShips = peakIslandShips;
            L.peakIslandBodies = peakIslandBodies;
            return L;
        }
    }

    public static final class Cert {
        String protocol, mode, time, verdict, summaryLine;
        int ships, recoverSeconds, driven, deltaScore;
        int aSecTo45 = -1, aSecTo55 = -1, bSecTo45 = -1, bSecTo55 = -1;
        double deltaTps, deltaIslandPeakMs, deltaStressTps, deltaStressIslandMs;
        boolean valid;
        CertLeg a, aRecover, b, bRecover;
        List<GearSnap> gears;
    }

    public static final class GearSnap {
        int id, driveCap;
        String label;
        CertLeg a, b;
    }

    public static final class CertLeg {
        String name, grade;
        boolean valid;
        int score, samples;
        int secTo45 = -1, secTo55 = -1;
        double avgTps, minTps, maxTps, peakIslandMs, avgIslandMs;
        double avgMspt, peakMspt, p50Tps, p95Tps;
        int peakIslandShips, peakIslandBodies;
    }

    @SuppressWarnings("unused")
    private static final class Persist {
        int bestScore;
        String bestDetail = "";
    }
}
