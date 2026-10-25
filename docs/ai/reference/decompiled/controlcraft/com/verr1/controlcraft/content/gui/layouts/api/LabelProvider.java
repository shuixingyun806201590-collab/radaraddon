/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Style
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Style;

public interface LabelProvider {
    public FormattedLabel toDescriptiveLabel();

    public FormattedLabel toUILabel();

    default public LabelProvider convertTo(UnaryOperator<Style> style) {
        return Converter.convert(this, style);
    }
}

