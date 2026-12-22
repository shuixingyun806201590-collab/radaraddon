package com.yourname.radaraddon.testflight.craft;

/** A server stall must allow one short catch-up window, not manufacture fresh input/output. */
public final class CraftActivityDeadline {
    private long lastCheck, observedActivity = Long.MIN_VALUE, resumeUntil;
    private boolean graceUsed;

    public CraftActivityDeadline(long now) { lastCheck = now; }

    public boolean expired(long now, long lastActivity, long timeout) {
        if (lastActivity != observedActivity) {
            observedActivity = lastActivity;
            graceUsed = false;
            resumeUntil = 0;
        }
        // A short earlier hitch must not consume the only recovery window
        // before the input is even late (several long ticks can occur in succession).
        if (now - lastCheck > 500_000_000L && now - lastActivity > timeout && !graceUsed) {
            resumeUntil = now + 500_000_000L;
            graceUsed = true;
        }
        lastCheck = now;
        return now - lastActivity > timeout && now >= resumeUntil;
    }
}
