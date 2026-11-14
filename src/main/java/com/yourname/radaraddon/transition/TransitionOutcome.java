package com.yourname.radaraddon.transition;

import java.util.List;

/**
 * CVBG-RAIL-1: what one install / release transaction did. {@link Status#REFUSED} means nothing in the world was
 * changed; {@link Status#ROLLED_BACK} means something was changed and put back (ledger checked); the two failure
 * statuses are logged as errors by {@link TransitionSteps}. Top-level class.
 */
public final class TransitionOutcome {

	public enum Status {
		OK,
		/** Refused before anything changed. */
		REFUSED,
		/** Changed, failed, put back; the ledger of the put-back state equals the one before. */
		ROLLED_BACK,
		/** Put back, but the ledger differs (logged with the diff). */
		ROLLBACK_MISMATCH,
		/** Putting back failed; the structure was kept in one place (the carriage) - logged. */
		ROLLBACK_FAILED
	}

	public final Status status;
	public final List<ShipEligibility.Refusal> refusals;
	public final String detail;

	private TransitionOutcome(Status status, List<ShipEligibility.Refusal> refusals, String detail) {
		this.status = status;
		this.refusals = refusals;
		this.detail = detail == null ? "" : detail;
	}

	public static TransitionOutcome ok() {
		return new TransitionOutcome(Status.OK, List.of(), "");
	}

	public static TransitionOutcome refused(List<ShipEligibility.Refusal> r) {
		return new TransitionOutcome(Status.REFUSED, List.copyOf(r), "");
	}

	public static TransitionOutcome refused(ShipEligibility.Reason r) {
		return refused(List.of(new ShipEligibility.Refusal(r, r.text)));
	}

	static TransitionOutcome of(Status s, String detail) {
		return new TransitionOutcome(s, List.of(), detail);
	}

	public boolean isOk() {
		return status == Status.OK;
	}

	/** The text a player sees. */
	public String message() {
		switch (status) {
			case OK:
				return "";
			case REFUSED: {
				StringBuilder sb = new StringBuilder();
				for (ShipEligibility.Refusal r : refusals) {
					if (sb.length() > 0) {
						sb.append("；");
					}
					sb.append(r.text());
				}
				return sb.toString();
			}
			case ROLLED_BACK:
				return "切换失败，已复原（" + detail + "）";
			default:
				return "切换失败且复原不完整，已记录日志，请管理员检查（" + detail + "）";
		}
	}

	@Override
	public String toString() {
		return status + (detail.isEmpty() ? "" : " " + detail) + (refusals.isEmpty() ? "" : " " + refusals);
	}
}
