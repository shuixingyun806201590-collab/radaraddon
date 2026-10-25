/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.systems.RenderSystem
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.AbstractButton
 *  net.minecraft.client.gui.narration.NarratedElementType
 *  net.minecraft.client.gui.narration.NarrationElementOutput
 *  net.minecraft.network.chat.Component
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.verr1.controlcraft.content.gui.layouts.api.Identifiable;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class SmallCheckbox
extends AbstractButton
implements Identifiable<String> {
    private static final ControlCraftGuiTextures BUTTON_ON = ControlCraftGuiTextures.SMALL_BUTTON_GREEN;
    private static final ControlCraftGuiTextures BUTTON_OFF = ControlCraftGuiTextures.SMALL_BUTTON_RED;
    private static final int TEXT_COLOR = 0xE0E0E0;
    private boolean selected;
    private final boolean showLabel;
    private String id = "";
    private Function<SmallCheckbox, Boolean> callback = s -> false;

    public SmallCheckbox(int x, int y, int xl, int yl, Component message, boolean checked) {
        this(x, y, xl, yl, message, checked, true);
    }

    public SmallCheckbox() {
        this(0, 0, 10, 10, (Component)Component.m_237113_((String)""), true);
    }

    public SmallCheckbox(int p_93833_, int p_93834_, int p_93835_, int p_93836_, Component p_93837_, boolean p_93838_, boolean p_93839_) {
        super(p_93833_, p_93834_, p_93835_, p_93836_, p_93837_);
        this.selected = p_93838_;
        this.showLabel = p_93839_;
    }

    public SmallCheckbox withID(String id) {
        this.id = id;
        return this;
    }

    public SmallCheckbox withCallback(Function<SmallCheckbox, Boolean> callback) {
        this.callback = callback;
        return this;
    }

    public void m_5691_() {
        boolean cancel = this.callback.apply(this);
        if (cancel) {
            return;
        }
        this.selected = !this.selected;
    }

    public boolean selected() {
        return this.selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public void m_168797_(NarrationElementOutput p_260253_) {
        p_260253_.m_169146_(NarratedElementType.TITLE, (Component)this.m_5646_());
        if (this.f_93623_) {
            if (this.m_93696_()) {
                p_260253_.m_169146_(NarratedElementType.USAGE, (Component)Component.m_237115_((String)"narration.checkbox.usage.focused"));
            } else {
                p_260253_.m_169146_(NarratedElementType.USAGE, (Component)Component.m_237115_((String)"narration.checkbox.usage.hovered"));
            }
        }
    }

    public void m_87963_(GuiGraphics graphics, int p_282925_, int mouse_x, float mouse_y) {
        Minecraft minecraft = Minecraft.m_91087_();
        RenderSystem.enableDepthTest();
        Font font = minecraft.f_91062_;
        graphics.m_280246_(1.0f, 1.0f, 1.0f, this.f_93625_);
        RenderSystem.enableBlend();
        if (this.selected) {
            graphics.m_280218_(SmallCheckbox.BUTTON_ON.location, this.m_252754_(), this.m_252907_(), SmallCheckbox.BUTTON_ON.startX, SmallCheckbox.BUTTON_ON.startY, SmallCheckbox.BUTTON_ON.width, SmallCheckbox.BUTTON_ON.height);
        } else {
            graphics.m_280218_(SmallCheckbox.BUTTON_OFF.location, this.m_252754_(), this.m_252907_(), SmallCheckbox.BUTTON_OFF.startX, SmallCheckbox.BUTTON_OFF.startY, SmallCheckbox.BUTTON_OFF.width, SmallCheckbox.BUTTON_OFF.height);
        }
        graphics.m_280246_(1.0f, 1.0f, 1.0f, 1.0f);
        if (this.showLabel && this.f_93622_ && !this.m_6035_().getString().isEmpty()) {
            graphics.m_280666_(font, List.of(this.m_6035_()), p_282925_, mouse_x);
        }
    }

    @Override
    public String id() {
        return this.id;
    }
}

