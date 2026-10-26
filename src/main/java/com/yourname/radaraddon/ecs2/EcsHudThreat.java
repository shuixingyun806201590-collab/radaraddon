package com.yourname.radaraddon.ecs2;

/** One incoming threat for the on-board HUD: compass bearing from the console, range, TTI (-1 unknown). */
public record EcsHudThreat(float bearingDeg, float distance, float ttiSec, int cls, int value, boolean inbound) {}
