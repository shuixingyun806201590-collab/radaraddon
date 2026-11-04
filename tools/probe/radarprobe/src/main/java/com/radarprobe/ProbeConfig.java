package com.radarprobe;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/** radar/probe.properties (written with defaults on first start). Read once at server start. */
public final class ProbeConfig {
	public static volatile boolean enabled = true;
	/** Entity namespaces always tracked (projectile or not): our munitions, CBC shells, TAOV. */
	public static volatile Set<String> namespaces = Set.of("radaraddon", "createbigcannons", "taov", "taov_core", "cbcmoreshells", "cbc_nukes");
	/** Also track every other {@code Projectile} (vanilla arrows, other mods). */
	public static volatile boolean allProjectiles = false;
	/** Rotate the file above this size; stop writing after {@link #maxFiles} files of a session. */
	public static volatile long maxFileBytes = 64L << 20;
	public static volatile int maxFiles = 8;
	/** One "track" sample line every N ticks per round (0 = only spawn / impact / end). */
	public static volatile int trackEvery = 10;
	/** Hurt / block / TAOV HP lines within this distance of a recent tracked burst. */
	public static volatile double nearRadius = 48.0;
	/** TAOV HP is sampled again this many ticks after a hit (0 = off). */
	public static volatile int hpAfterTicks = 40;
	/** Copy radaraddon diagnostic log lines ([terminal], [weapon-destruction], [fleet-burst], ...) into the probe file. */
	public static volatile boolean tapLog = true;
	/** HF-1: keep a world blast point that Early Warning would send through a ship transform (WP-1 hotfix). */
	public static volatile boolean hotfixBlastPoint = true;
	/** HF-2: self-destruct ship IR SAMs with no seeker lock (SL-1 hotfix). */
	public static volatile boolean hotfixIrSamBlind = true;
	/** FW-1: per-tick distance of a round to its VS target ship near the end (fuze_watch lines). */
	public static volatile boolean fuzeWatch = true;
	public static volatile double fuzeWatchRadius = 64.0;
	/** CS-1: follow campaign logical shots (campaign_shot lines). */
	public static volatile boolean campaignWatch = true;

	private ProbeConfig() {}

	public static void load(Path dir) {
		Path f = dir.resolve("probe.properties");
		Properties p = new Properties();
		try {
			Files.createDirectories(dir);
			if (Files.exists(f)) {
				try (InputStream in = Files.newInputStream(f)) {
					p.load(in);
				}
			}
		} catch (IOException ignored) {
			// defaults below; the writer reports the folder problem itself
		}
		enabled = bool(p, "enabled", enabled);
		String ns = p.getProperty("namespaces");
		if (ns != null) {
			Set<String> s = new HashSet<>();
			for (String x : ns.split(",")) if (!x.isBlank()) s.add(x.trim().toLowerCase(Locale.ROOT));
			if (s.contains("taov")) s.add("taov_core"); // 1.1.0 files listed only the wrong TAOV namespace
			namespaces = Set.copyOf(s);
		}
		allProjectiles = bool(p, "allProjectiles", allProjectiles);
		maxFileBytes = Math.max(1L, num(p, "maxFileMB", maxFileBytes >> 20)) << 20;
		maxFiles = (int) Math.max(1, num(p, "maxFiles", maxFiles));
		trackEvery = (int) Math.max(0, num(p, "trackEvery", trackEvery));
		nearRadius = Math.max(1, num(p, "nearRadius", (long) nearRadius));
		hpAfterTicks = (int) Math.max(0, num(p, "hpAfterTicks", hpAfterTicks));
		tapLog = bool(p, "tapLog", tapLog);
		hotfixBlastPoint = bool(p, "hotfixBlastPoint", hotfixBlastPoint);
		ProbeHotfix.blastPointOn = enabled && hotfixBlastPoint;
		hotfixIrSamBlind = bool(p, "hotfixIrSamBlind", hotfixIrSamBlind);
		ProbeHotfixIr.on = enabled && hotfixIrSamBlind;
		fuzeWatch = bool(p, "fuzeWatch", fuzeWatch);
		campaignWatch = bool(p, "campaignWatch", campaignWatch);
		ProbeCampaign.on = enabled && campaignWatch;
		fuzeWatchRadius = Math.max(8, num(p, "fuzeWatchRadius", (long) fuzeWatchRadius));
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("namespaces", String.join(",", namespaces.stream().sorted().toList()));
		p.setProperty("allProjectiles", String.valueOf(allProjectiles));
		p.setProperty("maxFileMB", String.valueOf(maxFileBytes >> 20));
		p.setProperty("maxFiles", String.valueOf(maxFiles));
		p.setProperty("trackEvery", String.valueOf(trackEvery));
		p.setProperty("nearRadius", String.valueOf((long) nearRadius));
		p.setProperty("hpAfterTicks", String.valueOf(hpAfterTicks));
		p.setProperty("tapLog", String.valueOf(tapLog));
		p.setProperty("hotfixBlastPoint", String.valueOf(hotfixBlastPoint));
		p.setProperty("hotfixIrSamBlind", String.valueOf(hotfixIrSamBlind));
		p.setProperty("fuzeWatch", String.valueOf(fuzeWatch));
		p.setProperty("campaignWatch", String.valueOf(campaignWatch));
		p.setProperty("fuzeWatchRadius", String.valueOf((long) fuzeWatchRadius));
		try (OutputStream out = Files.newOutputStream(f)) {
			p.store(out, "Radar Probe (server only). Restart the server after editing.");
		} catch (IOException ignored) {
		}
	}

	private static boolean bool(Properties p, String k, boolean def) {
		String v = p.getProperty(k);
		return v == null ? def : Boolean.parseBoolean(v.trim());
	}

	private static long num(Properties p, String k, long def) {
		String v = p.getProperty(k);
		if (v == null) return def;
		try {
			return Long.parseLong(v.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	static String describe() {
		return "enabled=" + enabled + " namespaces=" + Arrays.toString(namespaces.toArray()) + " allProjectiles=" + allProjectiles
				+ " trackEvery=" + trackEvery + " nearRadius=" + nearRadius + " hpAfterTicks=" + hpAfterTicks + " tapLog=" + tapLog + " hotfixBlastPoint=" + hotfixBlastPoint + " hotfixIrSamBlind=" + hotfixIrSamBlind + " fuzeWatch=" + fuzeWatch + "/" + fuzeWatchRadius + " campaignWatch=" + campaignWatch;
	}
}
