package com.yourname.radaraddon.campaign.client;

/**
 * One part of a cut-in mesh drawn by MlrsCut.mesh, in a body frame a forward, b across, c up (m): a body of revolution (tube: its
 * sections {a, rb, rc, cc, bb} - station, half-widths across and up, centre height, centre offset across) or a flat quad (flat: four
 * corners {a, b, c}). col and the caps are rows of the cut's palettes (-1 no cap). r (rows) and tr turn and move the part in the body
 * frame before mir mirrors it across b = 0 (drawn twice). bias nudges its depth (windows over the cab side). Top-level class (AGENTS:
 * render-path data types are top-level).
 */
final class MlrsPart {
    final double[][] tube, flat, r;
    final double[] tr;
    final int col, cap0, cap1;
    final boolean mir;
    final double bias;

    MlrsPart(double[][] tube, double[][] flat, int col, int cap0, int cap1, boolean mir, double[][] r, double[] tr, double bias) {
        this.tube = tube;
        this.flat = flat;
        this.col = col;
        this.cap0 = cap0;
        this.cap1 = cap1;
        this.mir = mir;
        this.r = r;
        this.tr = tr == null ? new double[3] : tr;
        this.bias = bias;
    }
}
