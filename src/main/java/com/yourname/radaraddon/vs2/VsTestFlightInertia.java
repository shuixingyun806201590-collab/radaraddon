package com.yourname.radaraddon.vs2;

/** Per-physics-step real mass and body tensor; never published across threads or persisted. */
record VsTestFlightInertia(double mass, double[] tensor) {}
