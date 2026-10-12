package com.yourname.radaraddon.bread.procedures;

/**
 * MCreator {@code convert(String)}。必须独立顶层类，禁止 Procedure 匿名 {@code $1}。
 */
public final class McreatorParse {
	private McreatorParse() {}

	public static double asDouble(String s) {
		if (s == null) return 0;
		try {
			return Double.parseDouble(s.trim());
		} catch (Exception ignored) {
			return 0;
		}
	}
}
