package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Edits one graph. Saving a selection refuses an edge that leaves the selection. */
public final class DsGraphEditor {
	private final ArrayDeque<List<DsLegacyNode>> undo = new ArrayDeque<>();
	private List<DsLegacyNode> nodes = new ArrayList<>();

	public List<DsLegacyNode> nodes() {
		return List.copyOf(nodes);
	}

	public void add(DsLegacyNode node) {
		if (node == null) {
			return;
		}
		push();
		nodes.add(node);
	}

	public boolean connect(int id, int dest, boolean alt) {
		push();
		List<DsLegacyNode> next = new ArrayList<>();
		boolean found = false;
		for (DsLegacyNode node : nodes) {
			if (node.id != id) {
				next.add(node);
				continue;
			}
			found = true;
			next.add(new DsLegacyNode(node.id, node.kind, alt ? node.next : dest, alt ? dest : node.alt, node.arg, node.arg0, node.arg1));
		}
		if (!found) {
			undo.removeLast();
			return false;
		}
		nodes = next;
		return true;
	}

	public boolean setArg(int id, float arg, int arg0, int arg1) {
		push();
		List<DsLegacyNode> next = new ArrayList<>();
		boolean found = false;
		for (DsLegacyNode node : nodes) {
			if (node.id != id) {
				next.add(node);
				continue;
			}
			found = true;
			next.add(new DsLegacyNode(node.id, node.kind, node.next, node.alt, arg, arg0, arg1));
		}
		if (!found) {
			undo.removeLast();
			return false;
		}
		nodes = next;
		return true;
	}

	public List<DsLegacyNode> excerpt(Set<Integer> ids) {
		if (ids == null || ids.isEmpty()) {
			return null;
		}
		List<DsLegacyNode> picked = new ArrayList<>();
		for (DsLegacyNode node : nodes) {
			if (!ids.contains(node.id)) {
				continue;
			}
			if ((node.next >= 0 && !ids.contains(node.next)) || (node.alt >= 0 && !ids.contains(node.alt))) {
				return null;
			}
			picked.add(node);
		}
		return picked.size() == ids.size() ? List.copyOf(picked) : null;
	}

	public boolean undo() {
		if (undo.isEmpty()) {
			return false;
		}
		nodes = undo.removeLast();
		return true;
	}

	public Map<Integer, DsLegacyNode> byId() {
		Map<Integer, DsLegacyNode> map = new LinkedHashMap<>();
		for (DsLegacyNode node : nodes) {
			map.put(node.id, node);
		}
		return map;
	}

	private void push() {
		undo.addLast(List.copyOf(nodes));
	}
}
