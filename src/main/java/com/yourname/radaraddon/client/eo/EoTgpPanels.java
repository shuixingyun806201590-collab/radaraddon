package com.yourname.radaraddon.client.eo;

/**
 * Where the full-display side panels (RWR, stores, ESM, missiles in flight) go. Each panel sits in its own
 * quadrant, clear of the crosshair line, the chrome and the other panels; one that does not fit at this GUI size
 * is not drawn rather than overlapping. Pure integers, testable without Minecraft.
 */
public final class EoTgpPanels {
	/** Footprints, matching what LaserPodHudRenderer draws (RWR radius 34 plus lamps; ESM grid 108x78 plus labels). */
	public static final int RWR_R = 34, RWR_LAMPS = 44;
	public static final int STORES_W = 150, STORES_H = 100;
	public static final int ESM_W = 108, ESM_H = 78;
	public static final int INFLT_W = 112, INFLT_H = 60;

	public final int rwrX, rwrY, storesX, storesY, esmX, esmY, inflX, inflY;
	public final boolean rwr, stores, esm, infl;
	/** Weapon (seeker) video tile, top right under the FOV steps; label row above, two text rows below. */
	public final int previewX, previewY, previewSize;
	public final boolean preview;

	private EoTgpPanels(EoTgpLayout L, boolean wantPreview) {
		int size = Math.min(112, L.h / 3);
		previewSize = size;
		previewX = L.w - L.pad - size;
		previewY = L.fovY + L.fovH + 22;
		int[] previewBox = {previewX - 2, previewY - 12, previewX + size + 2, previewY + size + 24};
		preview = wantPreview && L.w >= 480 && L.h >= 270 && fits(L, previewBox, chrome(L));
		// Left column: RWR under the status block (with room for the wingman mode line), stores below the horizon line.
		rwrX = L.statusX + RWR_R + 4;
		rwrY = L.statusY + L.statusH + 26 + RWR_R + 10;
		storesX = L.statusX;
		storesY = L.cy + 12;
		// Right column: ESM under the FOV steps, missiles in flight below the horizon line.
		esmX = L.w - L.pad - ESM_W - 14;
		// With the weapon video up, ESM moves below it (and drops out if that no longer fits above the horizon).
		esmY = preview ? previewBox[3] + 14 : L.fovY + L.fovH + 24;
		inflX = L.w - L.pad - INFLT_W;
		inflY = L.cy + 12;

		int[] rwrBox = {rwrX - RWR_R, rwrY - RWR_R - 12, rwrX + RWR_R + RWR_LAMPS, rwrY + RWR_R + 2};
		int[] storesBox = {storesX, storesY, storesX + STORES_W, storesY + STORES_H};
		int[] esmBox = {esmX - 10, esmY - 12, esmX + ESM_W + 14, esmY + ESM_H + 2};
		int[] inflBox = {inflX, inflY, inflX + INFLT_W, inflY + INFLT_H};
		int[][] chrome = chrome(L);
		// Panels above the horizon line must end above it; those below must start below it.
		rwr = fits(L, rwrBox, chrome) && rwrBox[3] < L.cy - 2;
		esm = fits(L, esmBox, chrome) && esmBox[3] < L.cy - 2;
		stores = fits(L, storesBox, chrome);
		infl = fits(L, inflBox, chrome) && !overlaps(inflBox, storesBox) && !(preview && overlaps(inflBox, previewBox));
	}

	public static EoTgpPanels of(EoTgpLayout L) {
		return new EoTgpPanels(L, false);
	}

	public static EoTgpPanels of(EoTgpLayout L, boolean wantPreview) {
		return new EoTgpPanels(L, wantPreview);
	}

	/** Every drawn panel is on-screen and clear of chrome, the centre and each other. */
	public boolean ok(EoTgpLayout L) {
		int[][] boxes = {
				rwr ? new int[] {rwrX - RWR_R, rwrY - RWR_R - 12, rwrX + RWR_R + RWR_LAMPS, rwrY + RWR_R + 2} : null,
				stores ? new int[] {storesX, storesY, storesX + STORES_W, storesY + STORES_H} : null,
				esm ? new int[] {esmX - 10, esmY - 12, esmX + ESM_W + 14, esmY + ESM_H + 2} : null,
				infl ? new int[] {inflX, inflY, inflX + INFLT_W, inflY + INFLT_H} : null,
				preview ? new int[] {previewX - 2, previewY - 12, previewX + previewSize + 2, previewY + previewSize + 24} : null};
		int[][] chrome = chrome(L);
		for (int i = 0; i < boxes.length; i++) {
			if (boxes[i] == null) continue;
			if (!fits(L, boxes[i], chrome)) return false;
			for (int j = i + 1; j < boxes.length; j++) {
				if (boxes[j] != null && overlaps(boxes[i], boxes[j])) return false;
			}
		}
		return true;
	}

	private static int[][] chrome(EoTgpLayout L) {
		int rangeHalf = Math.min(120, L.w / 4);
		return new int[][] {
				{L.statusX, L.statusY, L.statusX + L.statusW, L.statusY + L.statusH},
				{L.cx - L.headingHalf, L.headingY - 3, L.cx + L.headingHalf, L.headingY + L.headingH},
				{L.fovX - 1, L.fovY - 1, L.fovX + L.fovW + 1, L.fovY + L.fovH + 1},
				{L.gimbalCx - L.gimbalHw, L.gimbalCy - L.gimbalHh, L.gimbalCx + L.gimbalHw, L.gimbalCy + L.gimbalHh + 12},
				{L.cx - rangeHalf, L.rangeY - 1, L.cx + rangeHalf, L.weaponY + 10},
				{L.pad, L.hintY0 - 1, Math.min(L.w / 2, L.pad + 220), L.hintY1 + 10},
				// Keep the picture's centre (track gate and reticle) clear.
				{L.cx - 70, L.cy - 60, L.cx + 70, L.cy + 60}};
	}

	private static boolean fits(EoTgpLayout L, int[] b, int[][] chrome) {
		if (!L.onScreen(b[0], b[1], b[2], b[3])) return false;
		for (int[] c : chrome) {
			if (overlaps(b, c)) return false;
		}
		return true;
	}

	private static boolean overlaps(int[] a, int[] b) {
		return EoTgpLayout.overlap(a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3]);
	}
}
