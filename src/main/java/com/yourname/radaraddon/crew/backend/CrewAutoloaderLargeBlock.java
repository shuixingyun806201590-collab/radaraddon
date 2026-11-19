package com.yourname.radaraddon.crew.backend;

import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * CREW-L1, user 11-18 ("然后再做一个 4x4 的"): the 4 x 4 x 1 carousel autoloader ({@code crew_autoloader_large}). Everything is
 * {@link CrewAutoloaderBlock}'s - only the size: 16 cells, the controller the inner cell on the clicked spot (the footprint runs
 * -1..+2 from it), the ring centred on the corner the four inner cells share and drawn 4.5 across, so 8 big CBC rounds lie
 * without touching. Same block entity type, cycle, storage and turret_live handling. Top-level.
 */
public final class CrewAutoloaderLargeBlock extends CrewAutoloaderBlock {
    /** Its own part state: a block's properties are fixed per class (the 3 x 3 has 0..8). */
    public static final IntegerProperty PART4 = IntegerProperty.create("part", 0, CrewAutoloaderRules.parts(CrewAutoloaderRules.LARGE) - 1);

    @Override
    public int size() {
        return CrewAutoloaderRules.LARGE;
    }

    @Override
    public IntegerProperty partProp() {
        return PART4;
    }
}
