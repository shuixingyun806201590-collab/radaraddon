package com.yourname.radaraddon.linecharge;

import net.minecraft.util.StringRepresentable;

/** The 2-block launcher: BACK holds the block entity, FRONT is the cell the rope leaves from. */
public enum LineChargePart implements StringRepresentable {
    BACK("back"),FRONT("front");
    private final String name;
    LineChargePart(String name){this.name=name;}
    @Override public String getSerializedName(){return name;}
}
