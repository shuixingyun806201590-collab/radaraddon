package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipLostEvent;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BenchRunner {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final double OPERATOR_RANGE = 512.0;
    private static BenchRunner current;

    private final BenchScenario scene;
    private final MinecraftServer server;
    private ServerLevel level;
    private BenchWriter writer;
    private BenchPhase phase = BenchPhase.IDLE;
    private int round;
    private long seed;
    private List<BenchCraftPose> poses = List.of();
    private int spawnAt;
    private final List<BenchPendingSpawn> pending = new ArrayList<>();
    private final List<Long> liveIds = new ArrayList<>();
    private final List<String> liveTeams = new ArrayList<>();
    private BenchTally tally = new BenchTally();
    private BenchMspt mspt = new BenchMspt();
    private long startGameTime;
    private int phaseTicks;
    private int bluePiloted;
    private int redPiloted;
    private int abortStreak;
    private String lastLine = "idle";
    private final List<String[]> finishedRows = new ArrayList<>();
    private boolean stopping;
    // W3：舰船目标队（无舰船场景为 null，此时不写 -w3.csv、不 arm 射击计数）
    private final String w3Team;
    private BenchWriter w3Writer;
    private BenchRadiatingWindow radWindow = new BenchRadiatingWindow();
    private final Set<String> radiatingSeen = new HashSet<>();
    private final List<String[]> finishedW3Stats = new ArrayList<>();
    // PL-008 A0：空战测量（每个场景都写 -acm.csv）
    private BenchAcmTally acm = new BenchAcmTally();
    private BenchWriter acmWriter;
    private final List<String[]> finishedAcmStats = new ArrayList<>();
    private int acmUnmatched;
    // ACM 训练：外部驱动（null = 普通 run/probe/duel，行为同前）、本局计划、本会话登记过参数行的船号
    private BenchRoundDriver driver;
    private BenchRoundPlan plan;
    private final Set<Long> assignedIds = new HashSet<>();

    private BenchRunner(MinecraftServer server, BenchScenario scene) {
        this.server = server;
        this.scene = scene;
        this.w3Team = scene.targetTeam();
    }

    public static synchronized String start(MinecraftServer server, ServerPlayer operator, BenchScenario scene) {
        return start(server, operator, scene, null);
    }

    /**
     * ACM 训练用：同 {@link #start}，但每局的种子、每队参数行与 ACM 开关由 driver 给（{@link BenchRoundDriver}），
     * driver 返回 null 时会话结束。返回值以 "started " 开头表示已开跑，否则是拒绝原因。
     */
    public static synchronized String startDriven(MinecraftServer server, ServerPlayer operator, BenchScenario scene,
                                                  BenchRoundDriver driver) {
        if (driver == null) return "missing driver";
        return start(server, operator, scene, driver);
    }

    private static String start(MinecraftServer server, ServerPlayer operator, BenchScenario scene,
                                BenchRoundDriver driver) {
        if (current != null) return "already running";
        if (server == null || scene == null) return "missing scene";
        if (scene.unitsUnset()) return "units unset; fill radaraddon/bench scenario units";
        if (scene.shipsUnset()) return "ships unset; fill radaraddon/bench scenario ships (see /radar_bench ships)";
        if (!BenchTaovSpawner.taovLoaded()) return "taov_core not loaded";
        if (ArenaTeamRegistry.isActive()) return "arena match active";
        ResourceLocation rl = ResourceLocation.tryParse(scene.dimension());
        if (rl == null) return "bad dimension " + scene.dimension();
        ServerLevel sl = server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
        if (sl == null) return "dimension not loaded " + scene.dimension();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "not live level";
        String near = operatorNear(sl, operator, scene);
        if (near != null) return near;
        if (leftoverShips(sl, scene.dimension())) return "leftover ships in " + scene.dimension();
        for (BenchUnitSpec spec : scene.blue().units()) {
            String why = BenchTaovSpawner.refuseReason(spec.unit());
            if (why != null) return why;
        }
        for (BenchUnitSpec spec : scene.red().units()) {
            String why = BenchTaovSpawner.refuseReason(spec.unit());
            if (why != null) return why;
        }
        for (BenchShipSpec spec : scene.blue().ships()) {
            String why = BenchTaovSpawner.shipRefuseReason(spec.key());
            if (why != null) return why;
        }
        for (BenchShipSpec spec : scene.red().ships()) {
            String why = BenchTaovSpawner.shipRefuseReason(spec.key());
            if (why != null) return why;
        }
        BenchRunner r = new BenchRunner(server, scene);
        r.level = sl;
        Path world = server.getWorldPath(LevelResource.ROOT);
        String stamp = LocalDateTime.now().format(STAMP);
        Path dir = world.resolve("radaraddon").resolve("bench");
        Path csv = dir.resolve(scene.id() + "-" + stamp + ".csv");
        Path summary = dir.resolve(scene.id() + "-" + stamp + "_SUMMARY.txt");
        r.writer = new BenchWriter(csv, summary);
        Path w3csv = null;
        if (r.w3Team != null) {
            w3csv = dir.resolve(scene.id() + "-" + stamp + "-w3.csv");
            r.w3Writer = new BenchWriter(w3csv, null, BenchW3Csv.HEADER);
        }
        Path acmCsv = dir.resolve(scene.id() + "-" + stamp + "-acm.csv");
        r.acmWriter = new BenchWriter(acmCsv, null, BenchAcmCsv.HEADER);
        r.round = 0;
        r.driver = driver;
        current = r;
        r.beginRound();
        return "started " + scene.id() + " csv=" + csv.getFileName()
                + (w3csv == null ? "" : " w3=" + w3csv.getFileName())
                + " acm=" + acmCsv.getFileName();
    }

    public static synchronized void stop(String reason) {
        if (current == null) return;
        current.requestStop(reason);
    }

    public static synchronized String status() {
        if (current == null) return "idle";
        return current.describe();
    }

    public static synchronized boolean running() {
        return current != null;
    }

    public static synchronized void tick(ServerLevel sl) {
        BenchRunner r = current;
        if (r == null || sl != r.level) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        r.tickInner();
    }

    public static synchronized void onDamage(ShipDamageEvent e) {
        BenchRunner r = current;
        if (r == null || r.tally == null || e == null) return;
        if (r.level != e.level) return;
        String kind = e.kind == null ? "" : e.kind.name();
        r.tally.noteDamage(e.targetShipId, e.attackerShipId, kind, e.amount);
        if (r.acm != null) {
            r.acm.noteDamage(e.targetShipId, e.attackerShipId, e.sourceEntityType, kind, e.amount);
            if ("SINK".equals(kind)) r.acm.noteLost(e.targetShipId, e.attackerShipId, "SUNK");
        }
        if (e.kind != null && "SINK".equals(e.kind.name())) {
            r.tally.noteLost(e.targetShipId, e.attackerShipId, "SUNK");
        }
    }

    public static synchronized void onLost(ShipLostEvent e) {
        BenchRunner r = current;
        if (r == null || r.tally == null || e == null) return;
        if (r.level != e.level) return;
        String reason = e.reason == null ? "" : e.reason.name();
        r.tally.noteLost(e.targetShipId, e.attackerShipId, reason);
        if (r.acm != null) r.acm.noteLost(e.targetShipId, e.attackerShipId, reason);
    }

    public static synchronized void onServerStop() {
        if (current != null) current.finishSession("server stop");
    }

    private void beginRound() {
        round++;
        plan = null;
        if (driver != null) {
            // 训练会话：真实竞技场比赛开打就不再起新局（start 已拒绝过一次，这里防中途开赛）。
            if (ArenaTeamRegistry.isActive()) {
                finishSession("arena match active");
                return;
            }
            BenchRoundPlan next;
            try {
                next = driver.nextRound(round);
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.warn("[bench] driver nextRound {}", e.toString());
                next = null;
            }
            if (next == null) {
                finishSession("complete");
                return;
            }
            plan = next;
            seed = next.seed();
        } else {
            if (round > scene.rounds()) {
                finishSession("complete");
                return;
            }
            seed = scene.seedBase() + (round - 1);
        }
        poses = BenchSpawnPlan.plan(scene, seed);
        spawnAt = 0;
        pending.clear();
        liveIds.clear();
        liveTeams.clear();
        tally = new BenchTally();
        mspt = new BenchMspt();
        radWindow = new BenchRadiatingWindow();
        radiatingSeen.clear();
        if (w3Team != null) BenchShotCounter.clear();
        acm = new BenchAcmTally();
        BenchAcmGate.clear();
        phaseTicks = 0;
        bluePiloted = 0;
        redPiloted = 0;
        startGameTime = level.getGameTime();
        phase = BenchPhase.SPAWN;
        lastLine = "round " + round + " SPAWN seed=" + seed;
    }

    private void tickInner() {
        try {
            switch (phase) {
                case SPAWN -> tickSpawn();
                case SETTLE -> tickSettle();
                case FIGHT -> tickFight();
                case CLEANUP -> tickCleanup();
                default -> {}
            }
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[bench] tick {}", e.toString());
            abortRound(BenchEndReason.ABORT);
        }
    }

    private void tickSpawn() {
        drainPending();
        if (!pending.isEmpty()) return;
        if (spawnAt >= poses.size()) {
            phase = BenchPhase.SETTLE;
            phaseTicks = 0;
            lastLine = "round " + round + " SETTLE";
            return;
        }
        int budget = Math.max(1, scene.spawnPerTick());
        while (budget-- > 0 && spawnAt < poses.size()) {
            BenchCraftPose pose = poses.get(spawnAt++);
            int iff = "red".equals(pose.team()) ? scene.red().iff() : scene.blue().iff();
            long id = pose.ship()
                    ? BenchTaovSpawner.spawnShip(level, pose, iff)
                    : BenchTaovSpawner.spawnAircraft(level, pose, iff);
            if (id <= 0L) {
                abortRound(BenchEndReason.ABORT_SPAWN);
                return;
            }
            pending.add(new BenchPendingSpawn(id, level.getGameTime() + 100L));
            liveIds.add(id);
            liveTeams.add(pose.team());
            tally.bind(id, pose.team());
            acm.bind(id, pose.team());
            assignPlan(id, pose.team());
        }
    }

    private void drainPending() {
        long gt = level.getGameTime();
        pending.removeIf(p -> VS2ReflectionHelper.getShipById(level, p.shipId()) != null);
        for (BenchPendingSpawn p : pending) {
            if (gt > p.deadlineTick()) {
                abortRound(BenchEndReason.ABORT_SPAWN);
                return;
            }
        }
    }

    private void tickSettle() {
        phaseTicks++;
        boolean settleEnd = phaseTicks >= scene.settleTicks();
        if (settleEnd || BenchRadiatingWindow.due(phaseTicks)) noteSettleRadiating();
        if (!settleEnd) return;
        for (int i = 0; i < liveIds.size(); i++) {
            long id = liveIds.get(i);
            String team = liveTeams.get(i);
            boolean stay = "red".equals(team) ? scene.red().stayStatic() : scene.blue().stayStatic();
            if (!stay) TaovAiBridge.setShipStatic(id, false);
            if (BvrAirGhost.isPiloted(id)) {
                if ("red".equals(team)) redPiloted++;
                else bluePiloted++;
            }
        }
        int needBlue = 0;
        int needRed = 0;
        for (String t : liveTeams) {
            if ("red".equals(t)) needRed++;
            else needBlue++;
        }
        // W3：requirePiloted=false 的队（舰船目标）不要求 BvrAirGhost.isPiloted；默认 true 即 EW-11 原行为。
        if (!scene.blue().requirePiloted()) needBlue = 0;
        if (!scene.red().requirePiloted()) needRed = 0;
        if (bluePiloted < needBlue || redPiloted < needRed) {
            abortRound(BenchEndReason.ABORT_NOT_PILOTED);
            return;
        }
        if ((scene.blue().requireRadiating() && !radiatingSeen.contains(scene.blue().team()))
                || (scene.red().requireRadiating() && !radiatingSeen.contains(scene.red().team()))) {
            abortRound(BenchEndReason.ABORT_NO_RADAR);
            return;
        }
        tally.setFightTick(0);
        tally.setFighting(true);
        if (w3Team != null) BenchShotCounter.arm(liveIds);
        acm.setFightTick(0);
        acm.setFighting(true);
        BenchAcmGate.arm(liveIds);
        phase = BenchPhase.FIGHT;
        phaseTicks = 0;
        startGameTime = level.getGameTime();
        lastLine = "round " + round + " FIGHT";
    }

    private void tickFight() {
        phaseTicks++;
        tally.setFightTick(phaseTicks);
        acm.setFightTick(phaseTicks);
        drainAcmLaunches();
        if ((phaseTicks % BenchAcmTally.SAMPLE_TICKS) == 0) sampleAcm(true);
        if (w3Team != null && BenchRadiatingWindow.due(phaseTicks)) {
            radWindow.sample(countRadiating(w3Team));
        }
        if ((phaseTicks % 100) == 0) copyMspt();
        if ((phaseTicks % 20) == 0) {
            int blue = 0;
            int red = 0;
            for (int i = 0; i < liveIds.size(); i++) {
                if (VS2ReflectionHelper.getShipById(level, liveIds.get(i)) == null) continue;
                if ("red".equals(liveTeams.get(i))) red++;
                else blue++;
            }
            if (blue == 0 && red == 0) {
                endFight(BenchEndReason.TIMEOUT);
                return;
            }
            if (blue == 0) {
                endFight(BenchEndReason.RED_WIN);
                return;
            }
            if (red == 0) {
                endFight(BenchEndReason.BLUE_WIN);
                return;
            }
        }
        if (phaseTicks >= scene.fightTicks()) endFight(BenchEndReason.TIMEOUT);
    }

    private void tickCleanup() {
        phaseTicks++;
        if (phaseTicks < 100) return;
        if (stopping) {
            finishSession("stopped");
            return;
        }
        if (abortStreak >= 3) {
            finishSession("abort streak");
            return;
        }
        beginRound();
    }

    private void endFight(BenchEndReason reason) {
        tally.setFighting(false);
        writeRow(reason);
        notifyDriver(reason);
        if (reason.name().startsWith("ABORT")) abortStreak++;
        else abortStreak = 0;
        startCleanup();
    }

    private void abortRound(BenchEndReason reason) {
        tally.setFighting(false);
        writeRow(reason);
        notifyDriver(reason);
        abortStreak++;
        lastLine = "round " + round + " " + reason;
        startCleanup();
    }

    private void startCleanup() {
        for (int i = 0; i < liveIds.size(); i++) {
            long id = liveIds.get(i);
            try {
                IffRegistry.setTransient(level, id, 0);
            } catch (Exception ignored) {}
            try {
                TaovAiBridge.release(id);
            } catch (Exception ignored) {}
        }
        releaseAssigned();
        liveIds.clear();
        liveTeams.clear();
        pending.clear();
        phase = BenchPhase.CLEANUP;
        phaseTicks = 0;
        lastLine = "round " + round + " CLEANUP";
    }

    private void requestStop(String reason) {
        stopping = true;
        if (phase == BenchPhase.FIGHT || phase == BenchPhase.SETTLE || phase == BenchPhase.SPAWN) {
            abortRound(BenchEndReason.ABORT);
        } else {
            finishSession(reason);
        }
    }

    private void writeRow(BenchEndReason reason) {
        BenchShotCounter.disarm();
        BenchAcmGate.disarm();
        int blueAlive = 0;
        int redAlive = 0;
        for (int i = 0; i < liveIds.size(); i++) {
            if (VS2ReflectionHelper.getShipById(level, liveIds.get(i)) == null) continue;
            if ("red".equals(liveTeams.get(i))) redAlive++;
            else blueAlive++;
        }
        BenchCsvRow row = new BenchCsvRow(
                scene.id(), scene.version(), BenchBuild.identity(), round, seed,
                scene.dimension(), startGameTime, phase == BenchPhase.FIGHT || reason == BenchEndReason.TIMEOUT
                        || reason == BenchEndReason.BLUE_WIN || reason == BenchEndReason.RED_WIN ? phaseTicks : 0,
                reason.name(), bluePiloted, redPiloted, blueAlive, redAlive,
                tally.blueKills(), tally.redKills(), tally.blueLosses(), tally.redLosses(),
                tally.unattributedKills(), tally.removedOther(),
                tally.blueDmgMass(), tally.redDmgMass(), tally.blueDmgBlocks(), tally.redDmgBlocks(),
                tally.friendlyDmgMass(), tally.unattributedDmgMass(),
                mspt.p50(), mspt.p95(), mspt.max(), mspt.avg());
        String line = row.toCsv();
        finishedRows.add(line.split(",", -1));
        if (writer != null) writer.enqueue(line);
        writeW3Row(reason);
        writeAcmRow(reason);
        lastLine = "round " + round + " " + reason;
    }

    /** PL-008 A0：-acm.csv 一行（每个场景都写），与主 CSV 用 scenario/round/seed 对齐；ABORT 轮照写但不进汇总。 */
    private void writeAcmRow(BenchEndReason reason) {
        if (acm.fighting()) {
            // 最后一次：取走还没取的发射、看哪些弹已消失，再结算（船此时还没 release）。
            // writeRow 也会从 tickInner 的异常分支进来，这里再抛会冲出 tick，所以记堆栈后照常写行。
            try {
                drainAcmLaunches();
                sampleAcm(false);
            } catch (Exception e) {
                RadarAddonMod.LOGGER.warn("[bench] acm final sample failed", e);
            }
        }
        acm.endRound();
        BenchAcmGate.clear();
        String line = BenchAcmCsv.row(scene.id(), round, seed, acm);
        if (acmWriter != null) acmWriter.enqueue(line);
        if (!reason.name().startsWith("ABORT")) {
            finishedAcmStats.add(BenchAcmCsv.statsCells(acm));
            acmUnmatched += acm.unmatchedAamDamage();
        }
    }

    /** 取走发射钩子收下的弹：进世界那刻 NBT 没有的发射船/目标再读一次；弹已不在或发射船不是本轮基准船就丢。 */
    private void drainAcmLaunches() {
        List<BenchAcmLaunch> got = BenchAcmGate.drain();
        if (got.isEmpty()) return;
        Map<Long, double[]> pos = null;
        for (BenchAcmLaunch l : got) {
            Entity e = BenchAcmHooks.resolve(level, l.missileId());
            if (e == null) continue;
            CompoundTag nbt = e.getPersistentData();
            long launcher = l.launcherShip() != 0L ? l.launcherShip() : nbt.getLong(BenchAcmHooks.NBT_LAUNCH_SHIP);
            long target = nbt.getLong(BenchAcmHooks.NBT_TARGET_SHIP);
            if (target == 0L) target = l.targetShip();
            BenchAcmLaunch full = new BenchAcmLaunch(l.missileId(), launcher, target, l.entityType(), l.x(), l.y(), l.z());
            if (!acm.noteLaunch(full)) continue;
            if (pos == null) pos = livePositions();
            Vec3 mp = e.position();
            acm.sampleMissile(l.missileId(), target, mp.x, mp.y, mp.z, pos.get(target));
        }
    }

    /**
     * 每 SAMPLE_TICKS 拍：交战距离、在飞弹（来袭/消失/目标变化），然后结算排队的损伤与损失。
     * 只按 id 查本轮的船和本轮打出的弹，不扫全表。
     */
    private void sampleAcm(boolean engagement) {
        Map<Long, double[]> pos = livePositions();
        if (engagement) acm.sampleEngagement(pos, BenchAcmTally.SAMPLE_TICKS);
        for (String id : acm.activeMissiles()) {
            Entity e = BenchAcmHooks.resolve(level, id);
            if (e == null) {
                acm.missileGone(id);
                continue;
            }
            long target = e.getPersistentData().getLong(BenchAcmHooks.NBT_TARGET_SHIP);
            long want = target != 0L ? target : acm.targetOf(id);
            Vec3 mp = e.position();
            acm.sampleMissile(id, target, mp.x, mp.y, mp.z, pos.get(want));
        }
        acm.step();
    }

    /** 本轮还在的基准船位置。 */
    private Map<Long, double[]> livePositions() {
        Map<Long, double[]> out = new HashMap<>();
        for (Long id : liveIds) {
            Object ship = VS2ReflectionHelper.getShipById(level, id);
            if (ship == null) continue;
            Vec3 p = VsPhysics.worldPos(ship);
            if (p == null) continue;
            out.put(id, new double[]{p.x, p.y, p.z});
        }
        return out;
    }

    /** W3：-w3.csv 一行，与主 CSV 用 scenario/round/seed 对齐；ABORT 轮照写但不进汇总。 */
    private void writeW3Row(BenchEndReason reason) {
        if (w3Team == null) return;
        int agm = BenchShotCounter.agmGate();
        int bomb = BenchShotCounter.littleBombGate();
        int lostTick = tally.firstLossTick(w3Team);
        int hitTick = tally.firstDamageTick(w3Team);
        String line = BenchW3Csv.row(scene.id(), round, seed, agm, bomb,
                radWindow.radiatingSamples(), radWindow.silentWindows(), lostTick, hitTick);
        if (w3Writer != null) w3Writer.enqueue(line);
        if (!reason.name().startsWith("ABORT")) {
            finishedW3Stats.add(BenchW3Csv.statsCells(agm, bomb,
                    radWindow.radiatingSamples(), radWindow.silentWindows(), lostTick, hitTick));
        }
    }

    /** SETTLE 期间（每 20 拍与最后一拍）记下 requireRadiating 的队是否出现过非 JAMMER 辐射源。 */
    private void noteSettleRadiating() {
        for (BenchSideSpec side : List.of(scene.blue(), scene.red())) {
            if (!side.requireRadiating() || radiatingSeen.contains(side.team())) continue;
            if (countRadiating(side.team()) > 0) radiatingSeen.add(side.team());
        }
    }

    /** 辐射源索引里属于该队本轮船、且不是 JAMMER 的条目数。只在采样拍调用，不每拍扫表。 */
    private int countRadiating(String team) {
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < liveIds.size(); i++) {
            if (team.equals(liveTeams.get(i))) ids.add(liveIds.get(i));
        }
        if (ids.isEmpty()) return 0;
        int n = 0;
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(level).values()) {
            if (e == null) continue;
            String kind = e.kind() == null ? null : e.kind().name();
            if (BenchRadiatingWindow.counts(e.shipId(), kind, ids)) n++;
        }
        return n;
    }

    private void copyMspt() {
        try {
            long[] times = server.tickTimes;
            mspt.addTickTimesNs(times);
        } catch (Exception ignored) {}
    }

    private void finishSession(String why) {
        try {
            Map<String, String> stats = BenchStats.summarize(finishedRows, BenchCsv.COLUMNS);
            StringBuilder sb = new StringBuilder();
            sb.append("scenario=").append(scene.id()).append('\n');
            sb.append("why=").append(why).append('\n');
            sb.append("roundsWritten=").append(finishedRows.size()).append('\n');
            if (writer != null && !writer.lastError().isEmpty()) {
                sb.append("writeError=").append(writer.lastError()).append('\n');
            }
            stats.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .forEach(e -> sb.append(e.getKey()).append('=').append(e.getValue()).append('\n'));
            if (w3Team != null) {
                // W3：SEAD/鱼雷指标追加在汇总末尾（有效轮；两列 tick 的 .n = 发生过的轮数）
                Map<String, String> w3 = BenchStats.summarize(finishedW3Stats, BenchW3Csv.METRICS);
                sb.append("w3.targetTeam=").append(w3Team).append('\n');
                if (w3Writer != null) {
                    sb.append("w3.csv=").append(w3Writer.csv().getFileName()).append('\n');
                    if (!w3Writer.lastError().isEmpty()) {
                        sb.append("w3.writeError=").append(w3Writer.lastError()).append('\n');
                    }
                }
                w3.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(e -> sb.append("w3.").append(e.getKey()).append('=').append(e.getValue()).append('\n'));
            }
            // PL-008 A0：空战指标追加在汇总末尾（有效轮；firstShotTick/meanLaunchRange 的 .n = 发生过的轮数）
            sb.append(BenchAcmCsv.summaryLines(finishedAcmStats,
                    acmWriter == null ? null : acmWriter.csv().getFileName().toString(),
                    acmWriter == null ? "" : acmWriter.lastError(), acmUnmatched));
            if (writer != null) writer.enqueueSummary(sb.toString());
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[bench] summary {}", e.toString());
        }
        if (writer != null) writer.requestStop();
        if (w3Writer != null) w3Writer.requestStop();
        if (acmWriter != null) acmWriter.requestStop();
        if (w3Team != null) BenchShotCounter.clear();
        BenchAcmGate.clear();
        releaseAssigned();
        current = null;
        lastLine = "idle " + why;
        RadarAddonMod.LOGGER.info("[bench] session end {}", why);
        if (driver != null) {
            BenchRoundDriver d = driver;
            driver = null;
            try {
                d.sessionEnded(why);
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.warn("[bench] driver sessionEnded {}", e.toString());
            }
        }
    }

    /** 训练局：按队登记该船的参数行与 ACM 开关（AcmPilot / FighterAirPilot 读 AcmGenomes）。 */
    private void assignPlan(long id, String team) {
        if (plan == null) return;
        boolean red = "red".equals(team);
        AcmGenomes.assign(id, red ? plan.redGenome() : plan.blueGenome(), red ? plan.redAcm() : plan.blueAcm());
        assignedIds.add(id);
    }

    /** 清场 / 会话结束：撤销本会话登记的所有船号（之后这些船回到全局 /radar_acm 设置）。 */
    private void releaseAssigned() {
        for (Long id : assignedIds) AcmGenomes.release(id);
        assignedIds.clear();
    }

    /** 写完一局后把结果交给训练驱动（ABORT 局也交，由驱动决定是否重跑）。 */
    private void notifyDriver(BenchEndReason reason) {
        if (driver == null || plan == null) return;
        boolean fought = phase == BenchPhase.FIGHT || reason == BenchEndReason.TIMEOUT
                || reason == BenchEndReason.BLUE_WIN || reason == BenchEndReason.RED_WIN;
        try {
            driver.roundEnded(plan, reason, tally, acm, fought ? phaseTicks : 0);
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[bench] driver roundEnded {}", e.toString());
        }
    }

    private String describe() {
        String base = String.format(Locale.ROOT, "phase=%s round=%d/%d seed=%d live=%d pending=%d %s",
                phase, round, scene.rounds(), seed, liveIds.size(), pending.size(), lastLine)
                + String.format(Locale.ROOT, " acm[aam=%d/%d inbound=%d/%d]",
                acm.aamLaunched("blue"), acm.aamLaunched("red"), acm.inboundEvents("blue"), acm.inboundEvents("red"));
        if (plan != null) base += " plan=" + plan.label();
        if (w3Team == null) return base;
        return base + String.format(Locale.ROOT, " w3[agmGate=%d littleBombGate=%d radiating=%d silent=%d]",
                BenchShotCounter.agmGate(), BenchShotCounter.littleBombGate(),
                radWindow.radiatingSamples(), radWindow.silentWindows());
    }

    static String operatorNear(ServerLevel sl, ServerPlayer operator, BenchScenario scene) {
        double cx = (scene.blue().ox() + scene.red().ox()) * 0.5;
        double cz = (scene.blue().oz() + scene.red().oz()) * 0.5;
        if (operator != null) {
            if (operator.serverLevel() != sl) return "operator not in " + scene.dimension();
            double dx = operator.getX() - cx;
            double dz = operator.getZ() - cz;
            if (dx * dx + dz * dz > OPERATOR_RANGE * OPERATOR_RANGE) {
                return "operator farther than 512 from scene center";
            }
            return null;
        }
        for (ServerPlayer p : sl.players()) {
            double dx = p.getX() - cx;
            double dz = p.getZ() - cz;
            if (dx * dx + dz * dz <= OPERATOR_RANGE * OPERATOR_RANGE) return null;
        }
        return "no player within 512 of scene center";
    }

    static boolean leftoverShips(ServerLevel sl, String dim) {
        ResourceLocation want = ResourceLocation.tryParse(dim);
        try {
            for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
                if (ship == null) continue;
                try {
                    Object d = ship.getClass().getMethod("getChunkClaimDimension").invoke(ship);
                    String got;
                    if (d instanceof ResourceKey<?> rk) got = rk.location().toString();
                    else if (d instanceof ResourceLocation loc) got = loc.toString();
                    else got = d == null ? "" : d.toString();
                    if (dim.equals(got) || (want != null && want.toString().equals(got))) return true;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return false;
    }

    static BenchScenario probeOf(BenchScenario base) {
        BenchUnitSpec bu = new BenchUnitSpec(base.blue().units().get(0).unit(), 1);
        BenchUnitSpec ru = new BenchUnitSpec(base.red().units().get(0).unit(), 1);
        BenchSideSpec blue = new BenchSideSpec(base.blue().team(), base.blue().iff(),
                base.blue().ox(), base.blue().oy(), base.blue().oz(), base.blue().headingDeg(),
                base.blue().sx(), base.blue().sy(), base.blue().sz(), List.of(bu), false, base.blue().stayStatic());
        BenchSideSpec red = new BenchSideSpec(base.red().team(), base.red().iff(),
                base.red().ox(), base.red().oy(), base.red().oz(), base.red().headingDeg(),
                base.red().sx(), base.red().sy(), base.red().sz(), List.of(ru), false, base.red().stayStatic());
        return new BenchScenario("probe", base.version(), base.dimension(), 1, base.seedBase(),
                base.settleTicks(), 1200, base.spawnPerTick(), base.jitterPos(), base.jitterHeadingDeg(),
                blue, red);
    }
}
