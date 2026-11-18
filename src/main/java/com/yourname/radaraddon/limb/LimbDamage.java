package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.damage.LimbDamageCore;
import com.yourname.radaraddon.limb.damage.LimbDamageEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * LIMB-4 (the art / damage session owns this file; docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md §3.1): one leg's damage
 * state, kept by its {@link LimbBaseBlockEntity} (NBT {@link #NBT}, add-only). The walk control (LIMB-3) only reads
 * {@link #usable()}: an unusable leg leaves the walk (LimbWalk#legs) and the rest stop (LimbWalk#legLost).
 * <p>
 * The rules are in {@link LimbDamageCore} (pure); this keeps them and, while the leg is broken, the saved part entities that
 * fell off ({@link #NBT_LOST}, server only: the client packet leaves them out) so a repair puts the same parts back.
 * Undamaged: nothing written (an old save without the key reads as whole). Top-level class.
 */
public final class LimbDamage {
	public static final String NBT = "LimbDamage";
	public static final String NBT_HP = "Hp", NBT_BROKEN = "Broken", NBT_LOST = "Lost";

	private final LimbDamageCore core = new LimbDamageCore();
	/** Server: the part entities past the break as saved when they fell off (in part order). */
	private final List<CompoundTag> lost = new ArrayList<>();

	/** Whether the walk may use this leg (false: broken until repaired). */
	public boolean usable() {
		return core.usable();
	}

	public LimbDamageCore core() {
		return core;
	}

	/** Server: the fallen parts' saved entities (live list). */
	public List<CompoundTag> lost() {
		return lost;
	}

	/** Writes the state into {@code tag} (nothing written while undamaged: the key is left out). */
	public void write(CompoundTag tag) {
		write(tag, false);
	}

	/** As {@link #write(CompoundTag)}; a client packet carries the points and the break, not the saved parts. */
	public void write(CompoundTag tag, boolean clientPacket) {
		if (!core.damaged()) {
			return;
		}
		ListTag hp = new ListTag();
		for (double v : core.hpArray()) {
			CompoundTag t = new CompoundTag();
			t.putDouble("V", v);
			hp.add(t);
		}
		tag.put(NBT_HP, hp);
		tag.putInt(NBT_BROKEN, core.broken());
		if (!clientPacket && !lost.isEmpty()) {
			ListTag l = new ListTag();
			l.addAll(lost);
			tag.put(NBT_LOST, l);
		}
	}

	/** Reads the state from {@code tag} (empty: undamaged). A client packet keeps the server-only list as it was. */
	public void read(CompoundTag tag) {
		if (tag == null || tag.isEmpty() || !tag.contains(NBT_HP, Tag.TAG_LIST)) {
			core.clear();
			lost.clear();
			return;
		}
		ListTag hp = tag.getList(NBT_HP, Tag.TAG_COMPOUND);
		double[] v = new double[hp.size()];
		for (int i = 0; i < v.length; i++) {
			v[i] = hp.getCompound(i).getDouble("V");
		}
		core.load(v, tag.contains(NBT_BROKEN, Tag.TAG_INT) ? tag.getInt(NBT_BROKEN) : -1);
		if (tag.contains(NBT_LOST, Tag.TAG_LIST)) {
			lost.clear();
			ListTag l = tag.getList(NBT_LOST, Tag.TAG_COMPOUND);
			for (int i = 0; i < l.size(); i++) {
				lost.add(l.getCompound(i));
			}
		}
		if (core.usable()) {
			lost.clear();
		}
	}

	/** Every tick of the base (both sides): hit registry, repair timeout, the damaged look. */
	public void tick(LimbBaseBlockEntity be) {
		LimbDamageEvents.tick(be, this);
	}

	/** Server: before the base takes the leg apart (or is broken), the fallen parts come back so their blocks do too. */
	public void restore(LimbBaseBlockEntity be) {
		LimbDamageEvents.restoreParts(be, this);
	}
}
