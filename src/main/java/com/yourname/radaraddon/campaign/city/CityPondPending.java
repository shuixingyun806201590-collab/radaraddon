package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Complete originally selected component, retained even after filling disconnects its remaining lava. */
public record CityPondPending(long ownerChunk, List<CityPondPos> blocks) {
    public CityPondPending {
        blocks = List.copyOf(blocks);
        if (blocks.isEmpty() || blocks.size() > CityPondSafety.MAX_BLOCKS || new HashSet<>(blocks).size() != blocks.size())
            throw new IllegalArgumentException("Invalid pending city pond size");
    }

    public Set<Long> chunks() {
        Set<Long> chunks = new HashSet<>();
        chunks.add(ownerChunk);
        for (CityPondPos p : blocks) chunks.add(((p.x() >> 4) & 0xffffffffL) | ((long) (p.z() >> 4) << 32));
        return chunks;
    }
}
