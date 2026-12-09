package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Omitted scenery chunks outlive a completed fill, including a restart before their planned writes finish. */
public record CityPondIntentState(CityPondIdentity identity, CityPondPending pending, Set<Long> omittedChunks, boolean cancelled) {
    public CityPondIntentState {
        Objects.requireNonNull(identity, "city pond identity");
        omittedChunks = Set.copyOf(omittedChunks);
        if (omittedChunks.size() > CityPondIntentStore.MAX_OMITTED_CHUNKS) throw new IllegalArgumentException("Too many city pond scenery chunks");
        if (cancelled && (pending != null || !omittedChunks.isEmpty())) throw new IllegalArgumentException("Cancelled pond intent contains work");
    }

    public static CityPondIntentState empty(CityPondIdentity identity) { return new CityPondIntentState(identity, null, Set.of(), false); }
    public static CityPondIntentState cancelled(CityPondIdentity identity) { return new CityPondIntentState(identity, null, Set.of(), true); }

    public CityPondIntentState begin(long owner, CityPond pond) {
        if (cancelled || pending != null || pond.status() != CityPondStatus.READY) throw new IllegalStateException("Pond fill is cancelled or another fill is pending");
        CityPondPending selected = new CityPondPending(owner, pond.blocks());
        Set<Long> omitted = new HashSet<>(omittedChunks);
        omitted.addAll(selected.chunks());
        return new CityPondIntentState(identity, selected, omitted, false);
    }

    public CityPondIntentState finish() { return new CityPondIntentState(identity, null, omittedChunks, false); }
}
