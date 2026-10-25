package com.verr1.controlcraft.content.gui.layouts.preset;

import com.simibubi.create.foundation.gui.widget.Label;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.DescriptiveScrollInput;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.redstone.DirectSlotGroup;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.GroupPolicy;
import com.verr1.controlcraft.foundation.type.descriptive.LerpType;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public class TerminalDeviceUIField extends TypedUIPort<CompoundTag> {
   private final DirectReceiver guiView = new DirectReceiver();
   private final List<TerminalDeviceUIField.SlotUI> slots = List.of(
      new TerminalDeviceUIField.SlotUI(),
      new TerminalDeviceUIField.SlotUI(),
      new TerminalDeviceUIField.SlotUI(),
      new TerminalDeviceUIField.SlotUI(),
      new TerminalDeviceUIField.SlotUI(),
      new TerminalDeviceUIField.SlotUI()
   );
   public DescriptiveScrollInput<SlotType> fieldSelector = new DescriptiveScrollInput<>(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED
   );
   public FormattedLabel fieldLabel = new FormattedLabel(0, 0, Component.m_237113_("      "));
   public DescriptiveScrollInput<GroupPolicy> policySelector = new DescriptiveScrollInput<>(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, GroupPolicy.class
   );
   public FormattedLabel policyLabel = new FormattedLabel(0, 0, Component.m_237113_("      "));
   public DescriptiveScrollInput<LerpType> lerpSelector = new DescriptiveScrollInput<>(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, LerpType.class
   );
   public FormattedLabel lerpLabel = new FormattedLabel(0, 0, Component.m_237113_("      "));
   public int currentSize = 0;
   public DirectSlotGroup latestGroup = null;

   public void read() {
      this.lerpSelector.valueCalling(it -> this.lerpLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle));
      this.policySelector.valueCalling(it -> this.policyLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle));
      this.fieldSelector.withValues(this.guiView.view().stream().map(DirectSlotGroup::type).toArray(SlotType[]::new));
      this.fieldSelector.calling(i -> {
         if (i >= this.guiView.view().size()) {
            ControlCraft.LOGGER.error("Invalid index for field selector: " + i);
         } else {
            this.confirm();
            this.latestGroup = this.guiView.view().get(i);
            this.policySelector.setToValue(this.latestGroup.policy());
            this.lerpSelector.setToValue(this.latestGroup.lerpType());
            this.fieldLabel.setTextOnly(this.latestGroup.type().asComponent().m_6881_().m_130938_(Converter::optionStyle));
            this.currentSize = Math.min(this.latestGroup.view().size(), this.slots.size());

            for (int j = 0; j < this.currentSize; j++) {
               this.slots.get(j).read(this.latestGroup.view().get(j));
            }

            if (this.isActivated) {
               this.clampVisibility();
            }
         }
      });
      this.fieldSelector.onChanged();
      this.setMaxLength();
   }

   private void setMaxLength() {
      this.setMaxLength(this.fieldSelector, this.fieldLabel);
      this.setMaxLength(this.policySelector, this.policyLabel);
      this.setMaxLength(this.lerpSelector, this.lerpLabel);
   }

   private <T extends Enum<?> & Descriptive<?>> void setMaxLength(DescriptiveScrollInput<T> selector, FormattedLabel label) {
      AtomicInteger maxLen = new AtomicInteger(0);
      selector.values().stream().map(rec$ -> rec$.asComponent()).forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(c.m_6881_().m_130938_(Converter::optionStyle));
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      label.m_93674_(maxLen.get());
   }

   @Override
   public void onMessage(TabListener.Message msg) {
      if (msg.equals(TabListener.Message.PRE_APPLY)) {
         this.confirm();
      }
   }

   private void clampVisibility() {
      if (this.isActivated) {
         if (this.slots != null) {
            int firstNoneDirectionIndex = this.slots
               .stream()
               .filter(s -> s.directionSelector.valueOfOption() == SlotDirection.NONE)
               .findFirst()
               .map(this.slots::indexOf)
               .orElse(this.currentSize);

            for (int i = 0; i < this.slots.size(); i++) {
               TerminalDeviceUIField.SlotUI thisSlot = this.slots.get(i);
               boolean bl1 = i < this.currentSize;
               boolean bl2 = i < firstNoneDirectionIndex + 1;
               boolean bl3 = i < firstNoneDirectionIndex;
               thisSlot.setVisibility(bl1 && bl2, Optional.ofNullable(this.latestGroup).map(l -> !l.type().isBoolean() && bl1 && bl3).orElse(false));
            }

            for (int i = firstNoneDirectionIndex + 1; i < this.slots.size(); i++) {
               this.slots.get(i).reset();
            }
         }
      }
   }

   @Override
   public void onActivatedTab() {
      super.onActivatedTab();
      this.clampVisibility();
   }

   public void confirm() {
      if (this.latestGroup != null) {
         this.latestGroup.setPolicy(this.policySelector.valueOfOption());
         this.latestGroup.setLerpType(this.lerpSelector.valueOfOption());

         for (int j = 0; j < Math.min(this.currentSize, this.latestGroup.view().size()); j++) {
            this.slots.get(j).write(this.latestGroup.view().get(j));
         }
      }
   }

   public TerminalDeviceUIField(BlockPos boundPos) {
      super(boundPos, IReceiver.FIELD, CompoundTag.class, new CompoundTag());
   }

   @Override
   public void initLayout(GridLayout layoutToFill) {
      int i = 0;
      GridLayout fieldSelectLayout = new GridLayout();
      fieldSelectLayout.m_264379_(this.fieldLabel, 0, 0);
      fieldSelectLayout.m_264379_(this.fieldSelector, 0, 1);
      fieldSelectLayout.m_264379_(this.policyLabel, 1, 0);
      fieldSelectLayout.m_264379_(this.policySelector, 1, 1);
      fieldSelectLayout.m_264379_(this.lerpLabel, 1, 2);
      fieldSelectLayout.m_264379_(this.lerpSelector, 1, 3);
      fieldSelectLayout.m_267750_(4).m_267749_(4);
      layoutToFill.m_264379_(fieldSelectLayout, 0, 0);
      i++;

      for (TerminalDeviceUIField.SlotUI slot : this.slots) {
         layoutToFill.m_264379_(slot.createLayout(), i++, 0);
      }

      layoutToFill.m_267749_(2).m_267750_(3);
   }

   public CompoundTag readGUI() {
      return this.guiView.serialize();
   }

   public void writeGUI(CompoundTag value) {
      this.guiView.deserializeClientView(value);
      this.read();
   }

   class SlotUI {
      public Label minLabel = Converter.convert(UIContents.MIN, Converter::titleStyle).toDescriptiveLabel();
      public Label maxLabel = Converter.convert(UIContents.MAX, Converter::titleStyle).toDescriptiveLabel();
      public FormattedLabel directionLabel = new FormattedLabel(0, 0, Component.m_237113_("      "));
      public DescriptiveScrollInput<SlotDirection> directionSelector = new DescriptiveScrollInput<>(
            ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, SlotDirection.class
         )
         .valueCalling(it -> {
            this.directionLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle);
            TerminalDeviceUIField.this.clampVisibility();
         });
      public EditBox minField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 30, 10, Component.m_237119_());
      public EditBox maxField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 30, 10, Component.m_237119_());
      private Couple<Double> initialMinMax = Couple.create(0.0, 1.0);

      public SlotUI() {
         AtomicInteger maxLen = new AtomicInteger(0);
         this.directionSelector.values().stream().map(Descriptive::asComponent).forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_(c.m_6881_().m_130938_(Converter::optionStyle));
            if (len > maxLen.get()) {
               maxLen.set(len);
            }
         });
         this.directionLabel.m_93674_(maxLen.get());
         this.directionSelector.onChanged();
      }

      public void read(DirectSlotControl slot) {
         this.directionSelector.setToValue(slot.direction);
         this.minField.m_94144_("%.2f".formatted(slot.min_max.getFirst()));
         this.maxField.m_94144_("%.2f".formatted(slot.min_max.getSecond()));
         this.initialMinMax = slot.min_max;
      }

      public void write(DirectSlotControl slot) {
         slot.direction = this.directionSelector.valueOfOption();
         if (!slot.type().isBoolean()) {
            slot.min_max = Couple.create(ParseUtils.tryParseDouble(this.minField.m_94155_()), ParseUtils.tryParseDouble(this.maxField.m_94155_()));
         }
      }

      public void setVisibility(boolean dir, boolean field) {
         this.directionLabel.f_93624_ = dir;
         this.directionSelector.f_93624_ = dir;
         this.minLabel.f_93624_ = field;
         this.maxLabel.f_93624_ = field;
         this.minField.f_93624_ = field;
         this.maxField.f_93624_ = field;
      }

      public GridLayout createLayout() {
         GridLayout layout = new GridLayout();
         layout.m_264379_(this.directionLabel, 0, 0);
         layout.m_264379_(this.directionSelector, 0, 1);
         layout.m_264379_(this.minLabel, 0, 2);
         layout.m_264379_(this.minField, 0, 3);
         layout.m_264379_(this.maxLabel, 0, 4);
         layout.m_264379_(this.maxField, 0, 5);
         layout.m_267750_(2);
         layout.m_267749_(2);
         return layout;
      }

      public void reset() {
         this.directionSelector.setToValueOnly(SlotDirection.NONE);
         this.directionLabel.text = SlotDirection.NONE.asComponent().m_6881_().m_130938_(Converter::optionStyle);
         this.minField.m_94144_(this.initialMinMax.get(true) + "");
         this.maxField.m_94144_(this.initialMinMax.get(false) + "");
      }
   }
}
