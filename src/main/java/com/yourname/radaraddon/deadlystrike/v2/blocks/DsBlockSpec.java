package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import java.util.List;

/**
 * Immutable block type. The editor renders {@link #label} as a sentence, filling {key} with fields,
 * &lt;slot&gt; with condition sockets and {slot} with statement bodies. Semantics live here too, so the
 * compiler never switches on display text.
 */
public final class DsBlockSpec {
	public final String id;
	public final DsBlockShape shape;
	public final String category;
	public final String label;
	public final String help;
	public final List<DsBlockParam> params;
	/** Condition sockets in display order. */
	public final List<String> conditionSlots;
	/** Statement bodies in display order. */
	public final List<String> bodySlots;
	/** Statement: the action this block requests; null for control blocks. */
	public final DsActionKind action;
	/** AIR, GROUND, NONE, or PARAM to read the {@code target} field. */
	public final String target;
	public final DsHoldRule hold;
	/** Condition: sense flag or value key. HAT: implicit run condition (may be null). */
	public final String senseKey;
	/** HAT default priority shown on the importance field. */
	public final int defaultPriority;

	DsBlockSpec(String id, DsBlockShape shape, String category, String label, String help, List<DsBlockParam> params,
			List<String> conditionSlots, List<String> bodySlots, DsActionKind action, String target, DsHoldRule hold,
			String senseKey, int defaultPriority) {
		this.id = id;
		this.shape = shape;
		this.category = category;
		this.label = label;
		this.help = help;
		this.params = List.copyOf(params);
		this.conditionSlots = List.copyOf(conditionSlots);
		this.bodySlots = List.copyOf(bodySlots);
		this.action = action;
		this.target = target;
		this.hold = hold;
		this.senseKey = senseKey;
		this.defaultPriority = defaultPriority;
	}

	public DsBlockParam param(String key) {
		for (DsBlockParam p : params) if (p.key.equals(key)) return p;
		return null;
	}
}
