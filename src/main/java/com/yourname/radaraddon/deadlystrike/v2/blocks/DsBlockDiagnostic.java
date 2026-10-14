package com.yourname.radaraddon.deadlystrike.v2.blocks;

/** Points at one block with a sentence the player can act on. Errors block saving; warnings only explain. */
public final class DsBlockDiagnostic {
	public final String blockId;
	public final String code;
	public final String message;
	public final boolean error;

	DsBlockDiagnostic(String blockId, String code, String message, boolean error) {
		this.blockId = blockId == null ? "" : blockId;
		this.code = code;
		this.message = message;
		this.error = error;
	}

	@Override
	public String toString() {
		return (error ? "错误 " : "提示 ") + code + " @" + blockId + ": " + message;
	}
}
