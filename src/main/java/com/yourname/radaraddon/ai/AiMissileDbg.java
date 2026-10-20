package com.yourname.radaraddon.ai;

/**
 * Call-site compatibility stub. Signatures stay; nothing is written to disk.
 */
public final class AiMissileDbg {

	private AiMissileDbg() {
	}

	public static void log(String hyp, String loc, String msg, String dataJson) {
	}

	public static String esc(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\\", "").replace("\"", "").replace("\n", " ");
	}
}
