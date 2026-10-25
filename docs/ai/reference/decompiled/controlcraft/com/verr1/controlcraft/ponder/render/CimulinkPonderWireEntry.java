/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.ponder.render;

import com.verr1.controlcraft.foundation.data.render.CimulinkWireEntry;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3dc;

public class CimulinkPonderWireEntry
extends CimulinkWireEntry {
    public CimulinkPonderWireEntry(Vector3dc start, Vector3dc end, Vector3dc startDirection, Vector3dc endDirection) {
        super(start, end, startDirection, endDirection, 0.067f, 20);
    }

    @Override
    public Matrix4dc transformAt(Vector3dc v) {
        return new Matrix4d();
    }

    @Override
    public void checkAlways() {
    }
}

