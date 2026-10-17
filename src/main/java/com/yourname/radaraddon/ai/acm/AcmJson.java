package com.yourname.radaraddon.ai.acm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal JSON reader for the shipped WEZ table (objects, arrays, numbers, strings, true/false/null).
 * Objects become LinkedHashMap, arrays ArrayList, numbers Double. Throws IllegalArgumentException on bad input.
 * Pure, so the table loader is unit-testable without Gson.
 */
public final class AcmJson {
	private final String s;
	private int i;

	private AcmJson(String s) {
		this.s = s;
	}

	public static Object parse(String text) {
		if (text == null) throw new IllegalArgumentException("null json");
		AcmJson p = new AcmJson(text.startsWith("﻿") ? text.substring(1) : text);
		p.ws();
		Object v = p.value();
		p.ws();
		if (p.i != p.s.length()) throw new IllegalArgumentException("trailing data at " + p.i);
		return v;
	}

	private void ws() {
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
			else break;
		}
	}

	private Object value() {
		if (i >= s.length()) throw new IllegalArgumentException("eof");
		char c = s.charAt(i);
		if (c == '{') return object();
		if (c == '[') return array();
		if (c == '"') return string();
		if (s.startsWith("true", i)) {
			i += 4;
			return Boolean.TRUE;
		}
		if (s.startsWith("false", i)) {
			i += 5;
			return Boolean.FALSE;
		}
		if (s.startsWith("null", i)) {
			i += 4;
			return null;
		}
		return number();
	}

	private Map<String, Object> object() {
		Map<String, Object> m = new LinkedHashMap<>();
		i++;
		ws();
		if (peek() == '}') {
			i++;
			return m;
		}
		while (true) {
			ws();
			String k = string();
			ws();
			expect(':');
			ws();
			m.put(k, value());
			ws();
			char c = next();
			if (c == '}') return m;
			if (c != ',') throw new IllegalArgumentException("expected , or } at " + (i - 1));
		}
	}

	private List<Object> array() {
		List<Object> a = new ArrayList<>();
		i++;
		ws();
		if (peek() == ']') {
			i++;
			return a;
		}
		while (true) {
			ws();
			a.add(value());
			ws();
			char c = next();
			if (c == ']') return a;
			if (c != ',') throw new IllegalArgumentException("expected , or ] at " + (i - 1));
		}
	}

	private String string() {
		expect('"');
		StringBuilder b = new StringBuilder();
		while (true) {
			char c = next();
			if (c == '"') return b.toString();
			if (c == '\\') {
				char e = next();
				if (e == 'n') b.append('\n');
				else if (e == 't') b.append('\t');
				else if (e == 'r') b.append('\r');
				else if (e == 'b') b.append('\b');
				else if (e == 'f') b.append('\f');
				else if (e == 'u') {
					if (i + 4 > s.length()) throw new IllegalArgumentException("bad escape");
					b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
					i += 4;
				} else b.append(e);
			} else {
				b.append(c);
			}
		}
	}

	private Double number() {
		int start = i;
		while (i < s.length()) {
			char c = s.charAt(i);
			if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') i++;
			else break;
		}
		if (start == i) throw new IllegalArgumentException("unexpected char at " + i);
		try {
			return Double.valueOf(s.substring(start, i));
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("bad number at " + start);
		}
	}

	private char peek() {
		if (i >= s.length()) throw new IllegalArgumentException("eof");
		return s.charAt(i);
	}

	private char next() {
		if (i >= s.length()) throw new IllegalArgumentException("eof");
		return s.charAt(i++);
	}

	private void expect(char c) {
		if (next() != c) throw new IllegalArgumentException("expected " + c + " at " + (i - 1));
	}

	/** JSON string literal (ACM training files, tiers.json). */
	public static String quote(String v) {
		StringBuilder b = new StringBuilder("\"");
		String t = v == null ? "" : v;
		for (int k = 0; k < t.length(); k++) {
			char c = t.charAt(k);
			if (c == '"' || c == '\\') b.append('\\').append(c);
			else if (c == '\n') b.append("\\n");
			else if (c == '\r') b.append("\\r");
			else if (c == '\t') b.append("\\t");
			else if (c < 0x20) b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
			else b.append(c);
		}
		return b.append('"').toString();
	}

	/**
	 * Number text that parses back to the same double (resumed training must breed exactly what an uninterrupted
	 * run would): integers without ".0", others via Double.toString (shortest round-trip form); non-finite -&gt; 0.
	 */
	public static String num(double x) {
		if (!Double.isFinite(x)) return "0";
		if (x == Math.rint(x) && Math.abs(x) < 1.0e15) return Long.toString((long) x);
		return Double.toString(x);
	}

	/** Writes Map (string keys) / List / Number / String / Boolean / null as compact JSON. */
	public static String write(Object v) {
		StringBuilder b = new StringBuilder();
		write(b, v);
		return b.toString();
	}

	private static void write(StringBuilder b, Object v) {
		if (v == null) {
			b.append("null");
		} else if (v instanceof String) {
			b.append(quote((String) v));
		} else if (v instanceof Boolean) {
			b.append(v.toString());
		} else if (v instanceof Long || v instanceof Integer) {
			b.append(v.toString());
		} else if (v instanceof Number) {
			b.append(num(((Number) v).doubleValue()));
		} else if (v instanceof Map) {
			b.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
				if (!first) b.append(',');
				first = false;
				b.append(quote(String.valueOf(e.getKey()))).append(':');
				write(b, e.getValue());
			}
			b.append('}');
		} else if (v instanceof List) {
			b.append('[');
			boolean first = true;
			for (Object o : (List<?>) v) {
				if (!first) b.append(',');
				first = false;
				write(b, o);
			}
			b.append(']');
		} else {
			b.append(quote(v.toString()));
		}
	}
}
