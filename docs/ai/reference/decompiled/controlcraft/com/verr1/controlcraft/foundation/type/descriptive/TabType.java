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

public enum TabType implements Descriptive<TabType>
{
    GENERIC(ComponentUtils.literals("Common Settings"), (Component)Component.m_237113_((String)"Generic")),
    ADVANCE(ComponentUtils.literals("Advanced Settings", "For Detail Monitoring"), (Component)Component.m_237113_((String)"Advanced")),
    REDSTONE(ComponentUtils.literals("Expose Property To Redstone Input"), (Component)Component.m_237113_((String)"Redstone")),
    CONTROLLER(ComponentUtils.literals("Integrated Controller Settings", "Don't Touch It If You Don't Know What It Is"), (Component)Component.m_237113_((String)"Controller")),
    REMOTE(ComponentUtils.literals("Remote Device Panel", "Ask Device To Do Something"), (Component)Component.m_237113_((String)"Remote"));


    private TabType(List<Component> descriptions, Component name) {
        LangUtils.registerDefaultName(TabType.class, this, name);
        LangUtils.registerDefaultDescription(TabType.class, this, descriptions);
    }

    @Override
    public TabType self() {
        return this;
    }

    @Override
    public Class<TabType> clazz() {
        return TabType.class;
    }

    public static void register() {
    }
}

