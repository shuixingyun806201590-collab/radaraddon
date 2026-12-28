package com.yourname.radaraddon;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;

/**
 * Jar build identity. Pure Java so tests can compile it without Minecraft.
 */
public final class BuildIdentity {
	static final String FALLBACK_VERSION = "1.0.0-alpha";

	private BuildIdentity() {
	}

	public static Properties load(InputStream in) {
		Properties p = new Properties();
		p.setProperty("version", FALLBACK_VERSION);
		p.setProperty("commit", "unknown");
		p.setProperty("dirty", "true");
		if (in == null) {
			return p;
		}
		try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
			p.load(reader);
		} catch (IOException ignored) {
			p.setProperty("commit", "unknown");
			p.setProperty("dirty", "true");
			return p;
		}
		String commit = p.getProperty("commit");
		if (commit == null || commit.isBlank() || "unknown".equals(commit)) {
			p.setProperty("commit", commit == null || commit.isBlank() ? "unknown" : commit);
			p.setProperty("dirty", "true");
		}
		if (p.getProperty("version") == null || p.getProperty("version").isBlank()) {
			p.setProperty("version", FALLBACK_VERSION);
		}
		return p;
	}

	public static String line(Properties p, Map<String, String> protocols) {
		if (p == null) {
			p = load(null);
		}
		String version = text(p.getProperty("version"), FALLBACK_VERSION);
		String commit = text(p.getProperty("commit"), "unknown");
		boolean dirty = "true".equalsIgnoreCase(p.getProperty("dirty")) || "unknown".equals(commit);
		StringBuilder sb = new StringBuilder(160);
		sb.append("Early Warning ").append(version).append(" build=").append(commit);
		sb.append(" dirty=").append(dirty);
		sb.append(" protocols");
		if (protocols != null) {
			for (Map.Entry<String, String> e : protocols.entrySet()) {
				sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
			}
		}
		return sb.toString();
	}

	private static String text(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value;
	}
}
