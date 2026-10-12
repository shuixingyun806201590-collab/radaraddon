package com.yourname.radaraddon.deadlystrike;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** 调试会话 7be50b。只追加一行 NDJSON。 */
public final class DsNdjson {

	private static final Path FILE = Path.of("D:/5/debug-7be50b.log");

	private DsNdjson() {
	}

	public static void log(String hypothesisId, String location, String message, String dataJson) {
		// #region agent log
		try {
			String line = "{\"sessionId\":\"7be50b\",\"runId\":\"pre\",\"hypothesisId\":\""
					+ hypothesisId + "\",\"location\":\"" + location + "\",\"message\":\""
					+ esc(message) + "\",\"data\":" + (dataJson == null ? "{}" : dataJson)
					+ ",\"timestamp\":" + System.currentTimeMillis() + "}\n";
			synchronized (DsNdjson.class) {
				Files.writeString(FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			}
		} catch (Throwable ignored) {
		}
		// #endregion
	}

	private static String esc(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\\", "\\\\").replace("\"", "\\\"");
	}
}
