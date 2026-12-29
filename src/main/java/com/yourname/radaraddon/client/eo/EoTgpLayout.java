package com.yourname.radaraddon.client.eo;

/**
 * Pixel positions for the targeting-pod chrome. Pure integers so GUI scale and aspect-ratio
 * combinations can be checked without Minecraft.
 */
public final class EoTgpLayout {
    public record Clip(int x, int y, int width, int height) {}

    /** Exclude the one-GUI-pixel frame on both sides. Convert edges before subtracting. */
    public static Clip interior(int guiW, int guiH, int half, double scaleX, double scaleY, int fbW, int fbH) {
        int cx = guiW / 2, cy = guiH / 2;
        int left = Math.max(0, (int)Math.ceil((cx - half + 1) * scaleX));
        int right = Math.min(fbW, (int)Math.floor((cx + half) * scaleX));
        int top = Math.max(0, (int)Math.ceil((cy - half + 1) * scaleY));
        int bottom = Math.min(fbH, (int)Math.floor((cy + half) * scaleY));
        return new Clip(left, fbH - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }

	public final int w, h, pad, cx, cy;
	public final int statusX, statusY, statusW, statusH;
	public final int headingY, headingHalf, headingH;
	public final int fovX, fovY, fovW, fovH;
	public final int gimbalCx, gimbalCy, gimbalHw, gimbalHh;
	public final int rangeY, weaponY, hintY0, hintY1;
	public final int crossTop, crossBottom, feedbackY;
	public final int wingmanModeX, wingmanModeY;

	private EoTgpLayout(
			int w, int h, int pad, int cx, int cy,
			int statusX, int statusY, int statusW, int statusH,
			int headingY, int headingHalf, int headingH,
			int fovX, int fovY, int fovW, int fovH,
			int gimbalCx, int gimbalCy, int gimbalHw, int gimbalHh,
			int rangeY, int weaponY, int hintY0, int hintY1,
			int crossTop, int crossBottom, int feedbackY,
			int wingmanModeX, int wingmanModeY) {
		this.w = w;
		this.h = h;
		this.pad = pad;
		this.cx = cx;
		this.cy = cy;
		this.statusX = statusX;
		this.statusY = statusY;
		this.statusW = statusW;
		this.statusH = statusH;
		this.headingY = headingY;
		this.headingHalf = headingHalf;
		this.headingH = headingH;
		this.fovX = fovX;
		this.fovY = fovY;
		this.fovW = fovW;
		this.fovH = fovH;
		this.gimbalCx = gimbalCx;
		this.gimbalCy = gimbalCy;
		this.gimbalHw = gimbalHw;
		this.gimbalHh = gimbalHh;
		this.rangeY = rangeY;
		this.weaponY = weaponY;
		this.hintY0 = hintY0;
		this.hintY1 = hintY1;
		this.crossTop = crossTop;
		this.crossBottom = crossBottom;
		this.feedbackY = feedbackY;
		this.wingmanModeX = wingmanModeX;
		this.wingmanModeY = wingmanModeY;
	}

	public static EoTgpLayout of(int w, int h) {
		w = Math.max(160, w);
		h = Math.max(90, h);
		int pad = Math.max(8, Math.min(w, h) / 54);
		int cx = w / 2;
		int cy = h / 2;
		int statusX = pad;
		// Leave the top-left corner to FPS/minimap overlays other mods commonly draw there.
		int statusY = pad + 14;
		int statusW = Math.min(110, Math.max(72, w / 6));
		int statusH = 52;
		int headingH = 34;
		int headingY = pad;
		int fovW = 56;
		int fovH = 10;
		int fovX = w - pad - fovW;
		int fovY = pad;
		int headingHalf = Math.min(90, Math.max(28, Math.min(cx - statusX - statusW - pad, fovX - pad - cx)));
		int hintY1 = h - pad - 2;
		int hintY0 = hintY1 - 12;
		int weaponY = hintY0 - 14;
		int rangeY = weaponY - 12;
		int gimbalHw = 26;
		int gimbalHh = 18;
		int gimbalCx = w - pad - gimbalHw;
		int gimbalCy = Math.min(hintY0 - 14 - gimbalHh, rangeY - 8 - gimbalHh);
		if (gimbalCy - gimbalHh < cy) {
			gimbalCy = Math.max(cy + gimbalHh + 8, gimbalHh + pad);
		}
		int crossTop = headingY + headingH + 2;
		int crossBottom = Math.max(crossTop + 8, rangeY - 4);
		int feedbackY = cy + Math.min(46, Math.max(16, (crossBottom - cy) / 3));
		int wingmanModeX = statusX;
		int wingmanModeY = statusY + statusH + 2;
		return new EoTgpLayout(
				w, h, pad, cx, cy,
				statusX, statusY, statusW, statusH,
				headingY, headingHalf, headingH,
				fovX, fovY, fovW, fovH,
				gimbalCx, gimbalCy, gimbalHw, gimbalHh,
				rangeY, weaponY, hintY0, hintY1,
				crossTop, crossBottom, feedbackY,
				wingmanModeX, wingmanModeY);
	}

	public boolean onScreen(int x0, int y0, int x1, int y1) {
		return x0 >= 0 && y0 >= 0 && x1 <= w && y1 <= h && x0 < x1 && y0 < y1;
	}

	public static boolean overlap(int ax0, int ay0, int ax1, int ay1, int bx0, int by0, int bx1, int by1) {
		return ax0 < bx1 && ax1 > bx0 && ay0 < by1 && ay1 > by0;
	}

	/** Status, heading tape, FOV steps, gimbal, bottom range/weapon, hints stay on-screen and do not overlap. */
	public boolean chromeOk() {
		int[] status = {statusX, statusY, statusX + statusW, statusY + statusH};
		int[] heading = {cx - headingHalf, headingY - 3, cx + headingHalf, headingY + headingH};
		int[] fov = {fovX - 1, fovY - 1, fovX + fovW + 1, fovY + fovH + 1};
		int[] gimbal = {gimbalCx - gimbalHw, gimbalCy - gimbalHh, gimbalCx + gimbalHw, gimbalCy + gimbalHh + 12};
		int rangeHalf = Math.min(120, w / 4);
		int[] range = {cx - rangeHalf, rangeY - 1, cx + rangeHalf, weaponY + 10};
		int[] hints = {pad, hintY0 - 1, Math.min(w / 2, pad + 220), hintY1 + 10};
		int[][] boxes = {status, heading, fov, gimbal, range, hints};
		for (int[] b : boxes) {
			if (!onScreen(b[0], b[1], b[2], b[3])) return false;
		}
		if (overlap(status[0], status[1], status[2], status[3], heading[0], heading[1], heading[2], heading[3])) return false;
		if (overlap(heading[0], heading[1], heading[2], heading[3], fov[0], fov[1], fov[2], fov[3])) return false;
		if (overlap(status[0], status[1], status[2], status[3], fov[0], fov[1], fov[2], fov[3])) return false;
		if (overlap(gimbal[0], gimbal[1], gimbal[2], gimbal[3], range[0], range[1], range[2], range[3])) return false;
		if (overlap(gimbal[0], gimbal[1], gimbal[2], gimbal[3], hints[0], hints[1], hints[2], hints[3])) return false;
		if (overlap(range[0], range[1], range[2], range[3], hints[0], hints[1], hints[2], hints[3])) return false;
		if (overlap(status[0], status[1], status[2], status[3], gimbal[0], gimbal[1], gimbal[2], gimbal[3])) return false;
		return crossTop < crossBottom && headingHalf >= 24;
	}
}
