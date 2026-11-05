package com.yourname.radaraddon.crane.rig;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * RIG-1: one row of a crane base's part table - the part entity's UUID, its parent row, the joint (CraneRigLayout kind,
 * joint cell and cut face, axis, slide limit) and its pivot, both relative to the base; RIG-2 adds the luff "up" sign
 * (key {@code Up}, +1 when missing). Saved under the base's {@code CraneRigParts} and sent in its update packet.
 * Immutable. Top-level class.
 */
public final class CraneRigPart {

	public final UUID id;
	public final int parent;
	public final int kind;
	public final BlockPos jointRel;
	public final int cut;
	public final BlockPos pivotRel;
	public final int axis;
	public final int maxSlide;
	/** RIG-2: +1 when a positive luff turn about +axis raises the boom (CraneRigKinematics.luffUpSign), -1 otherwise. */
	public final int up;
	/** GAN-1: a trolley's farthest travel back (against cut); 0 for every other kind. Saved as "Back" (appended). */
	public final int back;

	public CraneRigPart(UUID id, int parent, int kind, BlockPos jointRel, int cut, BlockPos pivotRel, int axis, int maxSlide,
			int up) {
		this(id, parent, kind, jointRel, cut, pivotRel, axis, maxSlide, up, 0);
	}

	public CraneRigPart(UUID id, int parent, int kind, BlockPos jointRel, int cut, BlockPos pivotRel, int axis, int maxSlide,
			int up, int back) {
		this.id = id;
		this.parent = parent;
		this.kind = kind;
		this.jointRel = jointRel.immutable();
		this.cut = cut;
		this.pivotRel = pivotRel.immutable();
		this.axis = axis;
		this.maxSlide = maxSlide;
		this.up = up < 0 ? -1 : 1;
		this.back = Math.max(0, back);
	}

	/** The kinematics row of this part. */
	public CraneRigKinematics.Row row() {
		return new CraneRigKinematics.Row(kind, parent, new int[] {jointRel.getX(), jointRel.getY(), jointRel.getZ()}, cut,
				new int[] {pivotRel.getX(), pivotRel.getY(), pivotRel.getZ()}, axis, up);
	}

	public static CraneRigKinematics.Row[] rows(java.util.List<CraneRigPart> parts) {
		CraneRigKinematics.Row[] out = new CraneRigKinematics.Row[parts.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = parts.get(i).row();
		}
		return out;
	}

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putUUID("Id", id);
		t.putInt("Parent", parent);
		t.putInt("Kind", kind);
		t.putLong("Joint", jointRel.asLong());
		t.putInt("Cut", cut);
		t.putLong("Pivot", pivotRel.asLong());
		t.putInt("Axis", axis);
		t.putInt("Slide", maxSlide);
		t.putInt("Up", up);
		if (back != 0) {
			t.putInt("Back", back);
		}
		return t;
	}

	public static CraneRigPart load(CompoundTag t) {
		if (!t.contains("Up", Tag.TAG_INT) && t.getInt("Kind") == CraneRigLayout.LUFF) {
			CraneRigSpike.warnOnce("crane rig part saved before RIG-2 (no luff up sign): taken as +1");
		}
		return new CraneRigPart(t.getUUID("Id"), t.getInt("Parent"), t.getInt("Kind"), BlockPos.of(t.getLong("Joint")),
				t.getInt("Cut"), BlockPos.of(t.getLong("Pivot")), t.getInt("Axis"), t.getInt("Slide"),
				t.contains("Up", Tag.TAG_INT) ? t.getInt("Up") : 1, t.getInt("Back"));
	}

	public static ListTag saveAll(List<CraneRigPart> parts) {
		ListTag l = new ListTag();
		for (CraneRigPart p : parts) {
			l.add(p.save());
		}
		return l;
	}

	public static List<CraneRigPart> loadAll(ListTag l) {
		List<CraneRigPart> out = new ArrayList<>();
		for (int i = 0; i < l.size() && out.size() < CraneRigLayout.MAX_PARTS; i++) {
			CompoundTag t = l.getCompound(i);
			if (t.hasUUID("Id")) {
				out.add(load(t));
			}
		}
		return out;
	}

	static boolean isList(CompoundTag tag, String key) {
		return tag.contains(key, Tag.TAG_LIST);
	}
}
