package com.yourname.radaraddon.dhground;

/**
 * DH-B2-P0: when the client stops asking the server for rough ground for a while. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * Before (PL-024 B): 240 tiles asked with none answered, and nothing was asked for a minute. On a busy dedicated server
 * an answer can take seconds (the threads that work tiles out get little time): 240 asks went out in a few seconds of
 * fast flight, and the client fell silent for a minute again and again (PL-025 H2b). Now: only when asks have gone out
 * and not one answer has come for WINDOW, and then for QUIET only. The same for answers that come but have no ground in
 * them, as many as GROUNDLESS running (a world without a bottom, the End): that is the server saying there is nothing.
 */
public final class DhGroundQuiet {
	/** ns. */
	public static final long WINDOW = 10_000_000_000L, QUIET = 10_000_000_000L;
	public static final int GROUNDLESS = 240;
	/** ns: the first ask since the last answer (MIN_VALUE: none owed); until when nothing is asked. */
	private long owedSince = Long.MIN_VALUE, until = Long.MIN_VALUE, lastAsked = Long.MIN_VALUE;
	private int groundless;
	/** Times it fell silent, for the status line. */
	public long silences;

	/** Tiles were asked for now. */
	public void asked(long now) {
		if (owedSince == Long.MIN_VALUE) owedSince = now;
		lastAsked = now;
	}

	/** An answer came (any, with ground or without). */
	public void answered() {
		owedSince = Long.MIN_VALUE;
	}

	/** A tile the server answered turned out to have no ground at all; or (false) one with ground. */
	public void groundless(long now, boolean none) {
		if (!none) {
			groundless = 0;
			return;
		}
		if (++groundless >= GROUNDLESS) {
			groundless = 0;
			silence(now);
		}
	}

	/** May tiles be asked for now? */
	public boolean may(long now) {
		if (owedSince != Long.MIN_VALUE && now - owedSince >= WINDOW) {
			owedSince = Long.MIN_VALUE;
			// (AIRC review: only while it is still asking; asks left unanswered and then a long stop, and that is no reason to fall silent now)
			if (now - lastAsked < WINDOW) silence(now);
		}
		return now >= until;
	}

	public boolean quiet(long now) {
		return now < until;
	}

	private void silence(long now) {
		until = now + QUIET;
		silences++;
	}

	public void forget() {
		owedSince = until = lastAsked = Long.MIN_VALUE;
		groundless = 0;
	}
}
