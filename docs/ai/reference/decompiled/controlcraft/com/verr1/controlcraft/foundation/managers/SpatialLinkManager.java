/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.foundation.api.ISpatialTarget;
import com.verr1.controlcraft.foundation.data.logical.LogicalSpatial;
import com.verr1.controlcraft.utils.VSGetterUtils;
import java.util.Comparator;
import java.util.HashMap;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class SpatialLinkManager {
    private static final int lazyTickRate = 5;
    private static int lazyTick = 0;
    private static final int TICKS_BEFORE_EXPIRED = 2;
    private static final HashMap<ISpatialTarget, Integer> anchors = new HashMap();

    public static void activate(ISpatialTarget anchor) {
        anchors.remove(anchor);
        anchors.put(anchor, 2);
    }

    public static void tickActivated() {
        anchors.entrySet().forEach(e -> e.setValue((Integer)e.getValue() - 1));
        anchors.entrySet().removeIf(e -> (Integer)e.getValue() < 0);
    }

    public static boolean filter(ISpatialTarget x, ISpatialTarget y) {
        if (x.pos().equals((Object)y.pos())) {
            return false;
        }
        if (x.protocol() != y.protocol()) {
            return false;
        }
        if (x.isStatic() && y.isStatic() || !x.isStatic() && !y.isStatic()) {
            return false;
        }
        if (!x.dimensionID().equals(y.dimensionID())) {
            return false;
        }
        return !VSGetterUtils.isOnSameShip(x.levelPos(), y.levelPos());
    }

    public static double distance(ISpatialTarget x, ISpatialTarget y) {
        if (!SpatialLinkManager.filter(x, y)) {
            return 2.147483647E9;
        }
        return SpatialLinkManager.distanceUnchecked(x, y);
    }

    public static double distanceUnchecked(ISpatialTarget x, ISpatialTarget y) {
        return VSGetterUtils.getAbsolutePosition(x.levelPos()).sub((Vector3dc)VSGetterUtils.getAbsolutePosition(y.levelPos()), new Vector3d()).lengthSquared();
    }

    @Nullable
    public static ISpatialTarget link(LogicalSpatial anchor) {
        return anchors.keySet().stream().filter(a -> SpatialLinkManager.filter(a, anchor)).min(Comparator.comparingDouble(a -> SpatialLinkManager.distanceUnchecked(a, anchor))).orElse(null);
    }

    public static void lazyTick() {
        if (--lazyTick > 0) {
            return;
        }
        lazyTick = 5;
        SpatialLinkManager.tickActivated();
    }

    public static void tick() {
        SpatialLinkManager.lazyTick();
    }
}

