/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.verr1.controlcraft.content.gui.layouts.TabSwitch;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.SwitchableTab;
import com.verr1.controlcraft.content.gui.widgets.PressableIconButton;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class TabIconButton
extends PressableIconButton {
    private final SwitchableTab boundTab;
    private final TabSwitch manager;

    public TabIconButton(int x, int y, SizedScreenElement released, SizedScreenElement pressed, @NotNull SwitchableTab tab, @NotNull TabSwitch manager) {
        super(x, y, released, pressed);
        this.boundTab = tab;
        this.manager = manager;
        this.withCallback(() -> this.manager.setCurrentTab(this.boundTab, true));
    }

    public TabIconButton withTooltip(List<Component> tooltip) {
        this.getToolTip().addAll(tooltip);
        return this;
    }
}

