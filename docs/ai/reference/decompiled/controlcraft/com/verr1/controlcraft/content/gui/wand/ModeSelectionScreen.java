/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.platform.Window
 *  com.mojang.blaze3d.systems.RenderSystem
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.simibubi.create.AllKeys
 *  com.simibubi.create.foundation.gui.AllGuiTextures
 *  com.simibubi.create.foundation.utility.Components
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.network.chat.Component
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.wand;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.utility.Components;
import com.verr1.controlcraft.foundation.type.descriptive.WandGUIModesType;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class ModeSelectionScreen
extends Screen {
    public final String scrollToCycle = Component.m_237115_((String)"wand.gui.cycle").getString();
    public final String holdToFocus = "gui.toolmenu.focusKey";
    protected List<WandGUIModesType> modes;
    protected Consumer<WandGUIModesType> callback;
    public boolean focused;
    private float yOffset;
    protected int selection;
    private boolean initialized;
    protected int w;
    protected int h;

    public ModeSelectionScreen(List<WandGUIModesType> modes, Consumer<WandGUIModesType> callback) {
        super((Component)Components.literal((String)"Tool Selection"));
        this.f_96541_ = Minecraft.m_91087_();
        this.modes = modes;
        this.callback = callback;
        this.focused = false;
        this.yOffset = 0.0f;
        this.selection = 0;
        this.initialized = false;
        callback.accept(modes.get(this.selection));
        this.w = Math.max(330, 220);
        this.h = 30;
    }

    public void setSelectedElement(WandGUIModesType mode) {
        if (!this.modes.contains(mode)) {
            return;
        }
        this.selection = this.modes.indexOf(mode);
    }

    public void cycle(int direction) {
        this.selection += direction < 0 ? 1 : -1;
        this.selection = (this.selection + this.modes.size()) % this.modes.size();
    }

    private void draw(GuiGraphics graphics, float partialTicks) {
        PoseStack matrixStack = graphics.m_280168_();
        if (this.f_96541_ == null) {
            return;
        }
        Window mainWindow = this.f_96541_.m_91268_();
        if (!this.initialized) {
            this.m_6575_(this.f_96541_, mainWindow.m_85445_(), mainWindow.m_85446_());
        }
        int x = (mainWindow.m_85445_() - this.w) / 2 + 15;
        int y = mainWindow.m_85446_() - this.h - 75;
        matrixStack.m_85836_();
        matrixStack.m_252880_(0.0f, -this.yOffset, this.focused ? 100.0f : 0.0f);
        AllGuiTextures gray = AllGuiTextures.HUD_BACKGROUND;
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)(this.focused ? 0.875f : 0.5f));
        graphics.m_280163_(gray.location, x - 15, y, (float)gray.startX, (float)gray.startY, this.w, this.h, gray.width, gray.height);
        float toolTipAlpha = this.yOffset / 10.0f;
        List<Component> toolTip = this.modes.get(this.selection).specific();
        int stringAlphaComponent = (int)(toolTipAlpha * 255.0f) << 24;
        if (toolTipAlpha > 0.25f) {
            RenderSystem.setShaderColor((float)0.7f, (float)0.7f, (float)0.8f, (float)toolTipAlpha);
            graphics.m_280163_(gray.location, x - 15, y + 33, (float)gray.startX, (float)gray.startY, this.w, this.h + 22, gray.width, gray.height);
            RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)1.0f);
            if (toolTip.size() > 0) {
                graphics.m_280614_(this.f_96547_, toolTip.get(0), x - 10, y + 38, 0xEEEEEE + stringAlphaComponent, false);
            }
            if (toolTip.size() > 1) {
                graphics.m_280614_(this.f_96547_, toolTip.get(1), x - 10, y + 50, 0xCCDDFF + stringAlphaComponent, false);
            }
            if (toolTip.size() > 2) {
                graphics.m_280614_(this.f_96547_, toolTip.get(2), x - 10, y + 60, 0xCCDDFF + stringAlphaComponent, false);
            }
            if (toolTip.size() > 3) {
                graphics.m_280614_(this.f_96547_, toolTip.get(3), x - 10, y + 72, 0xCCCCDD + stringAlphaComponent, false);
            }
        }
        RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)1.0f);
        if (this.modes.size() > 1) {
            String keyName = AllKeys.TOOL_MENU.getBoundKey();
            int width = this.f_96541_.m_91268_().m_85445_();
            if (!this.focused) {
                graphics.m_280137_(this.f_96541_.f_91062_, Component.m_237115_((String)"wand.gui.cycle").getString(), width / 2, y - 10, 0xCCDDFF);
            } else {
                graphics.m_280137_(this.f_96541_.f_91062_, Component.m_237115_((String)"wand.gui.cycle").getString(), width / 2, y - 10, 0xCCDDFF);
            }
        } else {
            x += 65;
        }
        for (int i = 0; i < this.modes.size(); ++i) {
            float alpha;
            RenderSystem.enableBlend();
            matrixStack.m_85836_();
            float f = alpha = this.focused ? 1.0f : 0.2f;
            if (i == this.selection) {
                matrixStack.m_252880_(0.0f, -10.0f, 0.0f);
                RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)1.0f);
                graphics.m_280653_(this.f_96541_.f_91062_, this.modes.get(i).asComponent(), x + i * 50 + 24, y + 28, 0xCCDDFF);
                alpha = 1.0f;
            }
            RenderSystem.setShaderColor((float)0.0f, (float)0.0f, (float)0.0f, (float)alpha);
            this.modes.get(i).getIcon().render(graphics, x + i * 50 + 16, y + 12);
            RenderSystem.setShaderColor((float)1.0f, (float)1.0f, (float)1.0f, (float)alpha);
            this.modes.get(i).getIcon().render(graphics, x + i * 50 + 16, y + 11);
            matrixStack.m_85849_();
        }
        RenderSystem.disableBlend();
        matrixStack.m_85849_();
    }

    public void update() {
        this.yOffset = this.focused ? (this.yOffset += (10.0f - this.yOffset) * 0.1f) : (this.yOffset *= 0.9f);
    }

    public void renderPassive(GuiGraphics graphics, float partialTicks) {
        this.draw(graphics, partialTicks);
    }

    public void m_7379_() {
        this.callback.accept(this.modes.get(this.selection));
    }

    protected void m_7856_() {
        super.m_7856_();
        this.initialized = true;
    }
}

