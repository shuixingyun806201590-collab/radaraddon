/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.simibubi.create.foundation.gui.widget.Label;
import java.util.List;
import net.minecraft.network.chat.Component;

public interface TitleLabelProvider {
    public Label title();

    default public Label[] titles() {
        return new Label[]{this.title()};
    }

    default public TitleLabelProvider withTooltip(Component ... tooltip) {
        this.title().getToolTip().addAll(List.of(tooltip));
        return this;
    }

    default public TitleLabelProvider withTooltip(List<Component> tooltip) {
        this.title().getToolTip().addAll(tooltip);
        return this;
    }
}

