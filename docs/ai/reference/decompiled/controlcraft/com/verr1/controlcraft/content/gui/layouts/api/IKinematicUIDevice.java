/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.foundation.data.control.KinematicController;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import org.joml.Vector3dc;

public interface IKinematicUIDevice {
    public KinematicController getController();

    public TargetMode getTargetMode();

    public void setTargetMode(TargetMode var1);

    public double getCompliance();

    public void setCompliance(double var1);

    public Vector3dc getSelfOffset();

    public Vector3dc getCompOffset();

    public void setSelfOffset(Vector3dc var1);

    public void setCompOffset(Vector3dc var1);
}

