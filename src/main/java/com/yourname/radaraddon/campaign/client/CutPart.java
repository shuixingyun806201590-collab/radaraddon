package com.yourname.radaraddon.campaign.client;

/**
 * One part of a cut-in mesh drawn by CutMesh.mesh, in a body frame a forward, b across, c up (m): a body of revolution (tube: its
 * sections {a, rb, rc, cc, bb} - station, half-widths across and up, centre height, centre offset across) or a flat quad (flat: four
 * corners {a, b, c}). col and the caps are rows of the cut's palette (-1 no cap). r (rows) and tr turn and move the part in the body
 * frame before mir mirrors it across b = 0 (drawn twice). half keeps only a tube's upper half (a canopy dome on the fuselage); sub
 * splits a flat into sub x sub tiles when the body is close; bias nudges its depth. Top-level class (AGENTS: render-path data types
 * are top-level).
 */
final class CutPart {
    final double[][] tube, flat, r;
    final double[] tr;
    final int col, cap0, cap1, sub;
    final boolean mir, half;
    final double bias;

    CutPart(double[][] tube, double[][] flat, int col, int cap0, int cap1, boolean mir, double[][] r, double[] tr, double bias) {
        this(tube, flat, col, cap0, cap1, mir, r, tr, bias, false, 1);
    }

    CutPart(double[][] tube, double[][] flat, int col, int cap0, int cap1, boolean mir, double[][] r, double[] tr, double bias, boolean half, int sub) {
        this.tube = tube;
        this.flat = flat;
        this.col = col;
        this.cap0 = cap0;
        this.cap1 = cap1;
        this.mir = mir;
        this.r = r;
        this.tr = tr == null ? new double[3] : tr;
        this.bias = bias;
        this.half = half;
        this.sub = Math.max(1, sub);
    }
}
