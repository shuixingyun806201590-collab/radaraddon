package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;

/** One bounded upload, with the material pass and bounds needed for actual drawing. */
record DhGroundObjectGpuPart(VertexBuffer buffer, DhGroundPartBounds bounds, boolean water, long bytes, DhGroundObjectQuadGpu packed) {
    DhGroundObjectGpuPart(VertexBuffer buffer, DhGroundPartBounds bounds, boolean water, long bytes) {
        this(buffer, bounds, water, bytes, null);
    }
}
