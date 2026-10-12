package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 自有 BufferBuilder。ImmediatelyFast 会让 {@code building()}/{@code discard()} 撒谎，
 * 因此每次 begin 都换新 builder，绝不 discard 后再 begin 同一实例。
 */
public final class ImmediateMeshGuard {

    private BufferBuilder mesh;
    private final int capacity;
    private final String name;
    private boolean drawing;

    ImmediateMeshGuard(int capacity) {
        this("mesh", capacity);
    }

    public ImmediateMeshGuard(String name, int capacity) {
        this.name = name == null ? "mesh" : name;
        this.capacity = Math.max(256, capacity);
        this.mesh = new BufferBuilder(this.capacity);
    }

    public boolean tryEnter() {
        if (drawing) {
            return false;
        }
        drawing = true;
        return true;
    }

    public void exit() {
        drawing = false;
    }

    public BufferBuilder begin(VertexFormat.Mode mode, VertexFormat format) {
        mesh = new BufferBuilder(capacity);
        try {
            mesh.begin(mode, format);
            return mesh;
        } catch (IllegalStateException ex) {
            mesh = new BufferBuilder(capacity);
            mesh.begin(mode, format);
            return mesh;
        }
    }

    public void drawIfBuilding() {
        try {
            BufferUploader.drawWithShader(mesh.end());
        } catch (Throwable ignored) {
            try {
                mesh.discard();
            } catch (Throwable ignored2) {
            }
            mesh = new BufferBuilder(capacity);
        }
    }

    public void discardQuiet() {
        try {
            mesh.discard();
        } catch (Throwable ignored) {
        }
        mesh = new BufferBuilder(capacity);
    }
}
