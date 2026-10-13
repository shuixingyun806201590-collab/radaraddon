package com.yourname.radaraddon.deadlystrike.v2;

public final class DsAssetResult {
	public final String code;
	public final DsAiAsset asset;
	public final String requestId;

	public DsAssetResult(String code, DsAiAsset asset, String requestId) {
		this.code = code;
		this.asset = asset;
		this.requestId = requestId == null ? "" : requestId;
	}

	public boolean ok() {
		return "OK".equals(code);
	}
}
