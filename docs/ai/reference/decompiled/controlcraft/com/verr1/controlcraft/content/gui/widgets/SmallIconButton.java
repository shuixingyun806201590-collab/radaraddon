/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  com.simibubi.create.foundation.gui.widget.IconButton
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public class SmallIconButton
extends IconButton {
    protected final ScreenElement hovered;

    public SmallIconButton(int x, int y, SizedScreenElement icon) {
        super(x, y, icon.width(), icon.height(), (ScreenElement)icon);
        this.hovered = icon;
    }

    public SmallIconButton(int x, int y, SizedScreenElement icon, SizedScreenElement hovered) {
        super(x, y, icon.width(), icon.height(), (ScreenElement)icon);
        this.hovered = hovered;
    }

    public SmallIconButton(SizedScreenElement icon) {
        super(0, 0, icon.width(), icon.height(), (ScreenElement)icon);
        this.hovered = icon;
    }

    public SmallIconButton(SizedScreenElement icon, SizedScreenElement hovered) {
        super(0, 0, icon.width(), icon.height(), (ScreenElement)icon);
        this.hovered = hovered;
    }

    public void doRender(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (this.f_93624_) {
            if (this.f_93622_) {
                this.hovered.render(graphics, this.m_252754_(), this.m_252907_());
            } else {
                this.icon.render(graphics, this.m_252754_(), this.m_252907_());
            }
        }
    }

    public SmallIconButton withToolTips(List<Component> tooltips) {
        this.getToolTip().clear();
        this.getToolTip().addAll(tooltips);
        return this;
    }
}

