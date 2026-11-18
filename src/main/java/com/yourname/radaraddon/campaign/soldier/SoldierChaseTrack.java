package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4B3 (B3 3, review M1 / M6): the bookkeeping of a lost soldier's hunt. The firing position is looked for once - when the
 * target is lost (aim -> none) with a soldier's spot known, or when a soldier's kill is to be traded - and asked again only while
 * pending (the cover budget refused). The spot is done with PEEK_WINDOW ticks after it was seen (a trade: after the kill), or
 * once the soldier is back to holding with no firing position to go to and none pending. T: the hunt point's type. Pure Java,
 * top-level.
 */
public final class SoldierChaseTrack<T> {
    private boolean hadAim, pending;
    private T hunt;

    /** A target in sight this tick. */
    public void aim() {
        hadAim = true;
        pending = false;
        hunt = null;
    }

    /** No target this tick: the moment it was lost starts a search when the spot is a soldier's. */
    public void noAim(boolean seenSoldier, boolean hasLastSeen) {
        if (!hadAim) return;
        hadAim = false;
        if (seenSoldier && hasLastSeen) { pending = true; hunt = null; }
    }

    /** A kill to trade was written as the last seen spot: a search when the killer was a soldier. */
    public void trade(boolean soldier) {
        pending = soldier;
        hunt = null;
    }

    public boolean pending() {
        return pending;
    }

    /** The search ran: its firing position (null: none). */
    public void found(T at) {
        pending = false;
        hunt = at;
    }

    public T hunt() {
        return hunt;
    }

    public void clear() {
        pending = false;
        hunt = null;
    }

    /** The spot is done with: seen PEEK_WINDOW ago, or holding again with nothing to go to and nothing pending. */
    public boolean forget(long sinceSeen, boolean idle) {
        return sinceSeen >= SoldierDuel.PEEK_WINDOW || idle && hunt == null && !pending;
    }
}
