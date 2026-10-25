/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.api.delegate;

import com.verr1.controlcraft.foundation.data.control.DynamicController;
import com.verr1.controlcraft.foundation.data.control.PID;

public interface IControllerProvider {
    public static final PID DEFAULT_POSITION_MODE_PARAMS = new PID(24.0, 0.0, 14.0);
    public static final PID DEFAULT_VELOCITY_MODE_PARAMS = new PID(10.0, 0.0, 0.0);

    public DynamicController getController();
}

