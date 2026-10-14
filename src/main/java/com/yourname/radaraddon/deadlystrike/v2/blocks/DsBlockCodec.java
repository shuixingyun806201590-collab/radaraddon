package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Text form stored in assets and host NBT:
 * <pre>
 * B1
 * [(on_air_target#s1 priority=60) (if#b2 :cond (range_lt#b3 dist=300) :then [(nose_gun#b4)])]
 * </pre>
 * Ids and values use a small character set, so no escaping is needed. Decoding is bounded and returns null
 * for anything malformed; it never guesses.
 */
public final class DsBlockCodec {
	public static final String HEADER = "B1";
	public static final int MAX_TEXT = 64 * 1024;
	public static final int MAX_BLOCKS = 512;
	public static final int MAX_STACKS = 16;
	public static final int MAX_PARSE_DEPTH = 24;

	private DsBlockCodec() {
	}

	public static String encode(DsBlockProgram program) {
		StringBuilder out = new StringBuilder(HEADER);
		for (List<DsBlock> stack : program.stacks) {
			out.append('\n');
			list(out, stack);
		}
		return out.toString();
	}

	private static void list(StringBuilder out, List<DsBlock> blocks) {
		out.append('[');
		for (int i = 0; i < blocks.size(); i++) {
			if (i > 0) out.append(' ');
			block(out, blocks.get(i));
		}
		out.append(']');
	}

	private static void block(StringBuilder out, DsBlock b) {
		out.append('(').append(b.type).append('#').append(b.id);
		for (Map.Entry<String, String> p : b.params.entrySet()) out.append(' ').append(p.getKey()).append('=').append(p.getValue());
		for (Map.Entry<String, DsBlock> c : b.conditions.entrySet()) {
			out.append(" :").append(c.getKey()).append(' ');
			if (c.getValue() != null) block(out, c.getValue());
		}
		for (Map.Entry<String, List<DsBlock>> body : b.bodies.entrySet()) {
			out.append(" :").append(body.getKey()).append(' ');
			list(out, body.getValue());
		}
		out.append(')');
	}

	public static DsBlockProgram decode(String text) {
		if (text == null || text.length() > MAX_TEXT) return null;
		List<String> tokens = tokens(text);
		if (tokens == null || tokens.isEmpty() || !HEADER.equals(tokens.get(0))) return null;
		DsBlockParser parser = new DsBlockParser(tokens);
		DsBlockProgram program = new DsBlockProgram();
		while (parser.pos < tokens.size()) {
			if (program.stacks.size() >= MAX_STACKS) return null;
			List<DsBlock> stack = parser.list(0);
			if (stack == null) return null;
			program.stacks.add(stack);
		}
		return program;
	}

	private static List<String> tokens(String text) {
		List<String> out = new ArrayList<>();
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (Character.isWhitespace(c)) {
				i++;
			} else if (c == '(' || c == ')' || c == '[' || c == ']') {
				out.add(String.valueOf(c));
				i++;
			} else {
				int start = i;
				while (i < text.length() && !Character.isWhitespace(text.charAt(i)) && "()[]".indexOf(text.charAt(i)) < 0) {
					if (!safe(text.charAt(i))) return null;
					i++;
				}
				out.add(text.substring(start, i));
			}
		}
		return out;
	}

	private static boolean safe(char c) {
		return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-'
				|| c == '#' || c == '=' || c == ':';
	}

	public static boolean validName(String s) {
		return s != null && s.matches("[a-z][a-z0-9_]{0,15}");
	}

	static boolean validType(String s) {
		return s != null && s.matches("[a-z][a-z0-9_]{0,31}");
	}

	public static boolean validId(String s) {
		return s != null && s.matches("[A-Za-z0-9_]{1,24}");
	}

	/** Canonical number text: no exponent, no trailing zeros ("3", "0.25", "-64"). */
	public static String number(double v) {
		if (!Double.isFinite(v)) return "0";
		BigDecimal d = new BigDecimal(Double.toString(v)).stripTrailingZeros();
		if (d.scale() < 0) d = d.setScale(0);
		return d.toPlainString();
	}
}
