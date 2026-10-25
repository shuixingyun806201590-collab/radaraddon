/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.compact.createbigcannons.impl;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant;
import com.verr1.controlcraft.mixinducks.ICannonDuck;
import org.jetbrains.annotations.NotNull;

public class CannonMountPlant
extends MutablePlant {
    private boolean latestValue = false;
    private boolean positiveEdgeHandled = true;
    private boolean negativeEdgeHandled = true;
    private final ICannonDuck cached;

    protected CannonMountPlant(@NotNull ICannonDuck cannon) {
        super(new MutablePlant.builder().out("pitch", $ -> cannon.controlCraft$getPitch()).out("yaw", $ -> cannon.controlCraft$getYaw()).in("fire", (self, v) -> ((CannonMountPlant)self).handleSample((double)v)));
        this.cached = cannon;
    }

    public static void handlePositiveEdge(CannonMountPlant self, ICannonDuck cannon) {
        self.scheduleTick(() -> {
            self.positiveEdgeHandled = true;
            cannon.controlCraft$fire(15, true);
        });
    }

    public static void handleNegativeEdge(CannonMountPlant self, ICannonDuck cannon) {
        self.scheduleTick(() -> {
            self.negativeEdgeHandled = true;
            cannon.controlCraft$fire(0, true);
        });
    }

    public void handleSample(double v) {
        boolean latestSample;
        boolean bl = latestSample = v > 0.5;
        if (latestSample && !this.latestValue && this.positiveEdgeHandled) {
            CannonMountPlant.handlePositiveEdge(this, this.cached);
        }
        if (!latestSample && this.latestValue && this.negativeEdgeHandled) {
            CannonMountPlant.handleNegativeEdge(this, this.cached);
        }
        this.latestValue = latestSample;
    }

    public void scheduleTick(Runnable task) {
        if (ControlCraftServer.onMainThread()) {
            task.run();
        } else {
            ControlCraftServer.SERVER_EXECUTOR.execute(task);
        }
    }
}

