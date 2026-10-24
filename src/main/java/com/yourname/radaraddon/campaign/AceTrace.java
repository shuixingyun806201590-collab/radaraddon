package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Flight trace of every ace hull (user 10-25: "要发你什么log…能看到他做了什么机动 在哪个位置什么速度矢量"): game directory
 * logs/radaraddon/ace_&lt;time&gt;.log, opened on the first ace of a session. A "fly" row every SAMPLE ticks per hull (who flies it,
 * position, velocity, nose, height above ground, the foe's range / bearing off the nose / closing speed, afterburner) and a row at
 * each figure's start and end. Top-level class.
 */
final class AceTrace {
	private AceTrace() {}

	static final int SAMPLE = 10, FLUSH = 20;
	private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

	private static BufferedWriter writer;
	private static boolean failed;
	private static int unflushed;

	/** state: taov (TAOV's AI flies) or the figure's name; foe null when none in range. */
	static void fly(ServerLevel l, long sid, String state, Vec3 pos, Vec3 vel, Vec3 nose, double agl, Vec3 fp, Vec3 fv, boolean boost) {
		StringBuilder b = new StringBuilder(220);
		b.append(l.getGameTime()).append(" | ship ").append(sid).append(" | fly ").append(state)
				.append(" | pos ").append(v(pos)).append(" | vel ").append(v(vel)).append(" ").append(f(vel.length())).append("m/s")
				.append(" | nose ").append(v2(nose)).append(" | agl ").append(f(agl));
		if (fp == null) b.append(" | foe none");
		else {
			Vec3 rel = fp.subtract(pos);
			double d = Math.max(1e-6, rel.length());
			Vec3 dir = rel.scale(1 / d);
			double closing = fv == null ? 0 : -fv.subtract(vel).dot(dir);
			b.append(" | foe ").append(v(fp)).append(" dist ").append(f(d)).append(" ahead ").append(f2(nose.dot(dir)))
					.append(" closing ").append(f(closing));
		}
		b.append(boost ? " | boost" : "");
		write(l, b.toString());
	}

	static void event(ServerLevel l, long sid, String what) {
		write(l, l.getGameTime() + " | ship " + sid + " | " + what);
		flush();
	}

	private static synchronized void write(ServerLevel l, String line) {
		if (writer == null && !open(l)) return;
		try {
			writer.write(line);
			writer.newLine();
			if (++unflushed >= FLUSH) flush();
		} catch (Throwable t) {
			close();
		}
	}

	private static synchronized void flush() {
		if (writer == null) return;
		try {
			writer.flush();
			unflushed = 0;
		} catch (Throwable t) {
			close();
		}
	}

	private static boolean open(ServerLevel l) {
		if (failed) return false;
		try {
			Path dir = l.getServer().getServerDirectory().toPath().resolve("logs").resolve("radaraddon");
			Files.createDirectories(dir);
			Path file = dir.resolve("ace_" + LocalDateTime.now().format(FILE_TS) + ".log");
			writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
			writer.write("# radaraddon ace flight trace " + LocalDateTime.now() + "\n");
			writer.write("# gameTick | ship | fly <taov|figure> pos vel speed nose agl foe(pos dist ahead=cos off the nose closing m/s) boost"
					+ " | or a figure start / end row\n");
			RadarAddonMod.LOGGER.info("Ace flight trace: {}", file.toAbsolutePath());
			return true;
		} catch (Throwable t) {
			failed = true;
			writer = null;
			RadarAddonMod.LOGGER.warn("Ace flight trace not opened: {}", t.toString());
			return false;
		}
	}

	/** Server stop / world unload: close the file; the next ace opens a new one. */
	static synchronized void close() {
		if (writer != null) {
			try {
				writer.close();
			} catch (Throwable ignored) {
			}
		}
		writer = null;
		unflushed = 0;
	}

	private static String v(Vec3 p) {
		return p == null ? "-" : f(p.x) + "," + f(p.y) + "," + f(p.z);
	}

	private static String v2(Vec3 p) {
		return p == null ? "-" : f2(p.x) + "," + f2(p.y) + "," + f2(p.z);
	}

	private static String f(double x) {
		return String.format(Locale.ROOT, "%.1f", x);
	}

	private static String f2(double x) {
		return String.format(Locale.ROOT, "%.2f", x);
	}
}
