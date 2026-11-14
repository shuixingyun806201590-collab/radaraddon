package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * CVBG-RAIL-1: NBT ↔ the plain {@link Map} tree the pure classes ({@link TransitionLedger}, {@link MultiblockNbt}) work
 * on. Compounds become sorted maps, lists become lists, scalars keep their Java type (byte/short/int/long/float/double/
 * String), arrays become int[] / long[] / byte[]. Both directions are exact for every tag type NBT has. Top-level class.
 */
public final class NbtTree {

	private NbtTree() {}

	public static Map<String, Object> of(CompoundTag tag) {
		TreeMap<String, Object> out = new TreeMap<>();
		if (tag == null) {
			return out;
		}
		for (String k : tag.getAllKeys()) {
			out.put(k, value(tag.get(k)));
		}
		return out;
	}

	static Object value(Tag t) {
		if (t instanceof CompoundTag c) {
			return of(c);
		}
		if (t instanceof ListTag l) {
			List<Object> out = new ArrayList<>(l.size());
			for (Tag e : l) {
				out.add(value(e));
			}
			return out;
		}
		if (t instanceof ByteTag b) return b.getAsByte();
		if (t instanceof ShortTag s) return s.getAsShort();
		if (t instanceof IntTag i) return i.getAsInt();
		if (t instanceof LongTag l) return l.getAsLong();
		if (t instanceof FloatTag f) return f.getAsFloat();
		if (t instanceof DoubleTag d) return d.getAsDouble();
		if (t instanceof StringTag s) return s.getAsString();
		if (t instanceof IntArrayTag a) return a.getAsIntArray().clone();
		if (t instanceof LongArrayTag a) return a.getAsLongArray().clone();
		if (t instanceof ByteArrayTag a) return a.getAsByteArray().clone();
		return t == null ? null : t.getAsString();
	}

	@SuppressWarnings("unchecked")
	public static CompoundTag toTag(Map<String, Object> m) {
		CompoundTag out = new CompoundTag();
		for (Map.Entry<String, Object> e : m.entrySet()) {
			Tag t = tag(e.getValue());
			if (t != null) {
				out.put(e.getKey(), t);
			}
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	static Tag tag(Object v) {
		if (v instanceof Map<?, ?> m) return toTag((Map<String, Object>) m);
		if (v instanceof List<?> l) {
			ListTag out = new ListTag();
			for (Object e : l) {
				Tag t = tag(e);
				if (t != null) out.add(t);
			}
			return out;
		}
		if (v instanceof Byte b) return ByteTag.valueOf(b);
		if (v instanceof Short s) return ShortTag.valueOf(s);
		if (v instanceof Integer i) return IntTag.valueOf(i);
		if (v instanceof Long l) return LongTag.valueOf(l);
		if (v instanceof Float f) return FloatTag.valueOf(f);
		if (v instanceof Double d) return DoubleTag.valueOf(d);
		if (v instanceof String s) return StringTag.valueOf(s);
		if (v instanceof int[] a) return new IntArrayTag(a.clone());
		if (v instanceof long[] a) return new LongArrayTag(a.clone());
		if (v instanceof byte[] a) return new ByteArrayTag(a.clone());
		return null;
	}
}
