package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;

/** Worker-produced CPU ownership, handed once to the render-thread uploader. */
final class DhGroundObjectBufferPart {
    final DhGroundObjectQuads.Data packed;
    final BufferBuilder builder;
    BufferBuilder.RenderedBuffer rendered;
    final DhGroundPartBounds bounds;
    final boolean water;
    final int vertices;
    final long bytes;

    DhGroundObjectBufferPart(BufferBuilder builder, BufferBuilder.RenderedBuffer rendered, boolean water) {
        this.packed = null;
        this.builder = builder;
        this.rendered = rendered;
        this.water = water;
        this.vertices = rendered.drawState().vertexCount();
        this.bytes = rendered.vertexBuffer().remaining();
        this.bounds = DhGroundPartBounds.read(rendered.vertexBuffer(), 32);
    }

    DhGroundObjectBufferPart(DhGroundObjectQuads.Data data) {
        packed = data;
        builder = null;
        water = data.water();
        vertices = data.words().length / 4 * 6;
        bytes = data.bytes();
        bounds = data.bounds();
    }

    void release() {
        if (rendered == null) return;
        rendered.release();
        rendered = null;
        DhGroundObjectMeshBuild.recycle(builder);
    }
}
