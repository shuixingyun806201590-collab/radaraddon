/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import com.verr1.controlcraft.content.gui.layouts.element.ListUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.data.links.StringBoolean;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class MaskUIPort
extends ListUIPort<StringBoolean, StringBooleans> {
    private final List<MaskUI> lines = ArrayUtils.ListOf(6, $ -> MaskUI.create());
    private int validSize = 0;
    private final FormattedLabel title = UIContents.MASK_IN.convertTo(Converter::titleStyle).toDescriptiveLabel();

    public MaskUIPort(BlockPos boundPos) {
        super(boundPos, FlexibleGateBlockEntity.STATUS, StringBooleans.class, StringBooleans.EMPTY, StringBooleans::statuses, StringBooleans::new);
    }

    @Override
    protected List<StringBoolean> readList() {
        return IntStream.range(0, this.validSize).mapToObj(this.lines::get).map(MaskUI::read).toList();
    }

    @Override
    protected void writeList(List<StringBoolean> value) {
        this.validSize = Math.min(value.size(), this.lines.size());
        for (int i = 0; i < this.validSize; ++i) {
            this.lines.get(i).write(value.get(i));
        }
    }

    @Override
    public void onMessage(TabListener.Message msg) {
        if (msg != TabListener.Message.POST_READ) {
            return;
        }
        this.setVisibility();
    }

    @Override
    public void onActivatedTab() {
        super.onActivatedTab();
        this.setVisibility();
    }

    public void setVisibility() {
        if (!this.isActivated) {
            return;
        }
        for (int i = 0; i < this.lines.size(); ++i) {
            boolean isVisible = i < this.validSize;
            this.lines.get(i).setVisibility(isVisible, isVisible);
        }
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264188_((LayoutElement)this.title, 0, 0, 1, 1);
        for (int i = 0; i < this.lines.size(); ++i) {
            MaskUI line = this.lines.get(i);
            layoutToFill.m_264379_((LayoutElement)line.name, i + 1, 0);
            layoutToFill.m_264379_((LayoutElement)line.mask, i + 1, 1);
        }
        layoutToFill.m_267750_(2).m_267749_(2);
    }

    record MaskUI(FormattedLabel name, SmallCheckbox mask) {
        public static MaskUI create() {
            return new MaskUI(new FormattedLabel(), new SmallCheckbox());
        }

        public StringBoolean read() {
            return new StringBoolean(this.name.text.getString(), this.mask.selected());
        }

        public void write(StringBoolean value) {
            this.name.setTextOnly(Converter.convert(Converter::optionStyle, (Component)Component.m_237113_((String)value.name())));
            this.mask.setSelected(value.enabled());
        }

        public void setVisibility(boolean name, boolean mask) {
            this.name.f_93624_ = name;
            this.mask.f_93624_ = mask;
        }
    }
}

