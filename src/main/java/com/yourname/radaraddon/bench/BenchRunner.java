package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipLostEvent;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.registries.Registries;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    private BenchRunner(MinecraftServer server, BenchScenario scene) {
        this.server = server;
        this.scene = scene;
    }

    public static synchronized String start(MinecraftServer server, ServerPlayer operator, BenchScenario scene) {
        if (current != null) return "already running";
        if (server == null || scene == null) return "missing scene";
        if (scene.unitsUnset()) return "units unset; fill radaraddon/bench scenario units";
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
        BenchRunner r = new BenchRunner(server, scene);
        r.level = sl;
        Path world = server.getWorldPath(LevelResource.ROOT);
        String stamp = LocalDateTime.now().format(STAMP);
        Path dir = world.resolve("radaraddon").resolve("bench");
        Path csv = dir.resolve(scene.id() + "-" + stamp + ".csv");
        Path summary = dir.resolve(scene.id() + "-" + stamp + "_SUMMARY.txt");
        r.writer = new BenchWriter(csv, summary);
        r.round = 0;
        current = r;
        r.beginRound();
        return "started " + scene.id() + " csv=" + csv.getFileName();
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
    }

    public static synchronized void onServerStop() {
        if (current != null) current.finishSession("server stop");
    }

    private void beginRound() {
        round++;
        if (round > scene.rounds()) {
            finishSession("complete");
            return;
        }
        seed = scene.seedBase() + (round - 1);
        poses = BenchSpawnPlan.plan(scene, seed);
        spawnAt = 0;
        pending.clear();
        liveIds.clear();
        liveTeams.clear();
        tally = new BenchTally();
        mspt = new BenchMspt();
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
            long id = BenchTaovSpawner.spawnAircraft(level, pose, iff);
            if (id <= 0L) {
                abortRound(BenchEndReason.ABORT_SPAWN);
                return;
            }
            pending.add(new BenchPendingSpawn(id, level.getGameTime() + 100L));
            liveIds.add(id);
            liveTeams.add(pose.team());
            tally.bind(id, pose.team());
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
        if (phaseTicks < scene.settleTicks()) return;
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
        if (bluePiloted < needBlue || redPiloted < needRed) {
            abortRound(BenchEndReason.ABORT_NOT_PILOTED);
            return;
        }
        tally.setFighting(true);
        phase = BenchPhase.FIGHT;
        phaseTicks = 0;
        startGameTime = level.getGameTime();
        lastLine = "round " + round + " FIGHT";
    }

    private void tickFight() {
        phaseTicks++;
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
        if (reason.name().startsWith("ABORT")) abortStreak++;
        else abortStreak = 0;
        startCleanup();
    }

    private void abortRound(BenchEndReason reason) {
        tally.setFighting(false);
        writeRow(reason);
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
        lastLine = "round " + round + " " + reason;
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
            if (writer != null) writer.enqueueSummary(sb.toString());
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[bench] summary {}", e.toString());
        }
        if (writer != null) writer.requestStop();
        current = null;
        lastLine = "idle " + why;
        RadarAddonMod.LOGGER.info("[bench] session end {}", why);
    }

    private String describe() {
        return String.format(Locale.ROOT, "phase=%s round=%d/%d seed=%d live=%d pending=%d %s",
                phase, round, scene.rounds(), seed, liveIds.size(), pending.size(), lastLine);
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
