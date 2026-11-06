package com.yourname.radaraddon.campaign.siege;

/** PL-016 4.5: one enemy action the siege director asks for. The runtime (S3/S5/S6) carries it out through its own budgets. */
public final class SiegeOrder {
    public final int kind, count, target, cost;
    /** True when the order was forced by the gap guarantee rather than bought in the build-up. */
    public final boolean forced;

    public SiegeOrder(int kind, int count, int target, int cost, boolean forced) {
        this.kind = kind;
        this.count = count;
        this.target = target;
        this.cost = cost;
        this.forced = forced;
    }

    @Override
    public String toString() {
        return SiegeDirector.NAMES[kind] + " x" + count + (target >= 0 ? " -> #" + target : "") + " (" + cost + (forced ? ", forced" : "") + ")";
    }
}
