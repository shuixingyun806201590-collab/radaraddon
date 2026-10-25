/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  com.simibubi.create.foundation.gui.widget.IconButton
 *  net.minecraft.client.gui.GuiGraphics
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.utils.LatchBoolean;
import net.minecraft.client.gui.GuiGraphics;

public class PressableIconButton
extends IconButton {
    protected final ScreenElement pressed;
    protected final ScreenElement released;
    protected final LatchBoolean pressedLatch = new LatchBoolean(5);

    public PressableIconButton(int x, int y, ScreenElement released, ScreenElement pressed) {
        super(x, y, released);
        this.released = released;
        this.pressed = pressed;
    }

    public void tick() {
        super.tick();
        this.pressedLatch.tick();
    }

    public void m_5716_(double mouseX, double mouseY) {
        super.m_5716_(mouseX, mouseY);
        this.pressedLatch.latch();
    }

    public void doRender(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (this.f_93624_) {
            boolean bl = this.f_93622_ = mouseX >= this.m_252754_() && mouseY >= this.m_252907_() && mouseX < this.m_252754_() + this.f_93618_ && mouseY < this.m_252907_() + this.f_93619_;
            if (this.pressedLatch.peek() || this.f_93622_) {
                this.pressed.render(graphics, this.m_252754_() + 1, this.m_252907_() + 1);
            } else {
                this.released.render(graphics, this.m_252754_() + 1, this.m_252907_() + 1);
            }
        }
    }
}

