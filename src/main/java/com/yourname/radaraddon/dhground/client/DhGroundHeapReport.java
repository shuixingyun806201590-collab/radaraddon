package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.Minecraft;

import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * /radar_farmesh heap: what fills the heap, by class and by mod package. The user's 12-02 trace held 11.6 GiB of a
 * 15 GiB heap on average (peak 96 %). Uses the JVM's own class histogram (jcmd GC.class_histogram) through the
 * DiagnosticCommand bean: live objects only, so it runs one full collection first (a pause of a second or more).
 * Writes farmesh-heap-<time>.txt to the game directory; class names only, no world or player data.
 */
final class DhGroundHeapReport {
	private DhGroundHeapReport() {}

	static String write() {
		try {
			Object out = ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
				"gcClassHistogram", new Object[] {new String[0]}, new String[] {String[].class.getName()});
			String histogram = String.valueOf(out);
			Map<String, long[]> byPackage = new HashMap<>();
			long total = 0;
			for (String line : histogram.split("\\R")) {
				String[] p = line.trim().split("\\s+");
				if (p.length < 4 || !p[0].endsWith(":")) continue;
				long bytes;
				try { bytes = Long.parseLong(p[2]); } catch (NumberFormatException notRow) { continue; }
				total += bytes;
				long[] v = byPackage.computeIfAbsent(owner(p[3]), k -> new long[2]);
				v[0] += bytes; v[1]++;
			}
			final long totalBytes = total;
			Runtime rt = Runtime.getRuntime();
			StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "== live heap after a full collection: %d MiB of max %d MiB ==%n",
				total >> 20, rt.maxMemory() >> 20));
			b.append("-- by package (first three name parts; arrays and JDK types by their own name) --\n");
			byPackage.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0])).limit(60)
				.forEach(e -> b.append(String.format(Locale.ROOT, "%8d MiB %5.1f%%  %s (%d classes)%n", e.getValue()[0] >> 20,
					100.0 * e.getValue()[0] / Math.max(1, totalBytes), e.getKey(), e.getValue()[1])));
			b.append("-- top classes --\n");
			String[] lines = histogram.split("\\R");
			for (int i = 0; i < Math.min(lines.length, 83); i++) b.append(lines[i]).append('\n');
			String name = "farmesh-heap-" + System.currentTimeMillis() + ".txt";
			java.nio.file.Files.writeString(Minecraft.getInstance().gameDirectory.toPath().resolve(name), b.toString());
			return "[DhGround] live heap " + (total >> 20) + " MiB; saved " + name;
		} catch (Exception e) {
			return "[DhGround] heap report failed: " + e.getClass().getSimpleName();
		}
	}

	/** Package owner of a histogram class name: "[B" style arrays and java.* stay as is; others by three name parts. */
	static String owner(String cls) {
		if (cls.startsWith("[") || cls.startsWith("java.") || cls.startsWith("jdk.")) return cls;
		String c = cls.replaceAll("\\$.*", "");
		String[] parts = c.split("\\.");
		return parts.length <= 3 ? c : parts[0] + "." + parts[1] + "." + parts[2];
	}
}
