package com.yourname.radaraddon.client.observer.replay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Per-player-screen interest list; never changes the recording or infers allegiances. */
public final class ReplayFocus {
    private final Set<Long> pinned = new LinkedHashSet<>();
    private boolean focused = true;

    public boolean focused() { return focused; }
    public void toggleMode() { focused = !focused; }
    public boolean pinned(long id) { return pinned.contains(id); }
    public void togglePin(long id) { if (!pinned.remove(id)) pinned.add(id); }
    public boolean visible(long id, long selected) { return !focused || id == selected || pinned.contains(id); }

    /** Fixed priority prevents unrelated objects taking a focused object's label/mesh slot. */
    public List<Long> order(Collection<Long> available, long selected) {
        List<Long> result = new ArrayList<>();
        if (available.contains(selected)) result.add(selected);
        for (long id : pinned) if (id != selected && available.contains(id)) result.add(id);
        if (!focused) for (long id : available) if (!result.contains(id)) result.add(id);
        return result;
    }
}
