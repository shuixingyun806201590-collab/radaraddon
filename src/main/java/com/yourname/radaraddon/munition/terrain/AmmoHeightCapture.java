package com.yourname.radaraddon.munition.terrain;

/** Main-thread snapshot of a reviewed sampler. The column must not retain the level. */
public record AmmoHeightCapture(AmmoHeightColumn column, int configVersion) {
}
