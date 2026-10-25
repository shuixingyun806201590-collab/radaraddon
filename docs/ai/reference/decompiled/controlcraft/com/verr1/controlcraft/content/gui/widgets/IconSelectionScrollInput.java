/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  com.simibubi.create.foundation.gui.widget.SelectionScrollInput
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class IconSelectionScrollInput
extends SelectionScrollInput {
    private final ScreenElement icon;
    private final ScreenElement hovered;
    private Function<Integer, List<Component>> mutableDescriptions = i -> List.of();
    private final ArrayList<Component> commonDescriptions = new ArrayList();

    public IconSelectionScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon) {
        super(xIn, yIn, widthIn, heightIn);
        this.icon = icon;
        this.hovered = icon;
    }

    public IconSelectionScrollInput(int xIn, int yIn, int widthIn, int heightIn, ScreenElement icon, ScreenElement hovered) {
        super(xIn, yIn, widthIn, heightIn);
        this.icon = icon;
        this.hovered = hovered;
    }

    public IconSelectionScrollInput(SizedScreenElement icon) {
        super(0, 0, icon.width(), icon.height());
        this.icon = icon;
        this.hovered = icon;
    }

    public IconSelectionScrollInput(SizedScreenElement icon, SizedScreenElement hovered) {
        super(0, 0, icon.width(), icon.height());
        this.icon = icon;
        this.hovered = hovered;
    }

    public IconSelectionScrollInput withDescriptions(List<Component> descriptions) {
        this.commonDescriptions.clear();
        this.commonDescriptions.addAll(descriptions);
        return this;
    }

    public IconSelectionScrollInput withDescription(Component description) {
        this.commonDescriptions.clear();
        this.commonDescriptions.add(description);
        return this;
    }

    protected void doRender(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.doRender(graphics, mouseX, mouseY, partialTicks);
        if (this.f_93622_) {
            this.hovered.render(graphics, this.m_252754_(), this.m_252907_());
        } else {
            this.icon.render(graphics, this.m_252754_(), this.m_252907_());
        }
    }

    public IconSelectionScrollInput withOptionDescriptions(Function<Integer, List<Component>> descriptions) {
        this.mutableDescriptions = descriptions;
        return this;
    }

    protected void m_257936_() {
        super.m_257936_();
        List<Component> stateDescriptions = this.mutableDescriptions.apply(this.getState());
        if (!this.commonDescriptions.isEmpty()) {
            this.toolTip.add(Component.m_237115_((String)"tooltip.description").m_130938_(s -> s.m_131136_(Boolean.valueOf(true)).m_131140_(ChatFormatting.GOLD).m_131155_(Boolean.valueOf(true))));
            this.toolTip.addAll(this.commonDescriptions);
        }
        if (!stateDescriptions.isEmpty()) {
            this.toolTip.add(Component.m_237115_((String)"tooltip.forthisoption").m_130938_(s -> s.m_131136_(Boolean.valueOf(true)).m_131140_(ChatFormatting.GOLD).m_131155_(Boolean.valueOf(true))));
            this.toolTip.addAll(stateDescriptions);
        }
    }
}

