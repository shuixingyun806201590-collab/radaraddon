package com.yourname.radaraddon.dhground.client;

/** Shared plane/material and, on vertical planes, the visible Y interval.
 * A batch has one reusable lookup key. Only frozen keys enter the map. */
final class DhGroundObjectFaceKey {
    private int axis, plane, bottom, top, rgb, kind, light, ao;
    private boolean frozen;

    DhGroundObjectFaceKey() {}

    DhGroundObjectFaceKey(int axis, int plane, int bottom, int top, int rgb, int kind, int light, int ao) {
        set(axis, plane, bottom, top, rgb, kind, light, ao);
        freeze();
    }

    void set(int axis, int plane, int bottom, int top, int rgb, int kind, int light, int ao) {
        if (frozen) throw new IllegalStateException("Cannot modify a registered surface");
        this.axis = axis;
        this.plane = plane;
        this.bottom = bottom;
        this.top = top;
        this.rgb = rgb;
        this.kind = kind;
        this.light = light;
        this.ao = ao;
    }

    void freeze() { frozen = true; }
    int axis() { return axis; }
    int plane() { return plane; }
    int bottom() { return bottom; }
    int top() { return top; }
    int rgb() { return rgb; }
    int kind() { return kind; }
    int light() { return light; }
    int ao() { return ao; }

    @Override public int hashCode() {
        // Keep the previous record's component order and HashMap traversal.
        int hash = ((axis * 31 + plane) * 31 + bottom) * 31 + top;
        return (((hash * 31 + rgb) * 31 + kind) * 31 + light) * 31 + ao;
    }

    @Override public boolean equals(Object other) {
        return other instanceof DhGroundObjectFaceKey that && axis == that.axis && plane == that.plane
                && bottom == that.bottom && top == that.top && rgb == that.rgb && kind == that.kind
                && light == that.light && ao == that.ao;
    }
}
