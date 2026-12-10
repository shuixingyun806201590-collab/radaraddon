package com.yourname.radaraddon.dhground;

/** World holders deliberately have identity equality, so two sessions cannot share a preparation. */
record DhGroundObjectPrepareKey<W>(W world, int x, int z) {}
