package com.radarprobe;

import java.util.Locale;

/** Minimal JSON object builder (no dependency): one probe line. */
public final class Json {
	private final StringBuilder b = new StringBuilder(256).append('{');
	private boolean first = true;

	public static Json of(String event) {
		return new Json().s("ev", event);
	}

	private Json key(String k) {
		if (!first) b.append(',');
		first = false;
		b.append('"').append(k).append("\":");
		return this;
	}

	public Json s(String k, String v) {
		key(k);
		quote(b, v);
		return this;
	}

	/** JSON string literal of {@code v} ("null" for null). */
	public static String quote(String v) {
		StringBuilder out = new StringBuilder();
		quote(out, v);
		return out.toString();
	}

	private static void quote(StringBuilder b, String v) {
		if (v == null) {
			b.append("null");
			return;
		}
		b.append('"');
		for (int i = 0; i < v.length(); i++) {
			char c = v.charAt(i);
			switch (c) {
				case '"' -> b.append("\\\"");
				case '\\' -> b.append("\\\\");
				case '\n' -> b.append("\\n");
				case '\r' -> b.append("\\r");
				case '\t' -> b.append("\\t");
				default -> {
					if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
					else b.append(c);
				}
			}
		}
		b.append('"');
	}

	public Json n(String k, long v) {
		key(k).b.append(v);
		return this;
	}

	public Json d(String k, double v) {
		key(k);
		if (Double.isFinite(v)) b.append(String.format(Locale.ROOT, "%.3f", v));
		else b.append("null");
		return this;
	}

	public Json bool(String k, boolean v) {
		key(k).b.append(v);
		return this;
	}

	public Json xyz(String k, double x, double y, double z) {
		key(k).b.append('[');
		b.append(Double.isFinite(x) ? String.format(Locale.ROOT, "%.2f", x) : "null").append(',');
		b.append(Double.isFinite(y) ? String.format(Locale.ROOT, "%.2f", y) : "null").append(',');
		b.append(Double.isFinite(z) ? String.format(Locale.ROOT, "%.2f", z) : "null").append(']');
		return this;
	}

	/** Raw JSON value (already well-formed). */
	public Json raw(String k, String json) {
		key(k).b.append(json == null ? "null" : json);
		return this;
	}

	@Override
	public String toString() {
		return b.toString() + '}';
	}
}
