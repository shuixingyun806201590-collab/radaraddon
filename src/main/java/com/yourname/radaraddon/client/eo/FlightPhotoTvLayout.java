package com.yourname.radaraddon.client.eo;

/** GUI-scaled pixels. No renderer, map-mod or world access in the per-contact visibility checks. */
final class FlightPhotoTvLayout {
    private FlightPhotoTvLayout() {}

    static int labelX(int w) { return Math.max(12, Math.min(36, w / 22)); }
    static int labelY(int h) { return Math.min(h / 4 - 11, Math.max(39, Math.min(64, h / 12))); }

    private static int mapWidth(int w, int h) {
        return Math.max(0, Math.min(w / 2 - 50, Math.max(108, Math.min(148, h / 3))));
    }

    static int half(int w, int h) {
        int half = Math.min(144, Math.min(h / 4, w / 2 - 4));
        int map = mapWidth(w, h);
        if (h / 2 - half - 2 < map + 20) half = Math.min(half, w / 2 - map - 4);
        return half;
    }

    /** Inclusive bounds, including outlines. Leave both the PhysTPS panel and the map caption clear. */
    static boolean clear(int w, int h, int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right >= w || bottom >= h || left > right || top > bottom) return false;
        if (left < 154 && top < 34) return false;
        int map = mapWidth(w, h);
        return right < w - map || top >= map + 20;
    }

    /** Contact labels also yield to the mount, weapon, mode, gimbal, range and station marker. */
    static boolean clearText(int w, int h, int left, int top, int right, int bottom) {
        if (!clear(w, h, left, top, right, bottom)) return false;
        int x = labelX(w), y = labelY(h);
        if (right >= x - 3 && left <= x + 60 && bottom >= y - 3 && top <= y + 12) return false;
        int half = half(w, h), cx = w / 2, cy = h / 2;
        if (right < cx - half - 2 || left > cx + half + 2) return true;
        int upper = cy - half, lower = cy + half;
        return (bottom < upper - 2 || top > upper + 26)
                && (bottom < lower - 26 || top > lower + 18);
    }
}
