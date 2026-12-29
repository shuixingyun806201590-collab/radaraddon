package com.yourname.radaraddon.tank;

import javax.annotation.Nullable;

/** A round being transferred is reserved, not yet in the chamber and not counted as a spare. */
public record TankReloadSnapshot(double progress, @Nullable TankAmmoKind chambered, TankAmmoKind selected,
                                 int remaining, boolean limited, float reloadSeconds) {}
