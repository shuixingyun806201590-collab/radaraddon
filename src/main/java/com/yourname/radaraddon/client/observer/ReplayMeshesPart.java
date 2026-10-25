package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;

record ReplayMeshesPart(RenderType type, VertexBuffer buffer, long bytes) implements AutoCloseable {
    @Override public void close() { buffer.close(); }
}
