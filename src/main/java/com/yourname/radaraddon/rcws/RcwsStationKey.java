package com.yourname.radaraddon.rcws;

import java.util.UUID;

/** Per-dimension source identity: a world block or one exact cell of a moving contraption. */
public record RcwsStationKey(UUID contraption, long position) {}
