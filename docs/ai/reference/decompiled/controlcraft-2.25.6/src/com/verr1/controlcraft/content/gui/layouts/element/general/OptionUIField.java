package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.widgets.DescriptiveScrollInput;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class OptionUIField<T extends Enum<?> & Descriptive<?>> extends TypedUIPort<T> implements TitleLabelProvider {
   FormattedLabel title;
   FormattedLabel value = new FormattedLabel(0, 0, Component.m_237113_("LLLLL"));
   DescriptiveScrollInput<T> options;
   List<OptionUIField.SwitchListener<T>> onOptionSwitch = new ArrayList<>();

   public OptionUIField(BlockPos boundPos, NetworkKey key, Class<T> clazz, LabelProvider titleText) {
      super(boundPos, key, clazz, tryGetDefault(clazz));
      this.options = new DescriptiveScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, clazz);
      this.title = titleText.toDescriptiveLabel();
      this.lateInit();
   }

   public OptionUIField(BlockPos boundPos, NetworkKey key, Class<T> clazz, T[] scope, LabelProvider titleText) {
      super(boundPos, key, clazz, tryGetDefault(clazz));
      this.options = new DescriptiveScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, clazz);
      this.options.withValues(scope);
      this.title = titleText.toDescriptiveLabel();
      this.lateInit();
   }

   private static <T> T tryGetDefault(Class<T> clazz) {
      try {
         return clazz.getEnumConstants()[0];
      } catch (IndexOutOfBoundsException var2) {
         ControlCraft.LOGGER.error("class: {} does not contain any enum constant !!!", clazz.getName());
         return null;
      }
   }

   public OptionUIField<T> onOptionSwitch(OptionUIField.SwitchListener<T> listener) {
      this.onOptionSwitch.add(listener);
      return this;
   }

   public FormattedLabel valueLabel() {
      return this.value;
   }

   protected void lateInit() {
      this.options
         .valueCalling(
            it -> {
               Optional.<Enum>of(it)
                  .map(rec$ -> ((ComponentLike)rec$).asComponent())
                  .map(c -> c.m_6881_().m_130938_(Converter::optionStyle))
                  .ifPresent(this.value::setTextOnly);
               this.onOptionSwitch.forEach(o -> o.onSwitch(this, it));
            }
         );
      this.setMaxLength();
   }

   public FormattedLabel value() {
      return this.value;
   }

   public DescriptiveScrollInput<T> options() {
      return this.options;
   }

   public void setMaxLength() {
      AtomicInteger maxLen = new AtomicInteger(0);
      this.options.values().stream().map(rec$ -> rec$.asComponent()).forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(c);
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      this.setMaxLength(maxLen.get());
   }

   public void setMaxLength(int length) {
      this.value.m_93674_(length);
   }

   private T valueOfOption() {
      return this.options.valueOfOption();
   }

   @Override
   public void initLayout(GridLayout layoutToFill) {
      layoutToFill.m_264379_(this.title, 0, 0);
      layoutToFill.m_264379_(this.value, 0, 1);
      layoutToFill.m_264379_(this.options, 0, 2);
      layoutToFill.m_267749_(3);
   }

   public T readGUI() {
      return this.valueOfOption();
   }

   public void writeGUI(T value) {
      this.options.setToValue(value);
   }

   @Override
   public Label title() {
      return this.title;
   }

   @Override
   public Label[] titles() {
      return new Label[]{this.title, this.value};
   }

   @FunctionalInterface
   public interface SwitchListener<T> {
      void onSwitch(OptionUIField<?> var1, T var2);
   }
}
