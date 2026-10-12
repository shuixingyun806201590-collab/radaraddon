package com.yourname.radaraddon.ai;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * xgetl 导弹船调试 NDJSON。验证通过后删除。顶层类。
 */
public final class AiMissileDbg {

	private static final Path FILE = Path.of("D:\\5\\debug-0d9172.log");

	private AiMissileDbg() {
	}

	public static void log(String hyp, String loc, String msg, String dataJson) {
		try {
			String line = "{\"sessionId\":\"0d9172\",\"runId\":\"xgetl-fix\",\"hypothesisId\":\""
					+ hyp + "\",\"location\":\"" + loc + "\",\"message\":\"" + msg
					+ "\",\"data\":" + dataJson + ",\"timestamp\":" + System.currentTimeMillis() + "}\n";
			Files.writeString(FILE, line, StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	public static String esc(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\\", "").replace("\"", "").replace("\n", " ");
	}
}
