package com.yourname.radaraddon.siren;

import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum DiveSirenStyle implements StringRepresentable {
    COMPACT_FAIRING, WING_POD;

    @Override public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
