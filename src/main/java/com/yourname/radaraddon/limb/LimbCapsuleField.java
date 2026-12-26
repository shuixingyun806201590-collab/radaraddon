package com.yourname.radaraddon.limb;

/** Nearest obstacle in base-local space. Fill {signed gap (margin when clear), nx, ny, nz, fraction along AB}. */
interface LimbCapsuleField {
    void nearest(double[] a, double[] b, double radius, double margin, double[] hit);
}
