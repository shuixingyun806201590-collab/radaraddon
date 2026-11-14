package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * CVBG-RAIL-1 §3.7 (TK-016 8d/8e): the conservation fingerprint of one structure while it moves between a VS ship's
 * shipyard cells and a rail carriage. Plain Java - the game side (TransitionPortImpl) feeds it block-state strings,
 * BE NBT as a {@link Map} tree ({@link NbtTree}) and item / fluid counts read from each side's own truth source.
 * <ul>
 *   <li>① blocks: the full block-state string (every property, WATERLOGGED included), as a multiset;</li>
 *   <li>② a block entity without mounted storage: its NBT without {@link #POS_KEYS} and the kinetic keys
 *       {@link #KINETIC_KEYS} (top level), keys sorted, as a multiset;</li>
 *   <li>③ a block entity with mounted storage: only its items / fluids (its NBT is not compared - the live handler is
 *       the truth while the structure rides the rail), summed by (id + tag without Count);</li>
 *   <li>④ the number of glue boxes.</li>
 * </ul>
 * Any difference is a mismatch. Top-level class.
 */
public final class TransitionLedger {

	/** Position keys a block entity writes; never compared (the cells move). */
	public static final Set<String> POS_KEYS = Set.of("x", "y", "z");
	/** Create kinetic identity keys: stripped on capture and redeploy (CreateKineticRedeploy), never compared. */
	public static final Set<String> KINETIC_KEYS = Set.of("Speed", "Network", "Source", "Overstressed", "OverStressed",
			"Stress", "Capacity", "NeedsSpeedUpdate", "AddedStress", "AddedCapacity");

	private final TreeMap<String, Long> blocks = new TreeMap<>();
	private final TreeMap<String, Long> beNbt = new TreeMap<>();
	private final TreeMap<String, Long> items = new TreeMap<>();
	private final TreeMap<String, Long> fluids = new TreeMap<>();
	private long glue;

	public TransitionLedger block(String state) {
		add(blocks, state, 1L);
		return this;
	}

	/** A block entity without mounted storage: its NBT tree (as {@link NbtTree} reads it). */
	public TransitionLedger blockEntity(Map<String, Object> nbt) {
		add(beNbt, canonical(normalize(nbt)), 1L);
		return this;
	}

	/** {@code count} of one item kind; {@code key} = item id + canonical tag without Count. Zero counts are ignored. */
	public TransitionLedger item(String key, long count) {
		if (count != 0L) {
			add(items, key, count);
		}
		return this;
	}

	/** {@code amount} (mB) of one fluid kind; {@code key} = fluid id + canonical tag. Zero amounts are ignored. */
	public TransitionLedger fluid(String key, long amount) {
		if (amount != 0L) {
			add(fluids, key, amount);
		}
		return this;
	}

	public TransitionLedger glue(int boxes) {
		glue += boxes;
		return this;
	}

	public long blockCount() {
		long n = 0L;
		for (long c : blocks.values()) {
			n += c;
		}
		return n;
	}

	public long itemCount() {
		long n = 0L;
		for (long c : items.values()) {
			n += c;
		}
		return n;
	}

	/** Human-readable differences (empty: equal). */
	public List<String> diff(TransitionLedger o) {
		List<String> out = new ArrayList<>();
		diff("block", blocks, o.blocks, out);
		diff("be", beNbt, o.beNbt, out);
		diff("item", items, o.items, out);
		diff("fluid", fluids, o.fluids, out);
		if (glue != o.glue) {
			out.add("glue " + glue + " -> " + o.glue);
		}
		return out;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof TransitionLedger o && blocks.equals(o.blocks) && beNbt.equals(o.beNbt)
				&& items.equals(o.items) && fluids.equals(o.fluids) && glue == o.glue;
	}

	@Override
	public int hashCode() {
		return ((blocks.hashCode() * 31 + beNbt.hashCode()) * 31 + items.hashCode()) * 31 + fluids.hashCode()
				+ Long.hashCode(glue);
	}

	@Override
	public String toString() {
		return "Ledger[blocks=" + blockCount() + ", be=" + beNbt.size() + ", items=" + itemCount() + ", fluids="
				+ fluids.size() + ", glue=" + glue + "]";
	}

	// ---- NBT canonical form --------------------------------------------------------------------------------------------

	/** A copy of {@code nbt} without the top-level position and kinetic keys. */
	public static Map<String, Object> normalize(Map<String, Object> nbt) {
		TreeMap<String, Object> out = new TreeMap<>();
		if (nbt == null) {
			return out;
		}
		for (Map.Entry<String, Object> e : nbt.entrySet()) {
			if (POS_KEYS.contains(e.getKey()) || KINETIC_KEYS.contains(e.getKey())) {
				continue;
			}
			out.put(e.getKey(), e.getValue());
		}
		return out;
	}

	/** Deterministic text of an NBT tree: compounds with sorted keys, lists in order, typed scalars. */
	@SuppressWarnings("unchecked")
	public static String canonical(Object v) {
		StringBuilder sb = new StringBuilder();
		write(v, sb);
		return sb.toString();
	}

	@SuppressWarnings("unchecked")
	private static void write(Object v, StringBuilder sb) {
		if (v instanceof Map<?, ?> m) {
			sb.append('{');
			List<String> keys = new ArrayList<>();
			for (Object k : m.keySet()) {
				keys.add(String.valueOf(k));
			}
			Collections.sort(keys);
			boolean first = true;
			for (String k : keys) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				sb.append(k).append(':');
				write(((Map<String, Object>) m).get(k), sb);
			}
			sb.append('}');
		} else if (v instanceof List<?> l) {
			sb.append('[');
			for (int i = 0; i < l.size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				write(l.get(i), sb);
			}
			sb.append(']');
		} else if (v instanceof int[] a) {
			sb.append("I").append(java.util.Arrays.toString(a));
		} else if (v instanceof long[] a) {
			sb.append("L").append(java.util.Arrays.toString(a));
		} else if (v instanceof byte[] a) {
			sb.append("B").append(java.util.Arrays.toString(a));
		} else if (v instanceof String str) {
			sb.append('"').append(str.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
		} else if (v == null) {
			sb.append("null");
		} else {
			// typed scalars: Byte 1b, Short 1s, Integer 1, Long 1L, Float 1.0f, Double 1.0d
			sb.append(v).append(suffix(v));
		}
	}

	private static String suffix(Object v) {
		if (v instanceof Byte) {
			return "b";
		}
		if (v instanceof Short) {
			return "s";
		}
		if (v instanceof Long) {
			return "L";
		}
		if (v instanceof Float) {
			return "f";
		}
		if (v instanceof Double) {
			return "d";
		}
		return "";
	}

	private static void add(TreeMap<String, Long> m, String k, long n) {
		long v = m.getOrDefault(k, 0L) + n;
		if (v == 0L) {
			m.remove(k);
		} else {
			m.put(k, v);
		}
	}

	private static void diff(String what, TreeMap<String, Long> a, TreeMap<String, Long> b, List<String> out) {
		TreeMap<String, Long> keys = new TreeMap<>(a);
		keys.putAll(b);
		for (String k : keys.keySet()) {
			long x = a.getOrDefault(k, 0L), y = b.getOrDefault(k, 0L);
			if (x != y) {
				out.add(what + " " + k + ": " + x + " -> " + y);
			}
		}
	}
}
