package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.List;

/** Recursive descent over codec tokens with explicit depth and block budgets. */
final class DsBlockParser {
	final List<String> tokens;
	int pos = 1;
	int blocks;

	DsBlockParser(List<String> tokens) {
		this.tokens = tokens;
	}

	String next() {
		return pos < tokens.size() ? tokens.get(pos++) : null;
	}

	String peek() {
		return pos < tokens.size() ? tokens.get(pos) : null;
	}

	List<DsBlock> list(int depth) {
		if (depth > DsBlockCodec.MAX_PARSE_DEPTH || !"[".equals(next())) return null;
		List<DsBlock> out = new ArrayList<>();
		while (true) {
			String t = peek();
			if (t == null) return null;
			if ("]".equals(t)) {
				pos++;
				return out;
			}
			DsBlock b = block(depth + 1);
			if (b == null) return null;
			out.add(b);
		}
	}

	DsBlock block(int depth) {
		if (depth > DsBlockCodec.MAX_PARSE_DEPTH || ++blocks > DsBlockCodec.MAX_BLOCKS || !"(".equals(next())) return null;
		String head = next();
		if (head == null) return null;
		int hash = head.indexOf('#');
		if (hash <= 0 || hash != head.lastIndexOf('#')) return null;
		String type = head.substring(0, hash), id = head.substring(hash + 1);
		if (!DsBlockCodec.validType(type) || !DsBlockCodec.validId(id)) return null;
		DsBlock b = new DsBlock(id, type);
		while (true) {
			String t = peek();
			if (t == null) return null;
			if (")".equals(t)) {
				pos++;
				return b;
			}
			pos++;
			if (t.startsWith(":")) {
				String slot = t.substring(1);
				if (!DsBlockCodec.validName(slot) || b.conditions.containsKey(slot) || b.bodies.containsKey(slot)) return null;
				String open = peek();
				if ("(".equals(open)) {
					DsBlock c = block(depth + 1);
					if (c == null) return null;
					b.conditions.put(slot, c);
				} else if ("[".equals(open)) {
					List<DsBlock> body = list(depth + 1);
					if (body == null) return null;
					b.bodies.put(slot, body);
				} else {
					return null;
				}
			} else {
				int eq = t.indexOf('=');
				if (eq <= 0 || eq != t.lastIndexOf('=')) return null;
				String key = t.substring(0, eq), value = t.substring(eq + 1);
				if (!DsBlockCodec.validName(key) || value.isEmpty() || value.indexOf(':') >= 0 || value.indexOf('#') >= 0
						|| b.params.containsKey(key)) return null;
				b.params.put(key, value);
			}
		}
	}
}
