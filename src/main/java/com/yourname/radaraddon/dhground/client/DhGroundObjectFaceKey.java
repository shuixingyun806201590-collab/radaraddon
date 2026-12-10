package com.yourname.radaraddon.dhground.client;

/** Shared plane/material and, on vertical planes, the visible Y interval. */
record DhGroundObjectFaceKey(int axis, int plane, int bottom, int top, int rgb, int kind, int light, int ao) {}
