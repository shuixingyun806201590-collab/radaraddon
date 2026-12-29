package com.yourname.radaraddon.client.eo;

/** Short-T photo frame and the square crop used by the fixed-pose video. */
public record RackSightClip(int x, int y, int width, int height) {
    public static RackSightClip feed(int w, int h) {
        int size = Math.min(w, h);
        return new RackSightClip((w - size) / 2, (h - size) / 2, size, size);
    }

    /** Exclude the one-GUI-pixel frame on both sides. Convert edges before subtracting. */
    public static RackSightClip interior(int guiW, int guiH, int half, double scaleX, double scaleY, int fbW, int fbH) {
        int cx = guiW / 2, cy = guiH / 2;
        int left = Math.max(0, (int)Math.ceil((cx - half + 1) * scaleX));
        int right = Math.min(fbW, (int)Math.floor((cx + half) * scaleX));
        int top = Math.max(0, (int)Math.ceil((cy - half + 1) * scaleY));
        int bottom = Math.min(fbH, (int)Math.floor((cy + half) * scaleY));
        return new RackSightClip(left, fbH - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }
}
