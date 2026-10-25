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

public enum CheatMode implements Descriptive<CheatMode>
{
    NONE(ComponentUtils.literals("No Cheats")),
    NO_REPULSE(ComponentUtils.literals("No Repulse Of Control Torque / Force")),
    NO_GRAVITY(ComponentUtils.literals("Eliminate Loaded Ship Gravity")),
    ALL(ComponentUtils.literals("All Cheats"));


    private CheatMode(List<Component> description) {
        LangUtils.registerDefaultName(CheatMode.class, this, (Component)Component.m_237113_((String)this.name()));
        LangUtils.registerDefaultDescription(CheatMode.class, this, description);
    }

    public boolean shouldEliminateGravity() {
        return this == NO_GRAVITY || this == ALL;
    }

    public boolean shouldNoRepulse() {
        return this == NO_REPULSE || this == ALL;
    }

    @Override
    public CheatMode self() {
        return this;
    }

    @Override
    public Class<CheatMode> clazz() {
        return CheatMode.class;
    }

    public static void register() {
        LangUtils.registerDefaultDescription(CheatMode.class, ComponentUtils.literals("Some Convenience"));
    }
}

