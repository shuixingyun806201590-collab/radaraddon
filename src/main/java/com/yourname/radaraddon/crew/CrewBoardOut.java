package com.yourname.radaraddon.crew;

/** CREW-P1: {@link CrewBoardState#step} result. Top-level. */
public record CrewBoardOut(int state, int action, boolean restartClock) {}
