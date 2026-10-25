/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import com.verr1.controlcraft.content.gui.layouts.element.ListUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.links.fma.LinearAdderBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.data.links.Coefficients;
import com.verr1.controlcraft.foundation.data.links.StringDouble;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class CoeffUIPort
extends ListUIPort<StringDouble, Coefficients> {
    private final int max_size = 6;
    private int currentSize = 0;
    private final List<NameCoeffWidget> widgets = ArrayUtils.ListOf(6, () -> NameCoeffWidget.create(Minecraft.m_91087_().f_91062_));

    public CoeffUIPort(BlockPos boundPos) {
        super(boundPos, LinearAdderBlockEntity.COEFF, Coefficients.class, Coefficients.EMPTY, Coefficients::content, Coefficients::new);
    }

    @Override
    protected List<StringDouble> readList() {
        return IntStream.range(0, this.currentSize).mapToObj(this.widgets::get).map(NameCoeffWidget::read).toList();
    }

    @Override
    protected void writeList(List<StringDouble> value) {
        this.currentSize = Math.min(6, value.size());
        IntStream.range(0, this.currentSize).forEach(i -> this.widgets.get(i).write((StringDouble)value.get(i)));
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        AtomicInteger line = new AtomicInteger(0);
        layoutToFill.m_264379_((LayoutElement)CimulinkUIFactory.title(UIContents.FMA_COEFFICIENT).toDescriptiveLabel(), line.getAndIncrement(), 0);
        IntStream.range(0, 6).forEach(i -> {
            layoutToFill.m_264379_((LayoutElement)this.widgets.get((int)i).label, line.get(), 0);
            layoutToFill.m_264379_((LayoutElement)this.widgets.get((int)i).field, line.getAndIncrement(), 1);
        });
        layoutToFill.m_267749_(4).m_267750_(2);
    }

    private void setVisibility() {
        if (!this.isActivated) {
            return;
        }
        IntStream.range(0, 6).forEach(i -> this.widgets.get(i).setVisible(i < this.currentSize));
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

    public void alignLabels() {
        Converter.alignLabel(this.widgets.stream().map(w -> w.label).toList());
    }

    record NameCoeffWidget(FormattedLabel label, EditBox field) {
        public static NameCoeffWidget create(Font font) {
            return new NameCoeffWidget(new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"")), new EditBox(font, 0, 0, 60, 10, (Component)Component.m_237113_((String)"")));
        }

        public StringDouble read() {
            String name = this.label.text.getString();
            String value = this.field.m_94155_();
            return new StringDouble(name, ParseUtils.tryParseDouble(value));
        }

        public void write(StringDouble nc) {
            this.label.setText((Component)Component.m_237113_((String)nc.name()));
            this.field.m_94144_("%.5f".formatted(nc.coeff()));
        }

        public void setVisible(boolean visible) {
            this.label.f_93624_ = visible;
            this.field.f_93624_ = visible;
        }
    }
}

