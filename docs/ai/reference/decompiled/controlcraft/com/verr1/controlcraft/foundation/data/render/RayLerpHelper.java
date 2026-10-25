/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.outliner.Outline$OutlineParams
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.foundation.data.render;

import com.simibubi.create.foundation.outliner.Outline;
import com.verr1.controlcraft.foundation.data.render.Line;
import com.verr1.controlcraft.foundation.data.render.TransparentLineOutline;
import net.minecraft.world.phys.Vec3;

public class RayLerpHelper {
    public Line LastTickLine = Line.EMPTY;
    public Line CurrentTickLine = Line.EMPTY;
    public TransparentLineOutline renderLine = new TransparentLineOutline();
    public boolean shouldRender = false;
    public int live = 10;

    public Vec3 lerp(float partialTicks, Vec3 start, Vec3 end) {
        return start.m_82549_(end.m_82546_(start).m_82490_((double)partialTicks));
    }

    public Line lerp(float partialTicks) {
        Vec3 start = this.lerp(partialTicks, this.LastTickLine.start(), this.CurrentTickLine.start());
        Vec3 end = this.lerp(partialTicks, this.LastTickLine.end(), this.CurrentTickLine.end());
        return new Line(start, end);
    }

    public void push(Line newLine) {
        this.activate();
        this.LastTickLine = this.CurrentTickLine;
        this.CurrentTickLine = newLine;
    }

    public void activate() {
        this.live = 10;
        this.shouldRender = true;
    }

    public void tick() {
        if (this.live > 0) {
            --this.live;
        } else {
            this.shouldRender = false;
        }
    }

    public void constructLine(float pt) {
        Line lerped = this.lerp(pt);
        this.renderLine.set(lerped.start(), lerped.end());
    }

    public Outline.OutlineParams outlineParams() {
        return this.renderLine.getParams();
    }
}

