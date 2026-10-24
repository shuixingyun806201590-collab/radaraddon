package com.yourname.radaraddon.campaign;

import java.util.Comparator;

/** Parts by time spent, largest first (CampaignBudget's slow-tick line). Top-level class, no lambdas in the tick path. */
final class CampaignBudgetOrder implements Comparator<Integer> {
    private final long[] spent;
    CampaignBudgetOrder(long[] spent) { this.spent = spent; }
    @Override public int compare(Integer a, Integer b) { return Long.compare(spent[b], spent[a]); }
}
