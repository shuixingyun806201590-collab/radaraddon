package com.yourname.radaraddon.dhground.client;

/** A rectangle on one axis plane; coordinates are local X/Z and absolute world Y. */
@FunctionalInterface
interface DhGroundObjectFaceSink {
    // Axes: -X, +X, -Y, +Y, -Z, +Z. For Y planes u/v are X/Z;
    // for X planes u/v are Z/Y; for Z planes u/v are X/Y.
    void quad(int axis, int plane, int u0, int v0, int u1, int v1, int rgb, int kind);
    default void quadLit(int axis, int plane, int u0, int v0, int u1, int v1, int rgb, int kind, int light, int ao) {
        quad(axis, plane, u0, v0, u1, v1, rgb, kind);
    }
}
