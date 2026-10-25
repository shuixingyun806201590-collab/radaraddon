/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.PonderScene
 *  com.simibubi.create.foundation.ponder.Selection
 *  com.simibubi.create.foundation.ponder.element.OutlinerElement
 *  com.simibubi.create.foundation.ponder.element.PonderElement
 *  com.simibubi.create.foundation.ponder.instruction.FadeInOutInstruction
 */
package com.verr1.controlcraft.ponder.instructions;

import com.simibubi.create.foundation.ponder.PonderScene;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.OutlinerElement;
import com.simibubi.create.foundation.ponder.element.PonderElement;
import com.simibubi.create.foundation.ponder.instruction.FadeInOutInstruction;
import com.verr1.controlcraft.ponder.elements.PlainTextElement;

public class PlainTextInstruction
extends FadeInOutInstruction {
    private PlainTextElement element;
    private OutlinerElement outline;

    public PlainTextInstruction(PlainTextElement element, int duration) {
        super(duration);
        this.element = element;
    }

    public PlainTextInstruction(PlainTextElement element, int duration, Selection selection) {
        this(element, duration);
        this.outline = new OutlinerElement(o -> selection.makeOutline(o).lineWidth(0.0625f));
    }

    public void tick(PonderScene scene) {
        super.tick(scene);
        if (this.outline != null) {
            this.outline.setColor(this.element.getColor());
        }
    }

    protected void show(PonderScene scene) {
        scene.addElement((PonderElement)this.element);
        this.element.setVisible(true);
        if (this.outline != null) {
            scene.addElement((PonderElement)this.outline);
            this.outline.setFade(1.0f);
            this.outline.setVisible(true);
        }
    }

    protected void hide(PonderScene scene) {
        this.element.setVisible(false);
        if (this.outline != null) {
            this.outline.setFade(0.0f);
            this.outline.setVisible(false);
        }
    }

    protected void applyFade(PonderScene scene, float fade) {
        this.element.setFade(fade);
    }
}

