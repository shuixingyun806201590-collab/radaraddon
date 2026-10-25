/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public interface ComponentLike
extends LabelProvider {
    @NotNull
    public Component asComponent();

    @Override
    default public FormattedLabel toUILabel() {
        FormattedLabel l = new FormattedLabel(0, 0, this.asComponent());
        l.setText(this.asComponent());
        return l;
    }

    @Override
    default public FormattedLabel toDescriptiveLabel() {
        return this.toUILabel();
    }

    @NotNull
    public static Component tryAsComponent(@NotNull Enum<?> enumValue) {
        return Optional.of(enumValue).filter(ComponentLike.class::isInstance).map(ComponentLike.class::cast).map(ComponentLike::asComponent).orElse((Component)Component.m_237113_((String)enumValue.name()));
    }
}

