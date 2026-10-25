/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.vectors;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

public class Slerp
extends Combinational {
    public Slerp() {
        super(List.of("qx", "qy", "qz", "qw", "tx", "ty", "tz", "tw", "ratio"), List.of(Slerp.x(), Slerp.y(), Slerp.z(), Slerp.w()));
    }

    public static String x() {
        return "x";
    }

    public static String y() {
        return "y";
    }

    public static String z() {
        return "z";
    }

    public static String w() {
        return "w";
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        double qx = inputs.get(0);
        double qy = inputs.get(1);
        double qz = inputs.get(2);
        double qw = inputs.get(3);
        double tx = inputs.get(4);
        double ty = inputs.get(5);
        double tz = inputs.get(6);
        double tw = inputs.get(7);
        double ratio = inputs.get(8);
        Quaterniond lerp = new Quaterniond(qx, qy, qz, qw).slerp((Quaterniondc)new Quaterniond(tx, ty, tz, tw), ratio).normalize();
        return List.of(Double.valueOf(ArrayUtils.nonNan(lerp.x())), Double.valueOf(ArrayUtils.nonNan(lerp.y())), Double.valueOf(ArrayUtils.nonNan(lerp.z())), Double.valueOf(ArrayUtils.nonNan(lerp.w())));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.Q_SLERP;
    }
}

