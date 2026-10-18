package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmFireControl;
import com.yourname.radaraddon.ai.acm.AcmGenome;
import com.yourname.radaraddon.ai.acm.AcmGenomes;
import com.yourname.radaraddon.ai.acm.AcmTierBook;
import com.yourname.radaraddon.ai.acm.AcmToggle;
import com.yourname.radaraddon.bench.BenchAcmTally;
import com.yourname.radaraddon.bench.BenchEndReason;
import com.yourname.radaraddon.bench.BenchInline;
import com.yourname.radaraddon.bench.BenchRoundDriver;
import com.yourname.radaraddon.bench.BenchRoundPlan;
import com.yourname.radaraddon.bench.BenchRunner;
import com.yourname.radaraddon.bench.BenchScenario;
import com.yourname.radaraddon.bench.BenchTally;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * In-game ACM training ({@code /radar_acm train ...}): drives {@link AcmTrainState} with real bench rounds.
 * <ul>
 *   <li>One {@link BenchRunner} driven session per start/resume, one round at a time on the server thread
 *   (BenchRunner's own SPAWN/SETTLE/FIGHT/CLEANUP machine; MSPT is that of a normal bench round).</li>
 *   <li>Each round: BLUE = candidate genome with ACM forced on; RED = previous champion with ACM on, or the legacy
 *   brain (ACM forced off), alternating. Assignments live in AcmGenomes for that round only.</li>
 *   <li>Fair: genomes only tune thresholds / persona; perception is the ACM brain's unchanged fair picture.</li>
 *   <li>Never during an arena match (BenchRunner refuses to start and stops a driven session before a new round).</li>
 *   <li>Global ACM settings: the saved /radar_acm switch / aggression / tier are never written; only an in-memory
 *   aggression override (default 0.5) is held while a session runs and cleared when it ends or the server stops.</li>
 *   <li>Progress is written after every round and every generation; {@code train resume <run-id>} continues.</li>
 * </ul>
 * Top-level, server thread only.
 */
public final class AcmTrainer implements BenchRoundDriver {
	private static final Logger LOG = LogManager.getLogger("radaraddon-acm");
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
	/** FIGHT length of one training round: 4 min at 20 tps. Ordinary /radar_bench still uses the scene file. */
	public static final int TRAIN_FIGHT_TICKS = 4800;
	/** SETTLE of one training round: 2 s. s1_2v2_fighter.properties stays 200 for ordinary bench. */
	public static final int TRAIN_SETTLE_TICKS = 40;

	private static AcmTrainer active;

	private final Path dir;
	private final AcmTrainState state;
	private final MinecraftServer server;
	private AcmTrainPlan pending;
	private boolean stopRequested;

	private AcmTrainer(Path dir, AcmTrainState state, MinecraftServer server) {
		this.dir = dir;
		this.state = state;
		this.server = server;
	}

	public static synchronized boolean running() {
		return active != null;
	}

	public static String newRunId(long seed) {
		return LocalDateTime.now().format(STAMP) + "-s" + seed;
	}

	private static Path world(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT);
	}

	public static synchronized String start(MinecraftServer server, ServerPlayer operator, String args) {
		if (active != null) return "training already running: " + active.state.describe();
		if (BenchRunner.running()) return "bench busy (/radar_bench status)";
		AcmTrainConfig probe = AcmTrainConfig.parse(args, "");
		AcmTrainConfig cfg = AcmTrainConfig.parse(args, newRunId(probe.seed));
		AcmTierBook book = AcmTierBook.current();
        AcmTrainState st = AcmTrainState.create(cfg, book == null ? AcmGenome.defaults() : book.tier(com.yourname.radaraddon.ai.acm.AcmTier.ACE), null);
        st.productionBook(book);
		Path dir = AcmTrainFiles.runDir(world(server), cfg.runId);
		return launch(server, operator, st, dir);
	}

	public static synchronized String resume(MinecraftServer server, ServerPlayer operator, String runId) {
		if (active != null) return "training already running: " + active.state.describe();
		if (BenchRunner.running()) return "bench busy (/radar_bench status)";
		Path dir = AcmTrainFiles.runDir(world(server), runId);
		AcmTrainState st;
		try {
			st = AcmTrainFiles.load(dir);
		} catch (IOException | RuntimeException e) {
			return "cannot resume " + runId + ": " + e.getMessage();
		}
		if (st.legacyRun()) return "old scoring/side format: keep this run for history; start a new paired run (seeds from current ace)";
        st.productionBook(AcmTierBook.current());
        if (!st.resume()) return "run " + runId + " is already done; use train export";
		return launch(server, operator, st, dir);
	}

	private static String launch(MinecraftServer server, ServerPlayer operator, AcmTrainState st, Path dir) {
		AcmTrainConfig c = st.config;
		BenchScenario scene;
		try {
			BenchScenario base = BenchScenario.parseResource("radaraddon/bench/" + BenchInline.DUEL_BASE + ".properties");
			long planned = Math.min(Integer.MAX_VALUE, c.plannedRounds() * (AcmTrainState.MAX_RETRIES + 1L));
			scene = base.duel(c.blueUnit, c.redUnit, c.spawnPerSide(), (int) Math.max(1L, planned), c.seed)
					.withIdFightSettle("acmtrain-" + AcmTrainFiles.safeName(c.runId), TRAIN_FIGHT_TICKS,
							TRAIN_SETTLE_TICKS);
		} catch (IOException | RuntimeException e) {
			return "train not started: " + e.getMessage();
		}
		AcmTrainer t = new AcmTrainer(dir, st, server);
		try {
			AcmTrainFiles.save(dir, st);
		} catch (IOException e) {
			return "train not started: cannot write " + dir + ": " + e.getMessage();
		}
		active = t;
		AcmToggle.trainingAggression(AcmFireControl.DEFAULT_AGGRESSION);
		String msg = BenchRunner.startDriven(server, operator, scene, t);
		if (msg == null || !msg.startsWith("started")) {
			if (active == t) active = null;
			AcmToggle.trainingAggression(Double.NaN);
			st.pause("bench refused: " + msg);
			t.persist();
			return "train not started: " + msg;
		}
		LOG.info("[acm-train] start {} dir={} {}", st.describe(), dir, msg);
		return "training " + st.describe() + " | dir " + dir + " | " + msg;
	}

	public static synchronized String stop() {
		if (active == null) return "no training running";
		active.stopRequested = true;
		BenchRunner.stop("train stop");
		return "stopping after the current round is cleaned up: " + active.state.describe();
	}

	public static synchronized String status(MinecraftServer server) {
		if (active != null) {
			return "training " + active.state.describe() + " | bench " + BenchRunner.status() + " | dir " + active.dir;
		}
		Path last = AcmTrainFiles.latestRun(world(server));
		if (last == null) return "no training run in " + AcmTrainFiles.root(world(server));
		try {
			AcmTrainState s = AcmTrainFiles.load(last);
			return "not running; last " + s.describe() + " | dir " + last
					+ (s.done() ? "" : " | resume: /radar_acm train resume " + s.config.runId);
		} catch (IOException | RuntimeException e) {
			return "not running; last run unreadable " + last + ": " + e.getMessage();
		}
	}

	/** Writes the best 3 genomes as rookie / veteran / ace; runId null = active or latest run. */
	public static synchronized String export(MinecraftServer server, String name, String runId) {
		AcmTrainState s;
		Path w = world(server);
		if (active != null && (runId == null || runId.equals(active.state.config.runId))) {
			s = active.state;
		} else {
			Path d = runId == null ? AcmTrainFiles.latestRun(w) : AcmTrainFiles.runDir(w, runId);
			if (d == null) return "no training run to export";
			try {
				s = AcmTrainFiles.load(d);
			} catch (IOException | RuntimeException e) {
				return "cannot read run: " + e.getMessage();
			}
		}
		if (s.history().isEmpty()) return "run " + s.config.runId + " has no completed generation yet";
		try {
			Path p = AcmTrainFiles.exportTiers(w, name, s);
			return "wrote " + p + " (ace = best, veteran = 2nd, rookie = 3rd of run " + s.config.runId + "). Test without rebuild: copy it to "
					+ w.resolve(AcmTierBook.WORLD_RELATIVE) + " then /radar_acm tier reload. Ship: copy it to "
					+ "src/main/resources/data/radaraddon/acm/tiers.json and rebuild.";
		} catch (IOException e) {
			return "export failed: " + e.getMessage();
		}
	}

	/** Server stopping (before the final save): mark the run paused, persist, drop the in-memory override. */
	public static synchronized void onServerStopping() {
		AcmTrainer t = active;
		if (t != null) {
			t.state.pause("server stop");
			t.persist();
		}
		AcmToggle.trainingAggression(Double.NaN);
	}

	/** Server stopped: forget the session (a resumed run is loaded from run.json). */
	public static synchronized void clearSession() {
		active = null;
		AcmToggle.trainingAggression(Double.NaN);
	}

	// ---- BenchRoundDriver (server thread, inside BenchRunner) ----

	@Override
	public BenchRoundPlan nextRound(int round) {
		if (stopRequested || !publishIfProgress()) return null;
		AcmTrainPlan p = state.nextPlan();
		pending = p;
		if (p == null) return null;
		return new BenchRoundPlan(p.seed, p.candidateGenome, p.blueAcm(), p.opponentGenome,
				p.redAcm(), p.label(), AcmTrainRanges.pick(p.seed), p.perSide,
				p.blueSlots, p.redSlots);
	}

	@Override
	public void roundEnded(BenchRoundPlan plan, BenchEndReason reason, BenchTally tally, BenchAcmTally acm,
			int fightTicks) {
		AcmTrainPlan p = pending;
		pending = null;
		if (p == null || reason == null) return;
		boolean aborted = reason.name().startsWith("ABORT");
		if (aborted && stopRequested) return;
		AcmRoundResult r = aborted ? null
				: view(p, tally, acm, fightTicks, "blue", "red", p.candidateGenome);
		AcmRoundResult other = aborted ? null
				: view(p, tally, acm, fightTicks, "red", "blue", p.opponentGenome);
		AcmRoundResult candidateResult = !p.hall && !p.validation && !p.candidateOnBlue ? other : r;
		boolean genDone = state.onRound(p, aborted, candidateResult, other);
		persist();
		LOG.info("[acm-train] {} {} -> {} shots blue={} red={}", state.config.runId, p.label(), reason,
				acm.aamLaunched("blue"), acm.aamLaunched("red"));
		if (genDone) {
			LOG.info("[acm-train] generation done: {}", state.describe());
		}
        publishIfProgress();
	}

	@Override
	public void sessionEnded(String why) {
		synchronized (AcmTrainer.class) {
			if (!state.done()) {
				if (stopRequested) state.stop("train stop");
				else state.pause(why);
			}
			persist();
			AcmToggle.trainingAggression(Double.NaN);
			if (active == this) active = null;
		}
		LOG.info("[acm-train] session end ({}): {}", why, state.describe());
	}

	private void persist() {
		try {
			AcmTrainFiles.save(dir, state);
		} catch (IOException e) {
			LOG.warn("[acm-train] cannot write {}: {}", dir, e.toString());
		}
	}

	private static AcmRoundResult view(AcmTrainPlan p, BenchTally tally, BenchAcmTally acm, int fightTicks, String us,
			String them, AcmGenome genome) {
		boolean blue = "blue".equals(us);
		return new AcmRoundResult(blue ? tally.blueKills() : tally.redKills(),
				blue ? tally.blueLosses() : tally.redLosses(), acm.aamLaunched(us), acm.aamHits(us),
				acm.inboundEvents(us), acm.inboundSurvived(us), acm.engagementTicks(us), fightTicks, p.vsChampion,
				tally.firstLossTick(them), acm.aamLaunched(them), acm.ammoStart(them),
				AcmGenomes.yoyoTicksMatching(genome), AcmGenomes.lagTicksMatching(genome),
				AcmGenomes.scissorsTicksMatching(genome), acm.gunHits(us), tally.coopKills(us), p.perSide);
	}

	/** Publish only after paired validation; acknowledge after atomic write and installation. */
	private boolean publishIfProgress() {
        state.productionBook(AcmTierBook.current());
		if (!state.consumeProgress()) return true;
		try {
			AcmTierBook approved = AcmTierBook.parse(state.validatedTiers(), AcmTierBook.SOURCE_TRAIN);
            Path cur = AcmTrainFiles.writeProgress(world(server), dir, state);
            AcmTierBook.install(approved);
            state.acknowledgePublication();
			persist();
			String msg = approved.describe();
			LOG.info("[acm-train] progress g{} paired advantage {} -> {} | {}", state.championGeneration(),
					state.publishedFitness(), cur, msg);
            return true;
		} catch (IOException e) {
			LOG.warn("[acm-train] progress export failed (approval retained): {}", e.toString());
            state.pause("publication failed; retry with resume");
            persist();
            return false;
		}
	}
}
