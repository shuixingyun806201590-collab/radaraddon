/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum MiscDescription implements Descriptive<MiscDescription>
{
    KINEMATIC_TOOLTIP_MOTTO(ComponentUtils.literals("Does Not Respect Physics", "But At What Cost?")),
    KINEMATIC_TOOLTIP_CAUTION(ComponentUtils.literals("DO NOT DESTROY A Ship", "Which is Connected By This Device", "Otherwise Physics Thread May Crash")),
    CAUTION(ComponentUtils.literals("CAUTION: ")),
    DUMP(ComponentUtils.literals("Dump Settings")),
    AS_REDSTONE_INPUT(ComponentUtils.literals("Receive Direct Redstone Input")),
    REVERSE_INPUT(ComponentUtils.literals("Integrated Negate")),
    TURN_ON(ComponentUtils.literals("Enable This Channel")),
    CONTROLCRAFT(ComponentUtils.literals("Control Craft")),
    SUGGEST_PATCHOULI(ComponentUtils.literals("Install Patchouli Books to see the ControlCraft Guide")),
    FACE_BOUND(ComponentUtils.literals("Face Bound Input"));


    private MiscDescription(List<Component> descriptions) {
        LangUtils.registerDefaultDescription(MiscDescription.class, this, descriptions);
    }

    @Override
    public MiscDescription self() {
        return this;
    }

    @Override
    public Class<MiscDescription> clazz() {
        return MiscDescription.class;
    }

    public static void register() {
    }
}

