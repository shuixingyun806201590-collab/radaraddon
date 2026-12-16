package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;

/** The scheduler owns no Minecraft threads. Every method is called by the server tick owner. */
public interface DhGroundObjectPrepareBackend<W> {
    boolean wanted(W world, int x, int z);
    boolean captured(W world, int x, int z);
    double millisPerTick(W world);
    CompletableFuture<Boolean> acquire(W world, int x, int z, long ticket, boolean actualWorld);
    /** Only a transient refusal before a vanilla ticket was created. */
    default boolean deferred(long ticket) { return false; }
    void ready(W world, int x, int z, long tick);
    /** Only successful unleased visual work contributes to the flight estimate. */
    default void completed(W world, long wait, long load, long capture) {}
    void release(W world, int x, int z, long ticket);
    void failure(W world, int x, int z, Throwable failure);
}
