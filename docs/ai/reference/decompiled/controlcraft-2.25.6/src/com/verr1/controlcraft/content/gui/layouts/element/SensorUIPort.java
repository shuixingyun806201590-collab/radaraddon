package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.widgets.DescriptiveScrollInput;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.SensorTypes;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class SensorUIPort extends MultipleTypedUIPort {
   FormattedLabel title = UIContents.SENSOR_SETTINGS.convertTo(Converter::titleStyle).toUILabel();
   FormattedLabel typeTitle = UIContents.SENSOR_TYPE.convertTo(Converter::titleStyle).toUILabel();
   FormattedLabel localTitle = UIContents.SENSOR_LOCAL.convertTo(Converter::titleStyle).toUILabel();
   FormattedLabel value = new FormattedLabel(0, 0, Component.m_237113_("LLLLL"));
   DescriptiveScrollInput<SensorTypes> options = new DescriptiveScrollInput<>(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, SensorTypes.class
   );
   SmallCheckbox localCheckbox = new SmallCheckbox(0, 0, 10, 10, Component.m_237113_(""), false);

   public SensorUIPort(BlockPos boundPos) {
      super(
         boundPos,
         List.of(
            new MultipleTypedUIPort.KeyWithType(SensorBlockEntity.SENSOR, SensorTypes.class, SensorTypes.OMEGA),
            new MultipleTypedUIPort.KeyWithType(SensorBlockEntity.LOCAL, Boolean.class, false)
         )
      );
      this.lateInit();
   }

   protected void lateInit() {
      this.options.valueCalling(it -> Optional.of(it).map(ComponentLike::asComponent).map(c -> c.m_6881_().m_130938_(Converter::optionStyle)).ifPresent(v -> {
            this.value.setTextOnly(v);
            if (it != SensorTypes.ROTATION && it != SensorTypes.EULER_YXZ && it != SensorTypes.GPS) {
               this.localCheckbox.f_93624_ = true;
               this.localTitle.f_93624_ = true;
            } else {
               this.localCheckbox.setSelected(false);
               this.localCheckbox.f_93624_ = false;
               this.localTitle.f_93624_ = false;
            }
         }));
      this.setMaxLength();
   }

   private void setMaxLength() {
      AtomicInteger maxLen = new AtomicInteger(0);
      this.options.values().stream().map(ComponentLike::asComponent).forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(c);
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      this.value.m_93674_(maxLen.get());
   }

   public void alignLabels() {
      Converter.alignLabel(this.typeTitle, this.localTitle);
   }

   @Override
   public void onActivatedTab() {
      this.alignLabels();
   }

   private SensorTypes valueOfOption() {
      return this.options.valueOfOption();
   }

   @Override
   protected void writeGUIWithType(List<MultipleTypedUIPort.ValueWithType> vwt) {
      if (vwt.size() != 2) {
         throw new IllegalArgumentException("SensorUIPort requires exactly 2 values: SensorTypes and Local");
      } else {
         this.options.setToValue(vwt.get(0).cast(SensorTypes.class));
         this.localCheckbox.setSelected(vwt.get(1).cast(Boolean.class));
      }
   }

   @Override
   public void initLayout(GridLayout layoutToFill) {
      layoutToFill.m_264379_(this.title, 0, 0);
      layoutToFill.m_264379_(this.typeTitle, 1, 0);
      layoutToFill.m_264379_(this.value, 1, 1);
      layoutToFill.m_264379_(this.options, 1, 2);
      layoutToFill.m_264379_(this.localTitle, 2, 0);
      layoutToFill.m_264379_(this.localCheckbox, 2, 1);
      layoutToFill.m_267749_(3).m_267750_(2);
   }

   public List<Object> readGUI() {
      return List.of(this.valueOfOption(), this.localCheckbox.selected());
   }
}
