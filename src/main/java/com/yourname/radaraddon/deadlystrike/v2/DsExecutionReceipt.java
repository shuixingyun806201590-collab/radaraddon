package com.yourname.radaraddon.deadlystrike.v2;

public final class DsExecutionReceipt {
	public final String proposalId;
	public final DsReceiptKind kind;
	public final int consumed;
	public final String reason;

	public DsExecutionReceipt(String proposalId, DsReceiptKind kind, int consumed, String reason) {
		this.proposalId = proposalId;
		this.kind = kind;
		this.consumed = consumed;
		this.reason = reason == null ? "" : reason;
	}

	public static DsExecutionReceipt fired(DsActionProposal p, int n) {
		return new DsExecutionReceipt(p == null ? "" : p.proposalId, n > 0 ? DsReceiptKind.FIRED : DsReceiptKind.FAILED, n, "");
	}

	public static DsExecutionReceipt accepted(DsActionProposal p) {
		return new DsExecutionReceipt(p == null ? "" : p.proposalId, DsReceiptKind.ACCEPTED, 0, "");
	}

	public static DsExecutionReceipt blocked(DsActionProposal p, String why) {
		return new DsExecutionReceipt(p == null ? "" : p.proposalId, DsReceiptKind.BLOCKED, 0, why);
	}
}
