package com.yourname.radaraddon.dhground.client;

import java.util.ArrayList;
import java.util.List;

/** Render-thread staging. Old live buffers and their coverage stay valid until commit. */
final class DhGroundObjectUpload {
    final DhGroundObjectBuilt built;
    final List<DhGroundObjectGpuPart> parts = new ArrayList<>();
    int next;
    long uploadedBytes;

    DhGroundObjectUpload(DhGroundObjectBuilt built) { this.built = built; }
}
