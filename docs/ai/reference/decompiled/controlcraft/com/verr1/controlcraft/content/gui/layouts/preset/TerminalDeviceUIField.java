/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 */
package com.verr1.controlcraft.content.gui.layouts.preset;

import com.simibubi.create.foundation.gui.widget.Label;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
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
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

public class TerminalDeviceUIField
extends TypedUIPort<CompoundTag> {
    private final DirectReceiver guiView = new DirectReceiver();
    private final List<SlotUI> slots = List.of(new SlotUI(), new SlotUI(), new SlotUI(), new SlotUI(), new SlotUI(), new SlotUI());
    public DescriptiveScrollInput<SlotType> fieldSelector = new DescriptiveScrollInput((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED);
    public FormattedLabel fieldLabel = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"      "));
    public DescriptiveScrollInput<GroupPolicy> policySelector = new DescriptiveScrollInput<GroupPolicy>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, GroupPolicy.class);
    public FormattedLabel policyLabel = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"      "));
    public DescriptiveScrollInput<LerpType> lerpSelector = new DescriptiveScrollInput<LerpType>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, LerpType.class);
    public FormattedLabel lerpLabel = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"      "));
    public int currentSize = 0;
    public DirectSlotGroup latestGroup = null;

    public void read() {
        this.lerpSelector.valueCalling(it -> {
            this.lerpLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle);
        });
        this.policySelector.valueCalling(it -> {
            this.policyLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle);
        });
        this.fieldSelector.withValues((SlotType[])this.guiView.view().stream().map(DirectSlotGroup::type).toArray(SlotType[]::new));
        this.fieldSelector.calling(i -> {
            if (i >= this.guiView.view().size()) {
                ControlCraft.LOGGER.error("Invalid index for field selector: " + i);
                return;
            }
            this.confirm();
            this.latestGroup = this.guiView.view().get((int)i);
            this.policySelector.setToValue(this.latestGroup.policy());
            this.lerpSelector.setToValue(this.latestGroup.lerpType());
            this.fieldLabel.setTextOnly((Component)this.latestGroup.type().asComponent().m_6881_().m_130938_(Converter::optionStyle));
            this.currentSize = Math.min(this.latestGroup.view().size(), this.slots.size());
            for (int j = 0; j < this.currentSize; ++j) {
                this.slots.get(j).read(this.latestGroup.view().get(j));
            }
            if (this.isActivated) {
                this.clampVisibility();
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

    private <T extends Enum<?>> void setMaxLength(DescriptiveScrollInput<T> selector, FormattedLabel label) {
        AtomicInteger maxLen = new AtomicInteger(0);
        selector.values().stream().map(rec$ -> ((Descriptive)rec$).asComponent()).forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c.m_6881_().m_130938_(Converter::optionStyle));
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
        int i;
        if (!this.isActivated) {
            return;
        }
        if (this.slots == null) {
            return;
        }
        int firstNoneDirectionIndex = this.slots.stream().filter(s -> s.directionSelector.valueOfOption() == SlotDirection.NONE).findFirst().map(this.slots::indexOf).orElse(this.currentSize);
        for (i = 0; i < this.slots.size(); ++i) {
            SlotUI thisSlot = this.slots.get(i);
            boolean bl1 = i < this.currentSize;
            boolean bl2 = i < firstNoneDirectionIndex + 1;
            boolean bl3 = i < firstNoneDirectionIndex;
            thisSlot.setVisibility(bl1 && bl2, Optional.ofNullable(this.latestGroup).map(l -> !l.type().isBoolean() && bl1 && bl3).orElse(false));
        }
        for (i = firstNoneDirectionIndex + 1; i < this.slots.size(); ++i) {
            this.slots.get(i).reset();
        }
    }

    @Override
    public void onActivatedTab() {
        super.onActivatedTab();
        this.clampVisibility();
    }

    public void confirm() {
        if (this.latestGroup == null) {
            return;
        }
        this.latestGroup.setPolicy(this.policySelector.valueOfOption());
        this.latestGroup.setLerpType(this.lerpSelector.valueOfOption());
        for (int j = 0; j < Math.min(this.currentSize, this.latestGroup.view().size()); ++j) {
            this.slots.get(j).write(this.latestGroup.view().get(j));
        }
    }

    public TerminalDeviceUIField(BlockPos boundPos) {
        super(boundPos, IReceiver.FIELD, CompoundTag.class, new CompoundTag());
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        int i = 0;
        GridLayout fieldSelectLayout = new GridLayout();
        fieldSelectLayout.m_264379_((LayoutElement)this.fieldLabel, 0, 0);
        fieldSelectLayout.m_264379_(this.fieldSelector, 0, 1);
        fieldSelectLayout.m_264379_((LayoutElement)this.policyLabel, 1, 0);
        fieldSelectLayout.m_264379_(this.policySelector, 1, 1);
        fieldSelectLayout.m_264379_((LayoutElement)this.lerpLabel, 1, 2);
        fieldSelectLayout.m_264379_(this.lerpSelector, 1, 3);
        fieldSelectLayout.m_267750_(4).m_267749_(4);
        layoutToFill.m_264379_((LayoutElement)fieldSelectLayout, 0, 0);
        ++i;
        for (SlotUI slot : this.slots) {
            layoutToFill.m_264379_((LayoutElement)slot.createLayout(), i++, 0);
        }
        layoutToFill.m_267749_(2).m_267750_(3);
    }

    @Override
    public CompoundTag readGUI() {
        return this.guiView.serialize();
    }

    @Override
    public void writeGUI(CompoundTag value) {
        this.guiView.deserializeClientView(value);
        this.read();
    }

    class SlotUI {
        public Label minLabel = Converter.convert(UIContents.MIN, Converter::titleStyle).toDescriptiveLabel();
        public Label maxLabel = Converter.convert(UIContents.MAX, Converter::titleStyle).toDescriptiveLabel();
        public FormattedLabel directionLabel = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"      "));
        public DescriptiveScrollInput<SlotDirection> directionSelector = new DescriptiveScrollInput<SlotDirection>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, SlotDirection.class).valueCalling(it -> {
            this.directionLabel.text = it.asComponent().m_6881_().m_130938_(Converter::optionStyle);
            TerminalDeviceUIField.this.clampVisibility();
        });
        public EditBox minField;
        public EditBox maxField;
        private Couple<Double> initialMinMax;

        public SlotUI() {
            this.minField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 30, 10, (Component)Component.m_237119_());
            this.maxField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 30, 10, (Component)Component.m_237119_());
            this.initialMinMax = Couple.create((Object)0.0, (Object)1.0);
            AtomicInteger maxLen = new AtomicInteger(0);
            this.directionSelector.values().stream().map(Descriptive::asComponent).forEach(c -> {
                int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c.m_6881_().m_130938_(Converter::optionStyle));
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
            if (slot.type().isBoolean()) {
                return;
            }
            slot.min_max = Couple.create((Object)ParseUtils.tryParseDouble(this.minField.m_94155_()), (Object)ParseUtils.tryParseDouble(this.maxField.m_94155_()));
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
            layout.m_264379_((LayoutElement)this.directionLabel, 0, 0);
            layout.m_264379_(this.directionSelector, 0, 1);
            layout.m_264379_((LayoutElement)this.minLabel, 0, 2);
            layout.m_264379_((LayoutElement)this.minField, 0, 3);
            layout.m_264379_((LayoutElement)this.maxLabel, 0, 4);
            layout.m_264379_((LayoutElement)this.maxField, 0, 5);
            layout.m_267750_(2);
            layout.m_267749_(2);
            return layout;
        }

        public void reset() {
            this.directionSelector.setToValueOnly(SlotDirection.NONE);
            this.directionLabel.text = SlotDirection.NONE.asComponent().m_6881_().m_130938_(Converter::optionStyle);
            this.minField.m_94144_(String.valueOf(this.initialMinMax.get(true)));
            this.maxField.m_94144_(String.valueOf(this.initialMinMax.get(false)));
        }
    }
}

