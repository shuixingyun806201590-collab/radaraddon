package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One placed block. The id is stable across edits so diagnostics, traces and saved cursors can point at
 * it; moving a block keeps its id.
 */
public final class DsBlock {
	public final String id;
	public final String type;
	public final Map<String, String> params = new LinkedHashMap<>();
	public final Map<String, DsBlock> conditions = new LinkedHashMap<>();
	public final Map<String, List<DsBlock>> bodies = new LinkedHashMap<>();

	public DsBlock(String id, String type) {
		this.id = id;
		this.type = type;
	}

	/** New block with every field at its default, so it is valid as soon as it is dropped. */
	public static DsBlock fresh(String id, String type) {
		DsBlock block = new DsBlock(id, type);
		DsBlockSpec spec = DsBlockCatalog.find(type);
		if (spec != null) {
			for (DsBlockParam p : spec.params) block.params.put(p.key, p.defaultValue);
			for (String slot : spec.bodySlots) block.bodies.put(slot, new ArrayList<>());
		}
		return block;
	}

	public DsBlock set(String key, String value) {
		params.put(key, value);
		return this;
	}

	public DsBlock when(String slot, DsBlock condition) {
		conditions.put(slot, condition);
		return this;
	}

	public DsBlock add(String slot, DsBlock statement) {
		bodies.computeIfAbsent(slot, k -> new ArrayList<>()).add(statement);
		return this;
	}

	public String param(String key) {
		String value = params.get(key);
		if (value != null) return value;
		DsBlockSpec spec = DsBlockCatalog.find(type);
		DsBlockParam p = spec == null ? null : spec.param(key);
		return p == null ? null : p.defaultValue;
	}
}
