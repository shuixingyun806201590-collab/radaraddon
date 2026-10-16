package com.yourname.radaraddon.client.screen;

/** A painted control on the RCWS rail that also takes a left click (top-level: screen data type rule). */
public record RcwsClickZone(int x0, int y0, int x1, int y1, Runnable action) {
    public boolean contains(double x, double y) {
        return x >= x0 && x < x1 && y >= y0 && y < y1;
    }
}
