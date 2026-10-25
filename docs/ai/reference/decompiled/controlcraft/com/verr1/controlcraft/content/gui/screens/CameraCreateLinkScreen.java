/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AbstractSimiScreen
 *  com.simibubi.create.foundation.gui.widget.IconButton
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.AbstractWidget
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.components.events.GuiEventListener
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.screens;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.screens.CameraLinkScreen;
import com.verr1.controlcraft.content.gui.widgets.SmallIconButton;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class CameraCreateLinkScreen
extends AbstractSimiScreen {
    private final BlockPos pos;
    private final SizedScreenElement background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_ONE_LINE;
    private final IconButton dump = (IconButton)new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_NO, ControlCraftGuiTextures.SMALL_BUTTON_NO_PRESSED).withToolTips(MiscDescription.DUMP.specific()).withCallback(this::dump);
    private final EditBox name;

    public CameraCreateLinkScreen(BlockPos pos) {
        this.name = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 120, 10, (Component)Component.m_237113_((String)"Camera Link Name"));
        this.pos = pos;
    }

    protected void m_7856_() {
        this.setWindowSize(this.background.width(), this.background.height());
        super.m_7856_();
        this.name.m_252865_(this.guiLeft + 10);
        this.name.m_253211_(this.guiTop + 5);
        this.dump.m_252865_(this.guiLeft + this.windowWidth - 20);
        this.dump.m_253211_(this.guiTop + 4);
        this.addRenderableWidgets((GuiEventListener[])new AbstractWidget[]{this.dump, this.name});
    }

    public void m_7379_() {
        super.m_7379_();
        this.confirm();
    }

    public void dump() {
        this.m_7379_();
    }

    private void confirm() {
        CameraLinkScreen.AddLink(this.pos, this.name.m_94155_());
    }

    protected void renderWindow(GuiGraphics graphics, int i, int i1, float v) {
        this.background.render(graphics, this.guiLeft, this.guiTop);
    }
}

