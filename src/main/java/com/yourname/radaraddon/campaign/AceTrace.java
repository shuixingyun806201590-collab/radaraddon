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
 * Flight trace of every ace hull (user 10-25: "要发你什么log…能看到他做了什么机动 在哪个位置什么速度矢量"; replayed in 3D by
 * tools/ai/ace_viewer.html): game directory logs/radaraddon/ace_&lt;time&gt;.ndjson, opened on the first ace of a session, one JSON
 * object per line.
 * <pre>
 * {"k":"fly","t":tick,"ship":id,"s":"taov"|figure,"ft":0..1,"p":[x,y,z],"v":[m/s],"n":[nose],"w":[right wing],"agl":m,
 *  "f":[foe x,y,z],"fv":[foe m/s],"fk":"player"|"vs","fl":foe name,"boost":bool}      every SAMPLE ticks between figures, FIGURE_SAMPLE in one
 * {"k":"ev","t":tick,"ship":id,"msg":"start cobra …"}                      figure start / end / pull-out
 * </pre>
 * Top-level class.
 */
final class AceTrace {
	private AceTrace() {}

	static final int SAMPLE = 5, FIGURE_SAMPLE = 2, FLUSH = 40;
	private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

	private static BufferedWriter writer;
	private static boolean failed;
	private static int unflushed;

	/** state: taov (TAOV's AI flies) or the figure's name with ft its progress (-1 between figures); foe null when none in range. */
	static void fly(ServerLevel l, long sid, String state, double ft, Vec3 pos, Vec3 vel, Vec3 nose, Vec3 wing, double agl, Object foe,
			Vec3 fp, Vec3 fv, boolean boost) {
		StringBuilder b = new StringBuilder(320);
		b.append("{\"k\":\"fly\",\"t\":").append(l.getGameTime()).append(",\"ship\":").append(sid).append(",\"s\":\"").append(state).append('"');
		if (ft >= 0) b.append(",\"ft\":").append(f3(ft));
		b.append(",\"p\":").append(v(pos, false)).append(",\"v\":").append(v(vel, false)).append(",\"n\":").append(v(nose, true))
				.append(",\"w\":").append(v(wing, true)).append(",\"agl\":").append(f1(agl));
		if (fp != null) {
			b.append(",\"f\":").append(v(fp, false)).append(",\"fk\":\"").append(AcePilot.foeKind(foe)).append('"');
			String fl = AcePilot.foeLabel(l, foe);
			if (!fl.isEmpty()) b.append(",\"fl\":\"").append(fl.replace("\\", "").replace("\"", "'")).append('"');
			if (fv != null) b.append(",\"fv\":").append(v(fv, false));
		}
		b.append(",\"boost\":").append(boost).append('}');
		write(l, b.toString());
	}

	static void event(ServerLevel l, long sid, String what) {
		write(l, "{\"k\":\"ev\",\"t\":" + l.getGameTime() + ",\"ship\":" + sid + ",\"msg\":\"" + what.replace("\\", "\\\\").replace("\"", "'") + "\"}");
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
			Path file = dir.resolve("ace_" + LocalDateTime.now().format(FILE_TS) + ".ndjson");
			writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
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

	private static String v(Vec3 p, boolean unit) {
		if (p == null) return "null";
		return unit ? "[" + f3(p.x) + "," + f3(p.y) + "," + f3(p.z) + "]" : "[" + f1(p.x) + "," + f1(p.y) + "," + f1(p.z) + "]";
	}

	private static String f1(double x) {
		return Double.isFinite(x) ? String.format(Locale.ROOT, "%.1f", x) : "0";
	}

	private static String f3(double x) {
		return Double.isFinite(x) ? String.format(Locale.ROOT, "%.3f", x) : "0";
	}
}
