package com.yourname.radaraddon.hullwalk;

/**
 * Shared hull walking (CREW-P1c card 3, item 1): which doors / trapdoors a walker opens, as a pure rule (the Minecraft side,
 * {@code hullwalk/mc/HullDoorOps}, only reads the block's facts). Vanilla ({@code minecraft:}) wooden ones open for everybody (a
 * player's hand); vanilla iron ones open for vehicle crew only (user 11-17: crews open their own iron hatches; paratroopers
 * keep them as walls); every other mod's door is a wall (Create sliding doors extend DoorBlock). Pure, top-level.
 */
public final class HullDoorKind {
    private HullDoorKind() {}

    /** Opens for this walker. {@code crew}: vehicle crew ({@link ShipRouteOptions#CREW}); false: paratroopers / anybody else. */
    public static boolean opens(boolean vanilla, boolean wooden, boolean iron, boolean crew) {
        if (!vanilla) return false;
        return wooden || crew && iron;
    }

    /** Snapshot code of a door ({@code door}) or trapdoor block: {@link ShipCells#DOOR} / {@link ShipCells#TRAPDOOR}, or a wall. */
    public static char code(boolean door, boolean vanilla, boolean wooden, boolean iron, boolean crew) {
        if (!opens(vanilla, wooden, iron, crew)) return ShipCells.SOLID;
        return door ? ShipCells.DOOR : ShipCells.TRAPDOOR;
    }
}
