package com.yourname.radaraddon.ecs2;

/** On-board HUD sound cue (client). Top-level: client tick path. */
public enum EcsHudCue {
    /** First inbound threat. */
    INBOUND,
    /** A threat entered the terminal phase (TTI below 8 s / inner zone). */
    TERMINAL,
    /** New semi-automatic recommendation waiting for the operator. */
    CONFIRM_PROMPT,
    /** A confirmed hit receipt. */
    HIT
}
