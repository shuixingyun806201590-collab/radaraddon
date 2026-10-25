/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.simibubi.create.foundation.ponder.PonderScene
 *  com.simibubi.create.foundation.ponder.PonderWorld
 *  com.simibubi.create.foundation.ponder.element.PonderSceneElement
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.ponder.elements;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.ponder.PonderScene;
import com.simibubi.create.foundation.ponder.PonderWorld;
import com.simibubi.create.foundation.ponder.element.PonderSceneElement;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import com.verr1.controlcraft.foundation.managers.render.BezierOutliner;
import java.util.function.Supplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

public class CimulinkPonderOutliner
extends PonderSceneElement {
    private static CimulinkPonderOutliner INSTANCE;
    private final BezierOutliner outliner = new BezierOutliner();

    public static CimulinkPonderOutliner getOrCreate() {
        if (INSTANCE == null) {
            INSTANCE = new CimulinkPonderOutliner();
        }
        return INSTANCE;
    }

    public CimulinkPonderOutliner resetVisibility() {
        this.setVisible(true);
        return this;
    }

    public boolean isVisible() {
        return true;
    }

    public void tick(PonderScene scene) {
        super.tick(scene);
        this.outliner.tickOutlines();
    }

    public BezierOutliner.OutlineEntry showLine(Object slot, Supplier<RenderableOutline> factory) {
        return this.outliner.showLine(slot, factory);
    }

    public void remove(Object slot) {
        this.outliner.remove(slot);
    }

    public void clear() {
        this.outliner.clear();
    }

    public RenderableOutline retrieveLine(Object slot) {
        return this.outliner.retrieveLine(slot);
    }

    public void renderFirst(PonderWorld world, MultiBufferSource buffer, PoseStack ms, float pt) {
        this.outliner.renderOutlines(ms, buffer, new Vec3(0.0, 0.0, 0.0), pt);
    }

    public void renderLayer(PonderWorld world, MultiBufferSource buffer, RenderType type, PoseStack ms, float pt) {
    }

    public void renderLast(PonderWorld world, MultiBufferSource buffer, PoseStack ms, float pt) {
    }
}

