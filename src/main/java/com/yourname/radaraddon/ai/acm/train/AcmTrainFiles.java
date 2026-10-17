package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmTierBook;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;

/**
 * Training files under the world folder (java.nio only, so it is unit-testable):
 * <pre>
 *   &lt;world&gt;/radaraddon/acm-train/&lt;run-id&gt;/run.json         resumable state (config, seed, position, population, results)
 *   &lt;world&gt;/radaraddon/acm-train/&lt;run-id&gt;/generations.csv  gen, best, mean, valid/aborted rounds, champion genome fields
 *   &lt;world&gt;/radaraddon/acm-train/&lt;run-id&gt;/champions.json   champion per generation + last generation ranking
 *   &lt;world&gt;/radaraddon/acm-train/export/&lt;name&gt;.tiers.json   rookie / veteran / ace (train export)
 *   &lt;world&gt;/radaraddon/acm-train/&lt;run-id&gt;/gN.tiers.json     progress snapshot (runId+gen)
 *   &lt;world&gt;/radaraddon/acm/train-current.tiers.json              live training book (reload; not fox3 / user tiers.json)
 * </pre>
 * Writes go to a temp file and are moved into place, so a crash mid-write never leaves a half run.json.
 */
public final class AcmTrainFiles {
	public static final String ROOT = "radaraddon/acm-train";
	public static final String EXPORT = "export";
	public static final String RUN = "run.json";
	public static final String GENERATIONS = "generations.csv";
	public static final String CHAMPIONS = "champions.json";

	private AcmTrainFiles() {
	}

	public static Path root(Path world) {
		return world.resolve(ROOT);
	}

	public static Path runDir(Path world, String runId) {
		return root(world).resolve(safeName(runId));
	}

	/** File-name safe: [A-Za-z0-9_.-], others -&gt; '_' ; empty -&gt; "run". */
	public static String safeName(String s) {
		StringBuilder b = new StringBuilder();
		String t = s == null ? "" : s;
		for (int i = 0; i < t.length() && b.length() < 80; i++) {
			char c = t.charAt(i);
			boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-'
					|| c == '.';
			b.append(ok ? c : '_');
		}
		String out = b.toString();
		while (out.startsWith(".")) out = out.substring(1);
		return out.isEmpty() ? "run" : out;
	}

	public static void save(Path dir, AcmTrainState s) throws IOException {
		Files.createDirectories(dir);
		writeAtomic(dir.resolve(RUN), s.toJson());
		writeAtomic(dir.resolve(GENERATIONS), s.generationCsv());
		writeAtomic(dir.resolve(CHAMPIONS), s.championsJson());
	}

	public static AcmTrainState load(Path dir) throws IOException {
		Path f = dir.resolve(RUN);
		if (!Files.isRegularFile(f)) throw new IOException("no " + RUN + " in " + dir);
		return AcmTrainState.fromJson(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
	}

	/** Most recently written run folder (by run.json mtime), or null. */
	public static Path latestRun(Path world) {
		Path root = root(world);
		if (!Files.isDirectory(root)) return null;
		Path best = null;
		FileTime bestTime = null;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(root)) {
			for (Path d : ds) {
				Path f = d.resolve(RUN);
				if (!Files.isRegularFile(f)) continue;
				FileTime t = Files.getLastModifiedTime(f);
				if (bestTime == null || t.compareTo(bestTime) > 0) {
					best = d;
					bestTime = t;
				}
			}
		} catch (IOException e) {
			return best;
		}
		return best;
	}

	public static Path exportPath(Path world, String name) {
		return root(world).resolve(EXPORT).resolve(safeName(name) + ".tiers.json");
	}

	public static Path exportTiers(Path world, String name, AcmTrainState s) throws IOException {
		Path p = exportPath(world, name);
		Files.createDirectories(p.getParent());
		writeAtomic(p, s.exportTiers());
		return p;
	}

	/** Snapshot gN.tiers.json under the run dir, and replace train-current (does not touch user tiers.json). */
	public static Path writeProgress(Path world, Path runDir, AcmTrainState s) throws IOException {
		String json = s.validatedTiers();
		int gen = Math.max(0, s.championGeneration());
		Path snap = runDir.resolve("g" + gen + ".tiers.json");
		Files.createDirectories(runDir);
		writeAtomic(snap, json);
		Path cur = world.resolve(AcmTierBook.TRAIN_CURRENT_RELATIVE);
		Files.createDirectories(cur.getParent());
		writeAtomic(cur, json);
		return cur;
	}

	public static void writeAtomic(Path target, String text) throws IOException {
		Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
		Files.write(tmp, text.getBytes(StandardCharsets.UTF_8));
		try {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}
}
