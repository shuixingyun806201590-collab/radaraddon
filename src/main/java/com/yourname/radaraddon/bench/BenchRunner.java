package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.ai.acm.AcmSavedData;
import com.yourname.radaraddon.ai.acm.AcmToggle;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.deadlystrike.DsLoadoutScan;
import com.yourname.radaraddon.deadlystrike.DsNoxesSpar;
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
    /** 先冻船，等 Krunch 体素拷贝队列排空再分批删，避免暂停/换局时 copyVoxel 炸 JVM。 */
    private static final int CLEANUP_FREEZE_TICKS = 80;
    private static final int CLEANUP_PURGE_SPACING = 10;
    private static final int CLEANUP_WAIT_TICKS = 300;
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
    private int blueAssignAt;
    private int redAssignAt;
    private boolean cleanupPurged;
    private int cleanupNext;
    private int cleanupTotal;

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
        if (operator != null) scene = scene.hostedBy(operator);
        ResourceLocation rl = ResourceLocation.tryParse(scene.dimension());
        if (rl == null) return "bad dimension " + scene.dimension();
        ServerLevel sl = server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
        if (sl == null) return "dimension not loaded " + scene.dimension();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "not live level";
        String near = operatorNear(sl, operator, scene);
        if (near != null) return near;
        boolean arenaDim = "radaraddon:arena_sea".equals(scene.dimension());
        if (arenaDim && leftoverShips(sl, scene.dimension())) return "leftover ships in " + scene.dimension();
        if (!arenaDim) {
            double cx = (scene.blue().ox() + scene.red().ox()) * 0.5;
            double cz = (scene.blue().oz() + scene.red().oz()) * 0.5;
            int leftoverAir = BenchTaovSpawner.countAircraftNear(sl, new Vec3(cx, 0.0, cz), 700.0);
            // #region agent log
            try {
                String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-leftover\""
                        + ",\"location\":\"BenchRunner.start\",\"message\":\"leftover air\""
                        + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{\"leftoverAir\":"
                        + leftoverAir + ",\"cx\":" + cx + ",\"cz\":" + cz + "}}\n";
                if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                        java.nio.charset.StandardCharsets.UTF_8,
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            } catch (Throwable ignored) {
            }
            // #endregion
            if (leftoverAir > 0) {
                return leftoverAir + " leftover aircraft within 700m; /radar_bench stop then clear extras";
            }
        }
        // #region agent log
        try {
            String blue = scene.blue().units().isEmpty() ? "" : scene.blue().units().get(0).unit();
            String red = scene.red().units().isEmpty() ? "" : scene.red().units().get(0).unit();
            double cx = (scene.blue().ox() + scene.red().ox()) * 0.5;
            double cz = (scene.blue().oz() + scene.red().oz()) * 0.5;
            double px = operator == null ? Double.NaN : operator.getX();
            double pz = operator == null ? Double.NaN : operator.getZ();
            double dBlue = operator == null ? -1 : Math.hypot(operator.getX() - scene.blue().ox(),
                    operator.getZ() - scene.blue().oz());
            double dRed = operator == null ? -1 : Math.hypot(operator.getX() - scene.red().ox(),
                    operator.getZ() - scene.red().oz());
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"near-180\",\"hypothesisId\":\"H-near-sep\""
                    + ",\"location\":\"BenchRunner.start\",\"message\":\"bench start\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"dim\":\"" + scene.dimension() + "\",\"arenaLeftover\":" + arenaDim
                    + ",\"blue\":\"" + blue + "\",\"red\":\"" + red + "\""
                    + ",\"px\":" + px + ",\"pz\":" + pz
                    + ",\"box\":" + scene.blue().ox() + ",\"boz\":" + scene.blue().oz()
                    + ",\"rox\":" + scene.red().ox() + ",\"roz\":" + scene.red().oz()
                    + ",\"half\":" + Math.hypot(scene.blue().ox() - cx, scene.blue().oz() - cz)
                    + ",\"dBlue\":" + dBlue + ",\"dRed\":" + dRed + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
        for (BenchUnitSpec spec : scene.blue().units()) {
            String why = BenchTaovSpawner.refuseReason(spec.unit());
            if (why != null) {
                // #region agent log
                try {
                    String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-overworld-units\""
                            + ",\"location\":\"BenchRunner.refuse\",\"message\":\"" + why.replace('\"', '\'') + "\""
                            + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{\"unit\":\""
                            + spec.unit() + "\"}}\n";
                    if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                            java.nio.charset.StandardCharsets.UTF_8,
                            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                } catch (Throwable ignored) {
                }
                // #endregion
                return why;
            }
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
        enableWorldAcm(server, sl);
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
                + " acm=" + acmCsv.getFileName()
                + " acmBrain=" + (AcmToggle.enabled(sl) ? "on" : "off");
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

    /** Tally is allocated per round and remains stable until cleanup. */
    public static synchronized Object roundIdentity() {
        return current == null ? null : current.tally;
    }

    public static synchronized Vec3 combatCenter(ServerLevel level, long shipId) {
        BenchRunner r = current;
        if (r == null || r.level != level || r.stopping || r.phase == BenchPhase.CLEANUP
                || r.phase == BenchPhase.IDLE || !r.liveIds.contains(shipId)) return null;
        var blue = r.scene.blue();
        var red = r.scene.red();
        return new Vec3((blue.ox() + red.ox()) * 0.5, (blue.oy() + red.oy()) * 0.5,
                (blue.oz() + red.oz()) * 0.5);
    }

    public static synchronized void tick(ServerLevel sl) {
        BenchRunner r = current;
        if (r == null || sl != r.level) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        r.tickInner();
        if (sl.getGameTime() % 20 == 0 && !r.stopping && r.phase != BenchPhase.CLEANUP) {
            for (long id : r.liveIds) com.yourname.radaraddon.ai.distant.CombatRetention.refresh(sl, id);
        }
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
        BenchScenario roundScene = scene;
        if (plan != null && plan.perSide() >= 1) {
            roundScene = roundScene.withPerSide(plan.perSide());
        }
        if (plan != null && plan.openingGapM() > 0.0) {
            roundScene = roundScene.withOpeningGap(plan.openingGapM());
        }
        blueAssignAt = 0;
        redAssignAt = 0;
        poses = BenchSpawnPlan.plan(roundScene, seed);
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
        BenchAcmGate.holdWeapons(true);
        phaseTicks = 0;
        bluePiloted = 0;
        redPiloted = 0;
        startGameTime = level.getGameTime();
        phase = BenchPhase.SPAWN;
        lastLine = "round " + round + " SPAWN seed=" + seed;
        if (plan != null && plan.perSide() >= 1) {
            lastLine = lastLine + " " + plan.perSide() + "v" + plan.perSide();
        }
        if (plan != null && plan.openingGapM() > 0.0) {
            lastLine = lastLine + " gap=" + (int) Math.round(plan.openingGapM());
        }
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
            BenchAcmGate.watch(id);
            BenchAcmGate.holdWeapons(true);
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
        if (phaseTicks % 20 == 0) noteMissing("SETTLE");
        boolean settleEnd = phaseTicks >= scene.settleTicks();
        if (settleEnd || BenchRadiatingWindow.due(phaseTicks)) noteSettleRadiating();
        if (!settleEnd) {
            if (phaseTicks == 1 || phaseTicks % 40 == 0) noteSettlePos();
            return;
        }
        for (int i = 0; i < liveIds.size(); i++) {
            long id = liveIds.get(i);
            String team = liveTeams.get(i);
            boolean stay = "red".equals(team) ? scene.red().stayStatic() : scene.blue().stayStatic();
            if (!stay) TaovAiBridge.setShipStatic(id, false);
            if (airPiloted(id)) {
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
        // #region agent log
        noteSettlePos();
        // #endregion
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
        for (int i = 0; i < liveIds.size(); i++) {
            acm.addAmmoStart(liveTeams.get(i), DsLoadoutScan.aamCount(level, liveIds.get(i)));
        }
        BenchAcmGate.arm(liveIds);
        phase = BenchPhase.FIGHT;
        phaseTicks = 0;
        startGameTime = level.getGameTime();
        lastLine = "round " + round + " FIGHT";
        // #region agent log
        noteFightPair();
        // #endregion
    }

    private boolean airPiloted(long id) {
        if (BvrAirGhost.isPiloted(id)) return true;
        try {
            return DsLoadoutScan.of(level, id).hasAirBrain;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void noteSettlePos() {
        try {
            long blueId = 0L;
            long redId = 0L;
            for (int i = 0; i < liveIds.size(); i++) {
                if ("red".equals(liveTeams.get(i))) {
                    if (redId == 0L) redId = liveIds.get(i);
                } else if (blueId == 0L) {
                    blueId = liveIds.get(i);
                }
            }
            Vec3 bp = shipPos(blueId);
            Vec3 rp = shipPos(redId);
            double sep = (bp == null || rp == null) ? -1 : bp.distanceTo(rp);
            boolean ghostB = BvrAirGhost.isPiloted(blueId);
            boolean ghostR = BvrAirGhost.isPiloted(redId);
            boolean brainB = false;
            boolean brainR = false;
            try {
                brainB = DsLoadoutScan.of(level, blueId).hasAirBrain;
                brainR = DsLoadoutScan.of(level, redId).hasAirBrain;
            } catch (Throwable ignored) {
            }
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-fox-extend\""
                    + ",\"location\":\"BenchRunner.noteSettlePos\",\"message\":\"sep\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"phase\":\"" + phase + "\",\"tick\":" + phaseTicks + ",\"sep\":" + sep
                    + ",\"bx\":" + (bp == null ? 0 : bp.x) + ",\"by\":" + (bp == null ? 0 : bp.y)
                    + ",\"bz\":" + (bp == null ? 0 : bp.z)
                    + ",\"rx\":" + (rp == null ? 0 : rp.x) + ",\"ry\":" + (rp == null ? 0 : rp.y)
                    + ",\"rz\":" + (rp == null ? 0 : rp.z)
                    + ",\"ghostB\":" + ghostB + ",\"ghostR\":" + ghostR
                    + ",\"brainB\":" + brainB + ",\"brainR\":" + brainR
                    + ",\"hold\":" + BenchAcmGate.holdWeapons()
                    + ",\"blueP\":" + bluePiloted + ",\"redP\":" + redPiloted + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }

    private Vec3 shipPos(long id) {
        Object ship = VS2ReflectionHelper.getShipById(level, id);
        return ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
    }

    // #region agent log
    private void noteWinCensus(int blue, int red, String msg, String ships) {
        try {
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"m39\",\"hypothesisId\":\"H3\""
                    + ",\"location\":\"BenchRunner.tickFight\",\"message\":\"" + msg.replace('\"', '\'')
                    + "\",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"tick\":" + phaseTicks + ",\"blue\":" + blue + ",\"red\":" + red
                    + ",\"kB\":" + tally.blueKills() + ",\"kR\":" + tally.redKills()
                    + ",\"lB\":" + tally.blueLosses() + ",\"lR\":" + tally.redLosses()
                    + ",\"ships\":\"" + (ships == null ? "" : ships.replace('\"', '\'')) + "\"}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }
    // #endregion

    /** 坐标丢了或被甩飞到极端值的船不当活着，避免胜者对着幽灵盘到超时。 */
    private boolean shipCombatLive(long id) {
        Vec3 p = shipPos(id);
        if (p == null || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)) return false;
        if (Math.abs(p.x) > 1.0e6 || Math.abs(p.z) > 1.0e6 || Math.abs(p.y) > 4096.0) return false;
        if (p.y < 4.0) return false;
        return Math.abs(p.x) >= 24.0 || Math.abs(p.z) >= 24.0;
    }

    /** 普查判死：记对方击杀 + 本方损失（与 ShipLostEvent 去重）。 */
    private void creditCensusDeath(long id) {
        if (!tally.noteCensusLost(id)) return;
        acm.noteLost(id, opposingShip(id), "CENSUS");
        // #region agent log
        try {
            Vec3 p = shipPos(id);
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"census-kill\",\"hypothesisId\":\"H-census-kill\""
                    + ",\"location\":\"BenchRunner.creditCensusDeath\",\"message\":\"census kill\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"tick\":" + phaseTicks + ",\"id\":" + id
                    + ",\"team\":\"" + String.valueOf(tally.teamOf(id)) + "\""
                    + ",\"x\":" + (p == null ? 0 : p.x) + ",\"y\":" + (p == null ? 0 : p.y)
                    + ",\"z\":" + (p == null ? 0 : p.z)
                    + ",\"kB\":" + tally.blueKills() + ",\"kR\":" + tally.redKills()
                    + ",\"lB\":" + tally.blueLosses() + ",\"lR\":" + tally.redLosses() + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
    }

    private long opposingShip(long id) {
        String team = tally.teamOf(id);
        if (team == null) return 0L;
        boolean wantRed = !"red".equals(team);
        for (int i = 0; i < liveIds.size(); i++) {
            long other = liveIds.get(i);
            if (other == id) continue;
            if (wantRed == "red".equals(liveTeams.get(i))) return other;
        }
        return 0L;
    }

    private void noteFightPair() {
        try {
            long blueId = 0L;
            long redId = 0L;
            for (int i = 0; i < liveIds.size(); i++) {
                if ("red".equals(liveTeams.get(i))) {
                    if (redId == 0L) redId = liveIds.get(i);
                } else if (blueId == 0L) {
                    blueId = liveIds.get(i);
                }
            }
            String blueName = DsNoxesSpar.label(level, blueId);
            String redName = DsNoxesSpar.label(level, redId);
            boolean rivals = DsNoxesSpar.rivals(level, blueId, redId);
            double cx = (scene.blue().ox() + scene.red().ox()) * 0.5;
            double cz = (scene.blue().oz() + scene.red().oz()) * 0.5;
            int near = BenchTaovSpawner.countAircraftNear(level, new Vec3(cx, 0.0, cz), 700.0);
            int blueP = 0;
            int redP = 0;
            int ghost = 0;
            int brain = 0;
            for (int i = 0; i < liveIds.size(); i++) {
                long id = liveIds.get(i);
                if (BvrAirGhost.isPiloted(id)) ghost++;
                boolean hasBrain = false;
                try {
                    hasBrain = DsLoadoutScan.of(level, id).hasAirBrain;
                } catch (Throwable ignored) {
                }
                if (hasBrain) brain++;
                if (airPiloted(id)) {
                    if ("red".equals(liveTeams.get(i))) redP++;
                    else blueP++;
                }
            }
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-hostile-pair\""
                    + ",\"location\":\"BenchRunner.tickSettle\",\"message\":\"fight pair\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"blueId\":" + blueId + ",\"redId\":" + redId
                    + ",\"blueLabel\":\"" + (blueName == null ? "" : blueName.replace('\"', '\''))
                    + "\",\"redLabel\":\"" + (redName == null ? "" : redName.replace('\"', '\''))
                    + "\",\"rivals\":" + rivals + ",\"live\":" + liveIds.size()
                    + ",\"nearAir\":" + near + ",\"bluePiloted\":" + blueP
                    + ",\"redPiloted\":" + redP + ",\"ghost\":" + ghost
                    + ",\"brain\":" + brain
                    + ",\"hold\":" + BenchAcmGate.holdWeapons()
                    + ",\"globalAcm\":" + AcmToggle.enabled(level)
                    + ",\"ovB\":" + ov(blueId) + ",\"ovR\":" + ov(redId)
                    + ",\"onB\":" + AcmToggle.enabled(level, blueId)
                    + ",\"onR\":" + AcmToggle.enabled(level, redId)
                    + ",\"blueBvr\":" + looksBvr(blueId) + ",\"redBvr\":" + looksBvr(redId)
                    + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }

    private boolean looksBvr(long id) {
        try {
            Object p = com.yourname.radaraddon.deadlystrike.DsHooks.programOf(id);
            return p instanceof com.yourname.radaraddon.deadlystrike.DsGraphProgram
                    && com.yourname.radaraddon.deadlystrike.DsGraphProgram.looksLikeBvr(
                    (com.yourname.radaraddon.deadlystrike.DsGraphProgram) p);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void tickFight() {
        phaseTicks++;
        tally.setFightTick(phaseTicks);
        acm.setFightTick(phaseTicks);
        if (phaseTicks == BenchAcmGate.HOLD_AFTER_UNFREEZE) {
            BenchAcmGate.holdWeapons(false);
            // #region agent log
            try {
                String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-hold\""
                        + ",\"location\":\"BenchRunner.tickFight\",\"message\":\"weapons hot\""
                        + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                        + "\"tick\":" + phaseTicks + ",\"hold\":false,\"live\":" + liveIds.size() + "}}\n";
                if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                        java.nio.charset.StandardCharsets.UTF_8,
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            } catch (Throwable ignored) {
            }
            // #endregion
        }
        drainAcmLaunches();
        if ((phaseTicks % BenchAcmTally.SAMPLE_TICKS) == 0) sampleAcm(true);
        if (w3Team != null && BenchRadiatingWindow.due(phaseTicks)) {
            radWindow.sample(countRadiating(w3Team));
        }
        if ((phaseTicks % 100) == 0) copyMspt();
        if ((phaseTicks % 40) == 0) {
            // #region agent log
            noteSettlePos();
            // #endregion
        }
        if ((phaseTicks % 20) == 0) {
            noteMissing("FIGHT");
            int blue = 0;
            int red = 0;
            StringBuilder ships = new StringBuilder();
            for (int i = 0; i < liveIds.size(); i++) {
                long id = liveIds.get(i);
                boolean live = shipCombatLive(id);
                Vec3 p = shipPos(id);
                if (ships.length() > 0) ships.append(';');
                ships.append(liveTeams.get(i)).append(':').append(id).append(live ? ":L" : ":D");
                if (p != null) {
                    ships.append('@').append((int) p.x).append(',').append((int) p.y).append(',').append((int) p.z);
                }
                if (!live) {
                    creditCensusDeath(id);
                    continue;
                }
                if ("red".equals(liveTeams.get(i))) red++;
                else blue++;
            }
            boolean ending = blue == 0 || red == 0;
            if (ending || (phaseTicks % 100) == 0) {
                // #region agent log
                noteWinCensus(blue, red, ending ? "census-end" : "census", ships.toString());
                // #endregion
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
        if (!cleanupPurged && phaseTicks >= CLEANUP_FREEZE_TICKS) {
            int due = 1 + (phaseTicks - CLEANUP_FREEZE_TICKS) / CLEANUP_PURGE_SPACING;
            while (cleanupNext < liveIds.size() && cleanupNext < due) {
                long id = liveIds.get(cleanupNext);
                try {
                    TaovAiBridge.purge(level, id);
                } catch (Exception ignored) {}
                cleanupNext++;
            }
            if (cleanupNext >= liveIds.size()) {
                liveIds.clear();
                liveTeams.clear();
                cleanupPurged = true;
            }
        }
        int wait = CLEANUP_FREEZE_TICKS
                + Math.max(cleanupTotal, 1) * CLEANUP_PURGE_SPACING
                + CLEANUP_WAIT_TICKS;
        if (phaseTicks < wait) return;
        if (!cleanupPurged) {
            purgeLiveShips();
        }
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
        // #region agent log
        noteWinCensus(-1, -1, "end-" + reason.name(), "kB=" + tally.blueKills() + ",kR=" + tally.redKills()
                + ",lB=" + tally.blueLosses() + ",lR=" + tally.redLosses());
        // #endregion
        tally.setFighting(false);
        writeRow(reason);
        notifyDriver(reason);
        if (reason.name().startsWith("ABORT")) abortStreak++;
        else abortStreak = 0;
        startCleanup();
    }

    private void abortRound(BenchEndReason reason) {
        // #region agent log
        try {
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"H-not-piloted\""
                    + ",\"location\":\"BenchRunner.abortRound\",\"message\":\"" + reason.name()
                    + "\",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"phase\":\"" + phase + "\",\"tick\":" + phaseTicks
                    + ",\"bluePiloted\":" + bluePiloted + ",\"redPiloted\":" + redPiloted
                    + ",\"live\":" + liveIds.size() + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
        tally.setFighting(false);
        writeRow(reason);
        notifyDriver(reason);
        abortStreak++;
        lastLine = "round " + round + " " + reason;
        startCleanup();
    }

    private void startCleanup() {
        // #region agent log
        try {
            StringBuilder ids = new StringBuilder();
            for (int i = 0; i < liveIds.size(); i++) {
                if (i > 0) ids.append(',');
                ids.append(liveIds.get(i));
            }
            com.yourname.radaraddon.debug.SessionCrashProbe.emit("E", "BenchRunner.startCleanup", "cleanup-start",
                    "{\"round\":" + round + ",\"live\":" + liveIds.size()
                            + ",\"ids\":[" + ids + "],\"freezeTicks\":" + CLEANUP_FREEZE_TICKS + "}");
        } catch (Throwable ignored) {
        }
        // #endregion
        for (int i = 0; i < liveIds.size(); i++) {
            long id = liveIds.get(i);
            try {
                IffRegistry.setTransient(level, id, 0);
            } catch (Exception ignored) {}
            try {
                TaovAiBridge.setShipStatic(id, true);
            } catch (Exception ignored) {}
        }
        discardRoundMissiles();
        releaseAssigned();
        pending.clear();
        cleanupPurged = liveIds.isEmpty();
        cleanupNext = 0;
        cleanupTotal = liveIds.size();
        phase = BenchPhase.CLEANUP;
        phaseTicks = 0;
        lastLine = "round " + round + " CLEANUP";
    }

    private void purgeLiveShips() {
        if (cleanupPurged) return;
        for (int i = cleanupNext; i < liveIds.size(); i++) {
            long id = liveIds.get(i);
            try {
                TaovAiBridge.purge(level, id);
            } catch (Exception ignored) {}
        }
        liveIds.clear();
        liveTeams.clear();
        cleanupPurged = true;
        cleanupNext = 0;
    }

    /** 只丢本轮空空弹，避免清场后体素接触还打已删船。 */
    private void discardRoundMissiles() {
        if (level == null) return;
        try {
            for (String id : acm.activeMissiles()) {
                Entity e = BenchAcmHooks.resolve(level, id);
                if (e != null && !e.isRemoved()) e.discard();
            }
            for (ActiveMissileSnap snap : ActiveMissileIndex.all(level)) {
                Entity e = ActiveMissileIndex.resolve(level, snap.id());
                if (e == null || e.isRemoved()) continue;
                if (!AamKind.isAamClassName(e.getClass().getName())) continue;
                long launcher = e.getPersistentData().getLong(BenchAcmHooks.NBT_LAUNCH_SHIP);
                long target = e.getPersistentData().getLong(BenchAcmHooks.NBT_TARGET_SHIP);
                if (!liveIds.contains(launcher) && !liveIds.contains(target)) continue;
                if (!e.isRemoved()) e.discard();
            }
        } catch (Exception ignored) {}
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
            if (!shipCombatLive(liveIds.get(i))) continue;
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
            discardRoundMissiles();
            purgeLiveShips();
        } catch (Exception ignored) {}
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

    /** 普通 duel/run：本船强制走 ACM 大脑。训练局：按队登记参数行与开关。 */
    private void assignPlan(long id, String team) {
        if (plan == null) {
            AcmGenomes.assign(id, null, Boolean.TRUE);
            assignedIds.add(id);
            return;
        }
        boolean red = "red".equals(team);
        AcmGenome[] slots = red ? plan.redSlots() : plan.blueSlots();
        AcmGenome g;
        if (slots != null && slots.length > 0) {
            int i = red ? redAssignAt++ : blueAssignAt++;
            g = slots[Math.min(i, slots.length - 1)];
        } else {
            g = red ? plan.redGenome() : plan.blueGenome();
        }
        AcmGenomes.assign(id, g, red ? plan.redAcm() : plan.blueAcm());
        assignedIds.add(id);
    }

    private static String ov(long id) {
        Boolean v = AcmGenomes.acmOverride(id);
        return v == null ? "null" : String.valueOf(v.booleanValue());
    }

    /** 对局开打时打开世界级 /radar_acm，跟手打 on 一样会写入存档。 */
    private static void enableWorldAcm(MinecraftServer server, ServerLevel sl) {
        boolean before = AcmToggle.enabled(sl);
        try {
            AcmSavedData.get(server).setEnabled(true);
            AcmToggle.refresh(server);
        } catch (Throwable ignored) {
        }
        // #region agent log
        try {
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"acm-on\",\"hypothesisId\":\"H-acm-off\""
                    + ",\"location\":\"BenchRunner.enableWorldAcm\",\"message\":\"acm switch\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"before\":" + before + ",\"after\":" + AcmToggle.enabled(sl) + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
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

    private void noteMissing(String phaseName) {
        int missing = 0;
        for (Long id : liveIds) {
            if (VS2ReflectionHelper.getShipById(level, id) == null) missing++;
        }
        if (missing <= 0) return;
        // #region agent log
        try {
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"cai-spawn\",\"hypothesisId\":\"H-cai-alive\""
                    + ",\"location\":\"BenchRunner.noteMissing\",\"message\":\"live ships gone\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"phase\":\"" + phaseName + "\",\"missing\":" + missing
                    + ",\"live\":" + liveIds.size() + ",\"tick\":" + phaseTicks + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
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
