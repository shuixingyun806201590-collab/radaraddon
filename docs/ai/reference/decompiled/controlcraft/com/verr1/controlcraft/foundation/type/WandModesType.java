/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type;

import com.verr1.controlcraft.content.gui.wand.mode.WandCompileMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandDelinkMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandDestroyAllConstrainMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandDestroyConstrainMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandJointAssembleMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandJointConnectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandLinkMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandServoAssembleMode;
import com.verr1.controlcraft.content.gui.wand.mode.WandSliderAssembleMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import java.util.HashMap;
import net.minecraft.network.chat.Component;

public enum WandModesType {
    HINGE,
    SERVO,
    JOINT,
    DESTROY,
    DESTROY_ALL,
    SLIDER,
    LINK,
    DELINK,
    COMPILE;

    public static final HashMap<WandModesType, IWandMode> modeOf;
    public String langKey = this.name().toLowerCase();

    public static IWandMode modeOf(WandModesType type) {
        return modeOf.get((Object)type);
    }

    public Component tickCallBackInfo(WandAbstractMultipleSelectionMode.State state) {
        return Component.m_237115_((String)("wand.mode.callback." + state.name().toLowerCase() + "." + this.langKey));
    }

    static {
        modeOf = new HashMap();
        WandServoAssembleMode.createInstance();
        WandJointAssembleMode.createInstance();
        WandSliderAssembleMode.createInstance();
        WandJointConnectionMode.createInstance();
        WandDestroyConstrainMode.createInstance();
        WandDestroyAllConstrainMode.createInstance();
        WandLinkMode.createInstance();
        WandDelinkMode.createInstance();
        WandCompileMode.createInstance();
        modeOf.put(HINGE, WandJointConnectionMode.instance);
        modeOf.put(DESTROY, WandDestroyConstrainMode.instance);
        modeOf.put(DESTROY_ALL, WandDestroyAllConstrainMode.instance);
        modeOf.put(SERVO, WandServoAssembleMode.instance);
        modeOf.put(JOINT, WandJointAssembleMode.instance);
        modeOf.put(SLIDER, WandSliderAssembleMode.instance);
        modeOf.put(LINK, WandLinkMode.instance);
        modeOf.put(DELINK, WandDelinkMode.instance);
        modeOf.put(COMPILE, WandCompileMode.instance);
    }
}

