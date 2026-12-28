package com.yourname.radaraddon.ai.tac;

import net.minecraft.util.StringRepresentable;

public enum HeliSlot implements StringRepresentable {
    PRIMARY, SECONDARY, WINGTIP;
    public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
}
