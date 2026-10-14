package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.Map;

/** Compiled condition. Three-valued: TRUE, FALSE or null (unknown); only TRUE passes a gate. */
public final class DsBlockCond {
	static final int FLAG = 1, LESS = 2, GREATER = 3, VAR_LESS = 4, VAR_GREATER = 5, AND = 6, OR = 7, NOT = 8;

	final int kind;
	final String key;
	final double value;
	final DsBlockCond a;
	final DsBlockCond b;

	DsBlockCond(int kind, String key, double value, DsBlockCond a, DsBlockCond b) {
		this.kind = kind;
		this.key = key;
		this.value = value;
		this.a = a;
		this.b = b;
	}

	Boolean eval(DsBlockSense sense, Map<String, Double> vars) {
		switch (kind) {
			case FLAG:
				return sense.flag(key);
			case LESS: {
				double v = sense.value(key);
				return Double.isFinite(v) ? v < value : null;
			}
			case GREATER: {
				double v = sense.value(key);
				return Double.isFinite(v) ? v > value : null;
			}
			case VAR_LESS:
				return vars.getOrDefault(key, 0.0) < value;
			case VAR_GREATER:
				return vars.getOrDefault(key, 0.0) > value;
			case AND: {
				Boolean x = a.eval(sense, vars), y = b.eval(sense, vars);
				if (Boolean.FALSE.equals(x) || Boolean.FALSE.equals(y)) return false;
				return x == null || y == null ? null : true;
			}
			case OR: {
				Boolean x = a.eval(sense, vars), y = b.eval(sense, vars);
				if (Boolean.TRUE.equals(x) || Boolean.TRUE.equals(y)) return true;
				return x == null || y == null ? null : false;
			}
			case NOT: {
				Boolean x = a.eval(sense, vars);
				return x == null ? null : !x;
			}
			default:
				return null;
		}
	}
}
