/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum LockMode implements Descriptive<LockMode>
{
    ON(ComponentUtils.literals("Auto Lock When:", " .Target Speed = 0", " .Target Angle Reached")),
    OFF(ComponentUtils.literals("No Lock"));


    private LockMode(List<Component> descriptions) {
        LangUtils.registerDefaultName(LockMode.class, this, (Component)Component.m_237113_((String)this.name()));
        LangUtils.registerDefaultDescription(LockMode.class, this, descriptions);
    }

    @Override
    @NotNull
    public Component asComponent() {
        return Component.m_237113_((String)this.name());
    }

    @Override
    public LockMode self() {
        return this;
    }

    @Override
    public Class<LockMode> clazz() {
        return LockMode.class;
    }

    public static void register() {
        LangUtils.registerDefaultDescription(LockMode.class, ComponentUtils.literals("Clever Locking"));
    }
}

