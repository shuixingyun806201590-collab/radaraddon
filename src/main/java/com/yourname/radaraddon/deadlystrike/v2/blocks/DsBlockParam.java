package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.List;

/** Field schema: key, unit shown to the player, bounds and default. */
public final class DsBlockParam {
	public final String key;
	public final DsBlockParamKind kind;
	public final String label;
	public final String unit;
	public final double min;
	public final double max;
	public final String defaultValue;
	public final List<String> choices;
	public final List<String> choiceLabels;

	private DsBlockParam(String key, DsBlockParamKind kind, String label, String unit, double min, double max,
			String defaultValue, List<String> choices, List<String> choiceLabels) {
		this.key = key;
		this.kind = kind;
		this.label = label;
		this.unit = unit;
		this.min = min;
		this.max = max;
		this.defaultValue = defaultValue;
		this.choices = List.copyOf(choices);
		this.choiceLabels = List.copyOf(choiceLabels);
	}

	public static DsBlockParam number(String key, String label, String unit, double min, double max, double def) {
		return new DsBlockParam(key, DsBlockParamKind.NUMBER, label, unit, min, max, DsBlockCodec.number(def), List.of(), List.of());
	}

	/** {@code options} alternates value and label: "AIR","空中目标","GROUND","地面目标". */
	public static DsBlockParam choice(String key, String label, String... options) {
		List<String> values = new java.util.ArrayList<>();
		List<String> labels = new java.util.ArrayList<>();
		for (int i = 0; i + 1 < options.length; i += 2) {
			values.add(options[i]);
			labels.add(options[i + 1]);
		}
		return new DsBlockParam(key, DsBlockParamKind.CHOICE, label, "", 0, 0, values.get(0), values, labels);
	}

	public static DsBlockParam variable(String key, String label) {
		return new DsBlockParam(key, DsBlockParamKind.VARIABLE, label, "", 0, 0, "a", List.of(), List.of());
	}

	/** Null when valid, otherwise a sentence the player can act on. */
	public String problem(String value) {
		if (value == null || value.isEmpty()) return label + "没有填写";
		switch (kind) {
			case NUMBER -> {
				double v;
				try {
					v = Double.parseDouble(value);
				} catch (NumberFormatException ex) {
					return label + "要填数字";
				}
				if (!Double.isFinite(v) || v < min || v > max) {
					return label + "要在 " + DsBlockCodec.number(min) + " 到 " + DsBlockCodec.number(max) + unit + " 之间";
				}
				return null;
			}
			case CHOICE -> {
				return choices.contains(value) ? null : label + "不是可选的值";
			}
			default -> {
				return DsBlockCodec.validName(value) ? null : label + "只能用小写字母、数字和下划线，最多16个";
			}
		}
	}
}
