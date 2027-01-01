package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeRules;
/** Desk indicators. No wall-clock estimates of campaign events and no gameplay effects. */
public record HallInbox(boolean unread, boolean special, int remainingSeconds, boolean claimable) {
    private static final int WARNING_SECONDS = 10 * 60;

    public HallInbox(boolean unread, boolean special, int remainingSeconds) {
        this(unread, special, remainingSeconds, false);
    }

    public boolean urgent() {
        return remainingSeconds > 0 && remainingSeconds <= WARNING_SECONDS;
    }

    public static HallInbox read(CompanySnapshot snapshot) {
        return fromSnapshot(snapshot, FieldDispatchClient.unread());
    }

    static HallInbox fromSnapshot(CompanySnapshot s, boolean unread) {
        if (s == null) return new HallInbox(false, false, -1);
        if (!s.missions.isEmpty()) {
            int remaining=-1;
            boolean available=false;
            for (var m:s.missions) {
                if (s.activeMissionId==null && !m.closed) available=true;
                if (m.id.equals(s.activeMissionId) && !m.complete && !m.closed)
                    remaining=(int)Math.max(0,(m.deadline-s.gameTime+19)/20);
            }
            return new HallInbox(unread,available,remaining,
                    s.pendingMissionCheque>0 || s.pendingMissionRp>0 || s.pendingMoney>0 || s.pendingRp>0);
        }
        boolean offer = false;
        if (s.activeCount < s.maxActive) {
            for (var o : s.offers) {
                if (o.kind == CompanyContract.Kind.BOMB && o.strike != null
                        && StrikeRules.acceptCheck(s.contracts, o) == null) {
                    offer = true;
                    break;
                }
            }
        }
        int seconds = -1;
        boolean claimable = false;
        for (var c : s.contracts) {
            if (c.kind != CompanyContract.Kind.BOMB || c.claimed || c.failed || c.strike == null) continue;
            var d = c.strike;
            // StrikeOps.claim also settles a due strike between automatic settlement checks.
            // live() uses the frozen result after settlement. A fine never counts as a reward.
            if (!claimable && d.debt == 0 && (d.settled || d.due(s.gameTime)) && d.live().payout > 0) {
                claimable = true;
            }
            // StrikeOps settles shortly after reaching the target. No warning during that grace period.
            if (!c.active() || d.settled || d.reachedTick >= 0 || s.gameTime < d.startTick || s.gameTime >= d.deadlineTick) continue;
            long left = d.remaining(s.gameTime);
            int remaining = (int) Math.min(Integer.MAX_VALUE, 1 + (left - 1) / 20);
            if (seconds < 0 || remaining < seconds) seconds = remaining;
        }
        return new HallInbox(unread, offer, seconds, claimable);
    }

}
