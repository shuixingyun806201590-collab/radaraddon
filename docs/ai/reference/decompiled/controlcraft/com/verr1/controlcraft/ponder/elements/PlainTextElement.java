/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.simibubi.create.foundation.gui.Theme
 *  com.simibubi.create.foundation.gui.Theme$Key
 *  com.simibubi.create.foundation.gui.element.BoxElement
 *  com.simibubi.create.foundation.ponder.PonderLocalization
 *  com.simibubi.create.foundation.ponder.PonderPalette
 *  com.simibubi.create.foundation.ponder.PonderScene
 *  com.simibubi.create.foundation.ponder.PonderScene$SceneTransform
 *  com.simibubi.create.foundation.ponder.element.AnimatedOverlayElement
 *  com.simibubi.create.foundation.ponder.ui.PonderUI
 *  com.simibubi.create.foundation.utility.Color
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.FormattedText
 *  net.minecraft.network.chat.Style
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.util.Mth
 *  net.minecraft.world.phys.Vec2
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.ponder.elements;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.gui.Theme;
import com.simibubi.create.foundation.gui.element.BoxElement;
import com.simibubi.create.foundation.ponder.PonderLocalization;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.PonderScene;
import com.simibubi.create.foundation.ponder.element.AnimatedOverlayElement;
import com.simibubi.create.foundation.ponder.ui.PonderUI;
import com.simibubi.create.foundation.utility.Color;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public class PlainTextElement
extends AnimatedOverlayElement {
    Supplier<String> textGetter = () -> "(?) No text was provided";
    String bakedText;
    int y;
    Vec3 vec;
    boolean nearScene = false;
    int color = PonderPalette.WHITE.getColor();

    protected void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float partialTicks, float fade) {
        if (this.bakedText == null) {
            this.bakedText = this.textGetter.get();
        }
        if (fade < 0.0625f) {
            return;
        }
        PonderScene.SceneTransform transform = scene.getTransform();
        Vec2 sceneToScreen = this.vec != null ? transform.sceneToScreen(this.vec, partialTicks) : new Vec2((float)screen.f_96543_ / 2.0f, (float)(screen.f_96544_ - 200) / 2.0f + (float)this.y - 8.0f);
        boolean settled = transform.xRotation.settled() && transform.yRotation.settled();
        float pY = settled ? (float)((int)sceneToScreen.f_82471_) : sceneToScreen.f_82471_;
        float yDiff = ((float)screen.f_96544_ / 2.0f - sceneToScreen.f_82471_ - 10.0f) / 100.0f;
        float targetX = (float)screen.f_96543_ * Mth.m_14179_((float)(yDiff * yDiff), (float)0.75f, (float)0.625f);
        if (this.nearScene) {
            targetX = Math.min(targetX, sceneToScreen.f_82470_ + 50.0f);
        }
        if (settled) {
            targetX = (int)targetX;
        }
        int textWidth = (int)Math.min((float)screen.f_96543_ - targetX, 180.0f);
        List lines = screen.getFontRenderer().m_92865_().m_92432_(this.bakedText, textWidth, Style.f_131099_);
        int boxWidth = 0;
        for (FormattedText line : lines) {
            boxWidth = Math.max(boxWidth, screen.getFontRenderer().m_92852_(line));
        }
        int boxHeight = screen.getFontRenderer().m_92920_(this.bakedText, boxWidth);
        PoseStack ms = graphics.m_280168_();
        ms.m_85836_();
        ms.m_252880_(0.0f, pY, 400.0f);
        new BoxElement().withBackground(Theme.c((Theme.Key)Theme.Key.PONDER_BACKGROUND_FLAT)).gradientBorder(Theme.p((Theme.Key)Theme.Key.TEXT_WINDOW_BORDER)).at(targetX - 10.0f, 3.0f, 100.0f).withBounds(boxWidth, boxHeight - 1).render(graphics);
        int brighterColor = Color.mixColors((int)this.color, (int)-35, (float)0.5f);
        brighterColor = 0xFFFFFF & brighterColor | 0xFF000000;
        if (this.vec != null) {
            ms.m_85836_();
            ms.m_252880_(sceneToScreen.f_82470_, 0.0f, 0.0f);
            double lineTarget = (targetX - sceneToScreen.f_82470_) * fade;
            ms.m_85841_((float)lineTarget, 1.0f, 1.0f);
            graphics.m_280120_(0, 0, 1, 1, -100, brighterColor, brighterColor);
            graphics.m_280120_(0, 1, 1, 2, -100, -11974327, -13027015);
            ms.m_85849_();
        }
        ms.m_252880_(0.0f, 0.0f, 400.0f);
        for (int i = 0; i < lines.size(); ++i) {
            graphics.drawString(screen.getFontRenderer(), ((FormattedText)lines.get(i)).getString(), targetX - 10.0f, (float)(3 + 9 * i), new Color(brighterColor).scaleAlpha(fade).getRGB(), false);
        }
        ms.m_85849_();
    }

    public int getColor() {
        return this.color;
    }

    public class Builder {
        public Builder colored(PonderPalette color) {
            PlainTextElement.this.color = color.getColor();
            return this;
        }

        public Builder pointAt(Vec3 vec) {
            PlainTextElement.this.vec = vec;
            return this;
        }

        public Builder independent(int y) {
            PlainTextElement.this.y = y;
            return this;
        }

        public Builder independent() {
            return this.independent(0);
        }

        public Builder text(String defaultText) {
            PlainTextElement.this.textGetter = () -> defaultText;
            return this;
        }

        public Builder text(Descriptive<?> descriptive) {
            PlainTextElement.this.textGetter = () -> descriptive.specificFlat().getString();
            return this;
        }

        public Builder sharedText(ResourceLocation key) {
            PlainTextElement.this.textGetter = () -> PonderLocalization.getShared((ResourceLocation)key);
            return this;
        }

        public Builder placeNearTarget() {
            PlainTextElement.this.nearScene = true;
            return this;
        }
    }
}

