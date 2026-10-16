package com.yourname.radaraddon.destruction;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** pos → cells for one dimension. blockChanged looks here instead of every job. */
final class DestructionCellIndex {
	private final Map<String, Long2ObjectOpenHashMap<List<Hit>>> byDim = new HashMap<>();

	boolean isEmpty() {
		return byDim.isEmpty();
	}

	void add(String dimension, long position, DestructionCell cell, WeaponDestructionService service) {
		if (dimension == null || cell == null || service == null) return;
		Long2ObjectOpenHashMap<List<Hit>> map = byDim.computeIfAbsent(dimension, k -> new Long2ObjectOpenHashMap<>());
		List<Hit> list = map.get(position);
		if (list == null) {
			list = new ArrayList<>(1);
			map.put(position, list);
		}
		list.add(new Hit(cell, service));
	}

	List<Hit> at(String dimension, long position) {
		Long2ObjectOpenHashMap<List<Hit>> map = byDim.get(dimension);
		return map == null ? null : map.get(position);
	}

	void remove(DestructionJob job) {
		if (job == null) return;
		for (DestructionCell cell : job.cells.values()) {
			Long2ObjectOpenHashMap<List<Hit>> map = byDim.get(cell.ref.dimension());
			if (map == null) continue;
			List<Hit> list = map.get(cell.ref.position());
			if (list == null) continue;
			list.removeIf(hit -> hit.cell == cell);
			if (list.isEmpty()) map.remove(cell.ref.position());
			if (map.isEmpty()) byDim.remove(cell.ref.dimension());
		}
	}

	/** Drop a failed job from the cell index, the live queue, and the open-contact map. */
	void drop(DestructionJob job, java.util.Collection<DestructionJob> jobs, Map<DamageCellRef, DestructionJob> contacts) {
		remove(job);
		if (jobs != null) jobs.remove(job);
		if (contacts != null) contacts.values().remove(job);
	}

	void clear() {
		byDim.clear();
	}

	static final class Hit {
		final DestructionCell cell;
		final WeaponDestructionService service;

		Hit(DestructionCell cell, WeaponDestructionService service) {
			this.cell = cell;
			this.service = service;
		}
	}
}
