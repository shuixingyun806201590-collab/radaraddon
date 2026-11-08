package com.yourname.radaraddon.vehicle.ladder;

/**
 * A Level carrying its boarding ladders' part index (BL-4; added to every Level by mixin.MixinLevelLadderParts). One store per
 * Level object, so the server's and the client's are separate and nothing outlives its Level. Top-level (entity query path).
 */
public interface LadderPartLevel {
    LadderPartStore radaraddon$ladderParts();
}
