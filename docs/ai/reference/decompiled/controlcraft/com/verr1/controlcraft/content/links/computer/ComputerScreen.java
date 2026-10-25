/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.lua.ComputerDelegateHandler;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import java.util.ArrayList;
import java.util.List;

public class ComputerScreen
extends ComputerDelegateHandler {
    private static final float MAX_OFFSET = 10.0f;
    private volatile List<RenderCmd> activeDisplayList = new ArrayList<RenderCmd>();
    private volatile ComputerDisplayMetrics displayMetrics = ComputerDisplayMetrics.DEFAULT;
    private volatile float offsetX = 0.0f;
    private volatile float offsetY = 0.0f;
    private volatile float offsetZ = 0.0f;

    public ComputerScreen(ComputerBlockEntity delegate) {
        super(delegate);
    }

    public void updateCommands(List<RenderCmd> newCmds) {
        this.activeDisplayList = newCmds;
    }

    public List<RenderCmd> getActiveDisplayList() {
        return this.activeDisplayList;
    }

    public ComputerDisplayMetrics getDisplayMetrics() {
        return this.displayMetrics;
    }

    public void setDisplayMetrics(ComputerDisplayMetrics displayMetrics) {
        this.displayMetrics = displayMetrics == null ? ComputerDisplayMetrics.DEFAULT : displayMetrics;
    }

    public void setRenderOffset(float x, float y, float z) {
        this.offsetX = this.clampOffset(x);
        this.offsetY = this.clampOffset(y);
        this.offsetZ = this.clampOffset(z);
    }

    public float getOffsetX() {
        return this.offsetX;
    }

    public float getOffsetY() {
        return this.offsetY;
    }

    public float getOffsetZ() {
        return this.offsetZ;
    }

    private float clampOffset(float v) {
        return Math.max(-10.0f, Math.min(10.0f, v));
    }
}

