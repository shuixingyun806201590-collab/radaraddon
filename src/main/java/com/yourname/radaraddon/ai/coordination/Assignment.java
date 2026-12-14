package com.yourname.radaraddon.ai.coordination;

/** Temporary navigation override, invalidated together with its assignment. */
public record Assignment(RegionGoal goal, boolean waiting, String state) {}
