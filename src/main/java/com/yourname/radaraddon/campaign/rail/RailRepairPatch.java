package com.yourname.radaraddon.campaign.rail;

/** Exact state left by a later line and the desired union of the frozen track axes. */
public record RailRepairPatch(long key, String after, String shape, boolean turn) {
    public boolean matches(String actual) {
        String recorded=after;
        if (actual.equals(recorded)) return true;
        // reshape() connects the generated fence to neighbours after the journal entry.
        if (!actual.startsWith("minecraft:spruce_fence[") || !recorded.startsWith("minecraft:spruce_fence[")) return false;
        String directions="(north|east|south|west)=true";
        return actual.replaceAll(directions,"$1=false").equals(recorded.replaceAll(directions,"$1=false"));
    }
}
