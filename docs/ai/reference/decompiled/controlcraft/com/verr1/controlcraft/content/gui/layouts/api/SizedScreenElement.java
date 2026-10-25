/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  net.minecraft.client.gui.GuiGraphics
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.simibubi.create.foundation.gui.element.ScreenElement;
import net.minecraft.client.gui.GuiGraphics;

public interface SizedScreenElement
extends ScreenElement {
    public static SizedScreenElement wrap(final ScreenElement element) {
        return new SizedScreenElement(){

            @Override
            public int width() {
                return 0;
            }

            @Override
            public int height() {
                return 0;
            }

            public void render(GuiGraphics guiGraphics, int i, int i1) {
                element.render(guiGraphics, i, i1);
            }
        };
    }

    public static SizedScreenElement wrap(final ScreenElement element, final int w, final int h) {
        return new SizedScreenElement(){

            @Override
            public int width() {
                return w;
            }

            @Override
            public int height() {
                return h;
            }

            public void render(GuiGraphics guiGraphics, int i, int i1) {
                element.render(guiGraphics, i, i1);
            }
        };
    }

    public int width();

    public int height();
}

