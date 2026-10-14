package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

/** Complete AI asset. Revision is immutable; a new save allocates the next one. */
public final class DsAiAsset {
	public static final int SCHEMA = 2;

	public final int schema;
	public final DsAssetRef ref;
	public final String displayName;
	public final DsBrainSpec brain;
	public final List<DsAssetRef> dependencies;
	public final String raw;
	public final String kind;
	public final String hullHash;

	public DsAiAsset(int schema, DsAssetRef ref, String displayName, DsBrainSpec brain, List<DsAssetRef> dependencies, String raw) {
		this(schema, ref, displayName, brain, dependencies, raw, "PLAN", "");
	}

	public DsAiAsset(int schema, DsAssetRef ref, String displayName, DsBrainSpec brain, List<DsAssetRef> dependencies, String raw,
			String kind, String hullHash) {
		this.schema = schema;
		this.ref = ref;
		this.displayName = displayName == null ? "" : displayName;
		this.brain = brain;
		this.dependencies = List.copyOf(dependencies == null ? List.of() : dependencies);
		this.raw = raw == null ? "" : raw;
		this.kind = kind == null || kind.isBlank() ? "PLAN" : kind;
		this.hullHash = hullHash == null ? "" : hullHash;
	}

	public DsAiAsset next(DsBrainSpec brain) {
		return new DsAiAsset(schema, new DsAssetRef(ref.assetId, ref.revision + 1), displayName, brain, dependencies, "");
	}
}
