package com.yourname.radaraddon.campaign.city;

import java.util.UUID;

/** Non-blocking ownership boundary. Implementations must not synchronously load or tick a requested chunk. */
public interface CityPondDependencyAccess<W> {
    boolean prepare(W world, long chunk, UUID owner);
    void release(W world, long chunk, UUID owner);
}
