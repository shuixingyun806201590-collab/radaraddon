package com.yourname.radaraddon.client.screen;

/**
 * One clickable rectangle collected while painting (cards, ladder rows, matrix cells, weapon cells...).
 * Top-level: lives on the screen input path. {@code drag} receives the mouse x for sliders, or null.
 */
public record EcsHot(int x, int y, int w, int h, Runnable click, java.util.function.DoubleConsumer drag) {
    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
