package com.yourname.radaraddon.vs2;

import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/** Palette test for VsDenseTerrainFast: "a state other than this one". Top-level class (chunk load path, no lambdas). */
final class VsDenseOther implements Predicate<BlockState> {
    private final BlockState only;
    VsDenseOther(BlockState only) { this.only = only; }
    @Override public boolean test(BlockState s) { return s != only; }
}
