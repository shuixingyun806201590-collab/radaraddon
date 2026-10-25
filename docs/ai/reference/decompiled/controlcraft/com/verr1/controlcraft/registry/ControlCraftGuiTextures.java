/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.systems.RenderSystem
 *  com.simibubi.create.foundation.gui.UIRenderHelper
 *  com.simibubi.create.foundation.utility.Color
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.registry;

import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.foundation.gui.UIRenderHelper;
import com.simibubi.create.foundation.utility.Color;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public enum ControlCraftGuiTextures implements SizedScreenElement
{
    SIMPLE_BACKGROUND_QUARTER("simple_background_5_6", 166, 133),
    SIMPLE_BACKGROUND_LARGE("simple_background_large", 256, 133),
    SIMPLE_BACKGROUND_ONE_LINE("simple_background_one_line", 160, 29),
    SMALL_BUTTON_GREEN("icons10x10", 2, 50, 9, 13),
    SMALL_BUTTON_SELECTION("icons10x10", 12, 50, 9, 13),
    SMALL_BUTTON_NO("icons10x10", 22, 50, 9, 13),
    SMALL_BUTTON_YES("icons10x10", 32, 50, 9, 13),
    SMALL_BUTTON_RED("icons10x10", 2, 64, 9, 13),
    SMALL_BUTTON_GREEN_PRESSED("icons10x10", 2, 64, 9, 13),
    SMALL_BUTTON_SELECTION_PRESSED("icons10x10", 12, 64, 9, 13),
    SMALL_BUTTON_NO_PRESSED("icons10x10", 22, 64, 9, 13),
    SMALL_BUTTON_YES_PRESSED("icons10x10", 32, 64, 9, 13),
    TAB_BAR("tab_bar", 0, 0, 166, 30),
    YES("icons10x10", 2, 2, 18, 18),
    YES_DOWN("icons10x10", 2, 24, 18, 18),
    REFRESH("icons10x10", 22, 2, 18, 18),
    REFRESH_DOWN("icons10x10", 22, 24, 18, 18),
    TOOL("icons10x10", 42, 2, 18, 18),
    TOOL_DOWN("icons10x10", 42, 24, 18, 18);

    public static final int FONT_COLOR = 5726074;
    public final ResourceLocation location;
    public final int width;
    public final int height;
    public final int startX;
    public final int startY;

    private ControlCraftGuiTextures(String location, int width, int height) {
        this(location, 0, 0, width, height);
    }

    private ControlCraftGuiTextures(int startX, int startY) {
        this("icons", startX * 16, startY * 16, 16, 16);
    }

    private ControlCraftGuiTextures(String location, int startX, int startY, int width, int height) {
        this("vscontrolcraft", location, startX, startY, width, height);
    }

    private ControlCraftGuiTextures(String namespace, String location, int startX, int startY, int width, int height) {
        this.location = new ResourceLocation(namespace, "textures/gui/" + location + ".png");
        this.width = width;
        this.height = height;
        this.startX = startX;
        this.startY = startY;
    }

    @OnlyIn(value=Dist.CLIENT)
    public void bind() {
        RenderSystem.setShaderTexture((int)0, (ResourceLocation)this.location);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void render(GuiGraphics graphics, int x, int y) {
        graphics.m_280218_(this.location, x, y, this.startX, this.startY, this.width, this.height);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void render(GuiGraphics graphics, int x, int y, Color c) {
        this.bind();
        UIRenderHelper.drawColoredTexture((GuiGraphics)graphics, (Color)c, (int)x, (int)y, (int)this.startX, (int)this.startY, (int)this.width, (int)this.height);
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }
}

