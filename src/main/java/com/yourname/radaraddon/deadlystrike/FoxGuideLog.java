package com.yourname.radaraddon.deadlystrike;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** FOX 机动/尾烟探针。顶层类。 */
public final class FoxGuideLog {

	private FoxGuideLog() {
	}

	public static void emit(String hypothesisId, String location, String message, String dataJson) {
		try {
			String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"" + hypothesisId
					+ "\",\"location\":\"" + location + "\",\"message\":\"" + message
					+ "\",\"data\":" + dataJson + ",\"timestamp\":" + System.currentTimeMillis()
					+ ",\"runId\":\"fox-maneuver\"}\n";
			if (com.yourname.radaraddon.debug.DebugProbe.ON) Files.write(Path.of("D:/5/debug-a1aecd.log"), line.getBytes(StandardCharsets.UTF_8),
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}
}
