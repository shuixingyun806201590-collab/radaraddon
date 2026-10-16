package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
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
        try {
            mesh.begin(mode, format);
            return mesh;
        } catch (IllegalStateException ex) {
            // 上一轮没结束（discard 不清 building / 他模打断）：先 end 复位同一实例。
            try {
                mesh.end().release();
                mesh.begin(mode, format);
                return mesh;
            } catch (IllegalStateException ex2) {
                mesh = new BufferBuilder(capacity);
                mesh.begin(mode, format);
                return mesh;
            }
        }
    }

    public void drawIfBuilding() {
        BufferBuilder.RenderedBuffer rendered = null;
        try {
            rendered = mesh.end();
            BufferUploader.drawWithShader(rendered);
        } catch (Throwable ignored) {
            if (rendered != null) {
                // end 已成功、上传/绘制失败：归还批次即可复用，不分配。
                try {
                    rendered.release();
                    return;
                } catch (Throwable ignored2) {
                }
            } else if (!mesh.building()) {
                // 本轮没 begin（Not building）：无事可做，同一实例继续用。
                return;
            }
            // end 失败：builder 状态不可信，仅此异常路径换新。
            mesh = new BufferBuilder(capacity);
        }
    }

    public void discardQuiet() {
        try {
            if (mesh.building()) {
                mesh.end().release();
            }
        } catch (Throwable ignored) {
            // 复位失败：builder 状态不可信，仅此异常路径换新。
            mesh = new BufferBuilder(capacity);
        }
    }
}
