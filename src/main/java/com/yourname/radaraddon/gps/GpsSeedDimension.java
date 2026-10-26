package com.yourname.radaraddon.gps;

/** Only read on the server thread; identities are compared rather than lossy hash codes. */
final class GpsSeedDimension {
    Object generator,random;GpsSeedEpoch epoch;boolean failed;
    GpsSeedDimension(Object generator,Object random,GpsSeedEpoch epoch){this.generator=generator;this.random=random;this.epoch=epoch;}
}
