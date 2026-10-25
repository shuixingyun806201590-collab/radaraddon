/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.simibubi.create.foundation.outliner.Outline$OutlineParams
 *  com.simibubi.create.foundation.render.SuperRenderTypeBuffer
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.foundation.managers.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.outliner.Outline;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.verr1.controlcraft.foundation.data.render.Line;
import com.verr1.controlcraft.foundation.data.render.RayLerpHelper;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

public class DynamicOutliner {
    private final Map<Object, OutlineEntry> outlines = Collections.synchronizedMap(new HashMap());

    public void tickOutlines() {
        Iterator<OutlineEntry> iterator = this.outlines.values().iterator();
        while (iterator.hasNext()) {
            OutlineEntry entry = iterator.next();
            entry.tick();
            if (entry.isAlive()) continue;
            iterator.remove();
        }
    }

    public Outline.OutlineParams showLine(Object slot, Vec3 start, Vec3 end) {
        OutlineEntry entry = this.outlines.computeIfAbsent(slot, k -> new OutlineEntry(new RayLerpHelper()));
        entry.ticksTillRemoval = 1;
        entry.outline.push(new Line(start, end));
        return entry.outline.outlineParams();
    }

    public Outline.OutlineParams showLine(Object slot, Vec3 start, Vec3 end, int ticks) {
        OutlineEntry entry = this.outlines.computeIfAbsent(slot, k -> new OutlineEntry(new RayLerpHelper()));
        entry.ticksTillRemoval = ticks;
        entry.outline.push(new Line(start, end));
        return entry.outline.outlineParams();
    }

    public void renderOutlines(PoseStack ms, SuperRenderTypeBuffer buffer, Vec3 camera, float pt) {
        this.outlines.forEach((key, entry) -> {
            RayLerpHelper outline = entry.getOutline();
            outline.constructLine(pt);
            outline.renderLine.render(ms, buffer, camera, pt);
        });
    }

    public static class OutlineEntry {
        public static final int FADE_TICKS = 8;
        private final RayLerpHelper outline;
        private int ticksTillRemoval = 1;

        public OutlineEntry(RayLerpHelper outline) {
            this.outline = outline;
        }

        public RayLerpHelper getOutline() {
            return this.outline;
        }

        public int getTicksTillRemoval() {
            return this.ticksTillRemoval;
        }

        public boolean isAlive() {
            return this.ticksTillRemoval >= -8;
        }

        public boolean isFading() {
            return this.ticksTillRemoval < 0;
        }

        public void tick() {
            --this.ticksTillRemoval;
            this.outline.tick();
        }
    }
}

