package com.yourname.radaraddon.cannon.giant;

import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * ROT-2b: one look at the world around a gun part. frame null = no loader found (or not a 3x3x4 box yet, see rules);
 * layout set only when the rules passed. Top-level record.
 */
public record GiantScanResult(@Nullable GiantFrame frame, Map<GiantCell, String> at, Map<GiantCell, String> world,
                              GiantRuleResult rules, @Nullable GiantLayout layout) {
}
