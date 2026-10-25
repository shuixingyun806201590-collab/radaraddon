package com.verr1.controlcraft.ponder.elements;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.gui.Theme;
import com.simibubi.create.foundation.gui.Theme.Key;
import com.simibubi.create.foundation.gui.element.BoxElement;
import com.simibubi.create.foundation.ponder.PonderLocalization;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.PonderScene;
import com.simibubi.create.foundation.ponder.PonderScene.SceneTransform;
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

public class PlainTextElement extends AnimatedOverlayElement {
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

      if (!(fade < 0.0625F)) {
         SceneTransform transform = scene.getTransform();
         Vec2 sceneToScreen = this.vec != null
            ? transform.sceneToScreen(this.vec, partialTicks)
            : new Vec2((float)screen.f_96543_ / 2.0F, (float)(screen.f_96544_ - 200) / 2.0F + (float)this.y - 8.0F);
         boolean settled = transform.xRotation.settled() && transform.yRotation.settled();
         float pY = settled ? (float)((int)sceneToScreen.f_82471_) : sceneToScreen.f_82471_;
         float yDiff = ((float)screen.f_96544_ / 2.0F - sceneToScreen.f_82471_ - 10.0F) / 100.0F;
         float targetX = (float)screen.f_96543_ * Mth.m_14179_(yDiff * yDiff, 0.75F, 0.625F);
         if (this.nearScene) {
            targetX = Math.min(targetX, sceneToScreen.f_82470_ + 50.0F);
         }

         if (settled) {
            targetX = (float)((int)targetX);
         }

         int textWidth = (int)Math.min((float)screen.f_96543_ - targetX, 180.0F);
         List<FormattedText> lines = screen.getFontRenderer().m_92865_().m_92432_(this.bakedText, textWidth, Style.f_131099_);
         int boxWidth = 0;

         for (FormattedText line : lines) {
            boxWidth = Math.max(boxWidth, screen.getFontRenderer().m_92852_(line));
         }

         int boxHeight = screen.getFontRenderer().m_92920_(this.bakedText, boxWidth);
         PoseStack ms = graphics.m_280168_();
         ms.m_85836_();
         ms.m_252880_(0.0F, pY, 400.0F);
         new BoxElement()
            .withBackground(Theme.c(Key.PONDER_BACKGROUND_FLAT))
            .gradientBorder(Theme.p(Key.TEXT_WINDOW_BORDER))
            .at(targetX - 10.0F, 3.0F, 100.0F)
            .withBounds(boxWidth, boxHeight - 1)
            .render(graphics);
         int brighterColor = Color.mixColors(this.color, -35, 0.5F);
         brighterColor = 16777215 & brighterColor | 0xFF000000;
         if (this.vec != null) {
            ms.m_85836_();
            ms.m_252880_(sceneToScreen.f_82470_, 0.0F, 0.0F);
            double lineTarget = (double)((targetX - sceneToScreen.f_82470_) * fade);
            ms.m_85841_((float)lineTarget, 1.0F, 1.0F);
            graphics.m_280120_(0, 0, 1, 1, -100, brighterColor, brighterColor);
            graphics.m_280120_(0, 1, 1, 2, -100, -11974327, -13027015);
            ms.m_85849_();
         }

         ms.m_252880_(0.0F, 0.0F, 400.0F);

         for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(
               screen.getFontRenderer(),
               lines.get(i).getString(),
               targetX - 10.0F,
               (float)(3 + 9 * i),
               new Color(brighterColor).scaleAlpha(fade).getRGB(),
               false
            );
         }

         ms.m_85849_();
      }
   }

   public int getColor() {
      return this.color;
   }

   public class Builder {
      public PlainTextElement.Builder colored(PonderPalette color) {
         PlainTextElement.this.color = color.getColor();
         return this;
      }

      public PlainTextElement.Builder pointAt(Vec3 vec) {
         PlainTextElement.this.vec = vec;
         return this;
      }

      public PlainTextElement.Builder independent(int y) {
         PlainTextElement.this.y = y;
         return this;
      }

      public PlainTextElement.Builder independent() {
         return this.independent(0);
      }

      public PlainTextElement.Builder text(String defaultText) {
         PlainTextElement.this.textGetter = () -> defaultText;
         return this;
      }

      public PlainTextElement.Builder text(Descriptive<?> descriptive) {
         PlainTextElement.this.textGetter = () -> descriptive.specificFlat().getString();
         return this;
      }

      public PlainTextElement.Builder sharedText(ResourceLocation key) {
         PlainTextElement.this.textGetter = () -> PonderLocalization.getShared(key);
         return this;
      }

      public PlainTextElement.Builder placeNearTarget() {
         PlainTextElement.this.nearScene = true;
         return this;
      }
   }
}
