package com.yourname.radaraddon.para;

import com.yourname.radaraddon.hullwalk.ShipEntry;
import org.jetbrains.annotations.Nullable;

/**
 * PA-2: the jump door {@link ParaDoors#pick} chose, or why there is none ({@code code}): its entry, the hook cell under the
 * cable it is reached from, and the sill-to-cable distance. Top-level (tick data).
 */
public final class ParaDoorPick {
    public final int code;
    @Nullable public final ShipEntry door;
    @Nullable public final int[] hook;
    public final double cableDist;

    public ParaDoorPick(int code, @Nullable ShipEntry door, @Nullable int[] hook, double cableDist) {
        this.code = code;
        this.door = door;
        this.hook = hook;
        this.cableDist = cableDist;
    }

    public boolean ok() {
        return code == ParaDoors.OK && door != null;
    }

    @Override
    public String toString() {
        return ok() ? "door " + door + " cable " + String.format(java.util.Locale.ROOT, "%.2f", cableDist) : "no door (" + ParaDoors.why(code) + ")";
    }
}
