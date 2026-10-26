package com.yourname.radaraddon.client.screen;

/** One doctrine option row (label, current value, cycle action). Top-level: screen paint/input path. */
public record EcsOption(String label, String value, Runnable next) {}
