package com.yourname.radaraddon.deadlystrike.v2;

/** Stable id plus immutable revision. Display name is not an identity. */
public final class DsAssetRef {
	public final String assetId;
	public final int revision;

	public DsAssetRef(String assetId, int revision) {
		if (assetId == null || assetId.isBlank() || assetId.length() > 192 || assetId.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c) || c == '@' || c == '|') || revision < 1) {
			throw new IllegalArgumentException("asset ref");
		}
		this.assetId = assetId;
		this.revision = revision;
	}

	public String key() {
		return assetId + "@" + revision;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof DsAssetRef r && assetId.equals(r.assetId) && revision == r.revision;
	}

	@Override
	public int hashCode() {
		return assetId.hashCode() * 31 + revision;
	}
}
