package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Flat TAOV vehicle array. Identity is namespace plus name.
 * A rewrite keeps unknown fields and does not rebuild a different namespace's row.
 * Malformed text returns null so the caller does not replace the file.
 */
public final class DsTaovPoolJson {

	private DsTaovPoolJson() {}

	public static String upsert(String previous, String namespace, String name, String vehicleType) {
		if (namespace == null || namespace.isBlank() || name == null || name.isBlank() || vehicleType == null) {
			return null;
		}
		List<Map<String, String>> rows;
		if (previous == null || previous.isBlank()) {
			rows = new ArrayList<>();
		} else {
			rows = parse(previous);
			if (rows == null) {
				return null;
			}
		}
		boolean found = false;
		for (Map<String, String> row : rows) {
			if (namespace.equals(textOf(row.get("namespace"))) && name.equals(textOf(row.get("name")))) {
				row.put("vehicleType", quote(vehicleType));
				found = true;
			}
		}
		if (!found) {
			Map<String, String> row = new LinkedHashMap<>();
			row.put("namespace", quote(namespace));
			row.put("name", quote(name));
			row.put("vehicleType", quote(vehicleType));
			row.put("strengthReference", "30");
			row.put("profession", quote("taov_core:default"));
			row.put("weight", "1");
			row.put("generateDistance", "150");
			rows.add(row);
		}
		return render(rows);
	}

	private static String quote(String raw) {
		return '"' + escape(raw) + '"';
	}

	private static String textOf(String token) {
		if (token == null || token.length() < 2 || token.charAt(0) != '"') {
			return token;
		}
		StringBuilder body = new StringBuilder();
		for (int i = 1; i < token.length() - 1; i++) {
			char c = token.charAt(i);
			if (c == '\\' && i + 1 < token.length() - 1) {
				body.append(token.charAt(++i));
			} else {
				body.append(c);
			}
		}
		return body.toString();
	}

	static List<Map<String, String>> parse(String text) {
		Parser parser = new Parser(text);
		List<Map<String, String>> rows = parser.array();
		if (rows == null || !parser.finished()) {
			return null;
		}
		return rows;
	}

	private static String render(List<Map<String, String>> rows) {
		StringBuilder out = new StringBuilder();
		out.append("[\n");
		for (int i = 0; i < rows.size(); i++) {
			if (i > 0) {
				out.append(",\n");
			}
			out.append("  {");
			boolean first = true;
			for (Map.Entry<String, String> field : rows.get(i).entrySet()) {
				if (!first) {
					out.append(",");
				}
				first = false;
				out.append('"').append(escape(field.getKey())).append("\":");
				out.append(field.getValue());
			}
			out.append('}');
		}
		out.append("\n]\n");
		return out.toString();
	}

	private static String escape(String raw) {
		return raw.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	private static final class Parser {
		private final String text;
		private int at;

		Parser(String text) {
			this.text = text;
		}

		boolean finished() {
			skip();
			return at >= text.length();
		}

		List<Map<String, String>> array() {
			skip();
			if (!eat('[')) {
				return null;
			}
			List<Map<String, String>> rows = new ArrayList<>();
			skip();
			if (eat(']')) {
				return rows;
			}
			while (at < text.length()) {
				Map<String, String> row = object();
				if (row == null) {
					return null;
				}
				rows.add(row);
				skip();
				if (eat(']')) {
					return rows;
				}
				if (!eat(',')) {
					return null;
				}
			}
			return null;
		}

		private Map<String, String> object() {
			skip();
			if (!eat('{')) {
				return null;
			}
			Map<String, String> row = new LinkedHashMap<>();
			skip();
			if (eat('}')) {
				return row;
			}
			while (at < text.length()) {
				String key = string();
				if (key == null) {
					return null;
				}
				skip();
				if (!eat(':')) {
					return null;
				}
				String value = value();
				if (value == null) {
					return null;
				}
				row.put(key, value);
				skip();
				if (eat('}')) {
					return row;
				}
				if (!eat(',')) {
					return null;
				}
			}
			return null;
		}

		private String value() {
			skip();
			if (at >= text.length()) {
				return null;
			}
			char c = text.charAt(at);
			if (c == '"') {
				String body = string();
				return body == null ? null : '"' + escape(body) + '"';
			}
			if (c == '{' || c == '[') {
				return null;
			}
			int start = at;
			while (at < text.length()) {
				char n = text.charAt(at);
				if (n == ',' || n == '}' || n == ']' || Character.isWhitespace(n)) {
					break;
				}
				at++;
			}
			if (start == at) {
				return null;
			}
			return text.substring(start, at);
		}

		private String string() {
			skip();
			if (!eat('"')) {
				return null;
			}
			StringBuilder body = new StringBuilder();
			while (at < text.length()) {
				char c = text.charAt(at++);
				if (c == '"') {
					return body.toString();
				}
				if (c == '\\') {
					if (at >= text.length()) {
						return null;
					}
					char n = text.charAt(at++);
					body.append(switch (n) {
						case '"', '\\', '/' -> n;
						case 'n' -> '\n';
						case 't' -> '\t';
						default -> n;
					});
				} else {
					body.append(c);
				}
			}
			return null;
		}

		private void skip() {
			while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
				at++;
			}
		}

		private boolean eat(char want) {
			skip();
			if (at < text.length() && text.charAt(at) == want) {
				at++;
				return true;
			}
			return false;
		}
	}
}
