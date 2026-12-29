package com.yourname.radaraddon.cannon;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** At most one unfinished picture, discarded at the next first page, on a gap, or on level unload. */
public final class CannonRadarAssembly {
    private CannonRadarSnapshot first;
    private List<CannonRadarEntry> entries;

    public void clear() {
        first = null;
        entries = null;
    }

    @Nullable public CannonRadarSnapshot accept(CannonRadarPage page) {
        var data = page.data();
        if (page.offset() == 0) {
            clear();
            if (page.last()) return data;
            first = data;
            entries = new ArrayList<>();
        }
        // A malformed or endless series of pages must not grow the client cache without bound.
        if (first == null || page.offset() != entries.size() || first.shipId() != data.shipId()
                || !Objects.equals(first.radarPos(), data.radarPos()) || !first.center().equals(data.center())
                || entries.size() + data.cannons().size() > 65536) {
            clear();
            return null;
        }
        entries.addAll(data.cannons());
        if (!page.last()) return null;
        var result = new CannonRadarSnapshot(first.radarPos(), first.shipId(), first.center(), entries);
        clear();
        return result;
    }
}
