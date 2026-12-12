package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 自有 BufferBuilder。1.20.1 的 {@code new BufferBuilder(n)} 走 MemoryTracker 堆外分配且无 free，
 * 因此常驻复用同一实例，不能每帧 new（2026-08-26 每次 begin 换新会每帧漏堆外内存）。
 * <p>
 * 历史坑（2026-08-26 FCR，VS 嵌套 AFTER_TRANSLUCENT + ImmediatelyFast）：{@code discard()} 不会清
 * building 标志，discard 后再 begin 同一实例必抛 {@code Already building!}。现做法：
 * 中止构建一律 {@code end().release()}；begin 仍抛时先 end 复位再 begin，复位也失败才换新 builder（仅异常路径分配）。
 */
public final class ImmediateMeshGuard {

    private BufferBuilder mesh;
    private final int capacity;
    private final String name;
    private final boolean worldColor;
    private final boolean glow;
    private boolean drawing;

    ImmediateMeshGuard(int capacity) {
        this("mesh", capacity);
    }

    public ImmediateMeshGuard(String name, int capacity) {
        this(name, capacity, false, false);
    }

    public static ImmediateMeshGuard worldColor(String name, int capacity) {
        return new ImmediateMeshGuard(name, capacity, true, false);
    }

    /** As {@link #worldColor}, for self-lit information (marks, outlines, beams): unlit under a known pack. */
    public static ImmediateMeshGuard worldGlow(String name, int capacity) {
        return new ImmediateMeshGuard(name, capacity, true, true);
    }

    private ImmediateMeshGuard(String name, int capacity, boolean worldColor, boolean glow) {
        this.name = name == null ? "mesh" : name;
        this.capacity = Math.max(256, capacity);
        this.worldColor = worldColor;
        this.glow = glow;
        this.mesh = newBuffer();
    }

    private BufferBuilder newBuffer() {
        return worldColor ? new WorldColorBuffer(capacity, glow) : new BufferBuilder(capacity);
    }

    public boolean tryEnter() {
        if (drawing || (worldColor && ShaderPipelineCompat.shadowPass())) {
            return false;
        }
        drawing = true;
        return true;
    }

    public void exit() {
        drawing = false;
    }

    public BufferBuilder begin(VertexFormat.Mode mode, VertexFormat format) {
        return begin(mode, format, false);
    }

    /** Use the caller's existing color texture on an explicitly opted-in world batch. */
    public BufferBuilder beginWorldTexture(VertexFormat.Mode mode) {
        return begin(mode, DefaultVertexFormat.POSITION_TEX_COLOR, true);
    }

    private void start(VertexFormat.Mode mode, VertexFormat format, boolean texturePass) {
        if (mesh instanceof WorldColorBuffer world) world.beginMaterial(mode, format, texturePass);
        else mesh.begin(mode, format);
    }

    private BufferBuilder begin(VertexFormat.Mode mode, VertexFormat format, boolean texturePass) {
        try {
            start(mode, format, texturePass);
            return mesh;
        } catch (IllegalStateException ex) {
            // 上一轮没结束（discard 不清 building / 他模打断）：先 end 复位同一实例。
            try {
                mesh.end().release();
                start(mode, format, texturePass);
                return mesh;
            } catch (IllegalStateException ex2) {
                mesh = newBuffer();
                start(mode, format, texturePass);
                return mesh;
            }
        }
    }

    public void drawIfBuilding() { drawChecked(); }

    /** Effects tied to a submitted mesh must stay silent if the builder or upload failed. */
    boolean drawChecked() {
        BufferBuilder.RenderedBuffer rendered = null;
        try {
            rendered = mesh.end();
            if (mesh instanceof WorldColorBuffer world) world.draw(rendered);
            else BufferUploader.drawWithShader(rendered);
            return true;
        } catch (Throwable ignored) {
            if (rendered != null) {
                // end 已成功、上传/绘制失败：归还批次即可复用，不分配。
                try {
                    rendered.release();
                    return false;
                } catch (Throwable ignored2) {
                }
            } else if (!mesh.building()) {
                // 本轮没 begin（Not building）：无事可做，同一实例继续用。
                return false;
            }
            // end 失败：builder 状态不可信，仅此异常路径换新。
            mesh = newBuffer();
            return false;
        }
    }

    public void discardQuiet() {
        try {
            if (mesh.building()) {
                mesh.end().release();
            }
        } catch (Throwable ignored) {
            // 复位失败：builder 状态不可信，仅此异常路径换新。
            mesh = newBuffer();
        }
    }
}
