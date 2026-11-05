package com.yourname.radaraddon.beampd;

import java.util.function.Consumer;

/**
 * LZ-1: the block entity tells the client beam renderer it exists without referencing client classes (the dedicated
 * server never loads them). The client side installs the tracker at setup. Top-level.
 */
public final class BeamPdClientHook {
    private static volatile Consumer<BeamPdBlockEntity> tracker;

    private BeamPdClientHook() {}

    public static void install(Consumer<BeamPdBlockEntity> t) { tracker = t; }

    static void track(BeamPdBlockEntity be) {
        Consumer<BeamPdBlockEntity> t = tracker;
        if (t != null) t.accept(be);
    }
}
