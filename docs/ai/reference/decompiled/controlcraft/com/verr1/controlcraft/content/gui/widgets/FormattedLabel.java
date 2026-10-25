/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.systems.RenderSystem
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 *  net.minecraft.network.chat.MutableComponent
 *  net.minecraft.network.chat.Style
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.foundation.gui.widget.Label;
import java.util.Collection;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

public class FormattedLabel
extends Label {
    public FormattedLabel(int x, int y, Component text) {
        super(x, y, text);
    }

    public FormattedLabel() {
        super(0, 0, (Component)Component.m_237113_((String)""));
    }

    public FormattedLabel withToolTip(Component tooltip) {
        this.toolTip.add(tooltip);
        return this;
    }

    public FormattedLabel withToolTips(Collection<Component> tooltip) {
        this.toolTip.addAll(tooltip);
        return this;
    }

    public FormattedLabel withTextStyle(UnaryOperator<Style> style) {
        this.setText((Component)this.text.m_6881_().m_130938_(style));
        return this;
    }

    public FormattedLabel setText(Component text) {
        this.text = text;
        this.m_93674_(this.font.m_92852_((FormattedText)text));
        return this;
    }

    public FormattedLabel withWidth(int width) {
        this.m_93674_(width);
        return this;
    }

    public void setTextOnly(Component text) {
        this.text = text;
    }

    protected void doRender(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (this.text != null && !this.text.getString().isEmpty()) {
            RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)1.0f);
            MutableComponent copy = this.text.m_6881_();
            if (this.suffix != null && !this.suffix.isEmpty()) {
                copy.m_130946_(this.suffix);
            }
            graphics.m_280614_(this.font, (Component)copy, this.m_252754_(), this.m_252907_(), this.color, this.hasShadow);
        }
    }
}

