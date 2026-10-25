/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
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
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.content.links.proxy.ProxyLinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.data.links.StringBoolean;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class PortStatusUIPort
extends ListUIPort<StringBoolean, StringBooleans> {
    private final int max_size = 28;
    private final int max_page_size = 14;
    private final IconSelectionScrollInput pager = new IconSelectionScrollInput(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED);
    private int currentSize = 0;
    private int currentPage = 0;
    private final List<NameEnableWidget> widgets = ArrayUtils.ListOf(28, () -> NameEnableWidget.create(Minecraft.m_91087_().f_91062_));
    private final FormattedLabel label = CimulinkUIFactory.title(UIContents.STATUS).toDescriptiveLabel();

    public PortStatusUIPort(BlockPos boundPos) {
        super(boundPos, ProxyLinkBlockEntity.ALL_STATUS, StringBooleans.class, StringBooleans.EMPTY, StringBooleans::statuses, StringBooleans::new);
        List<Component> pageComponents = IntStream.range(0, 2).mapToObj(i -> Component.m_237113_((String)String.valueOf(i + 1))).toList();
        this.pager.forOptions(pageComponents).calling(i -> {
            this.currentPage = i;
            this.setVisibility();
        });
    }

    @Override
    protected List<StringBoolean> readList() {
        return IntStream.range(0, this.currentSize).mapToObj(this.widgets::get).map(NameEnableWidget::read).toList();
    }

    @Override
    protected void writeList(List<StringBoolean> value) {
        this.currentSize = value.size();
        int size = Math.min(28, value.size());
        IntStream.range(0, size).forEach(i -> this.widgets.get(i).write((StringBoolean)value.get(i)));
        this.redoLayout();
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        AtomicInteger line = new AtomicInteger(0);
        GridLayout grid = new GridLayout();
        layoutToFill.m_264188_((LayoutElement)this.label, 0, 0, 1, 1);
        IntStream.range(0, 28).forEach(i -> {
            grid.m_264379_((LayoutElement)this.widgets.get((int)i).label, line.get() % 7, 2 * (line.get() / 7) % 4);
            grid.m_264379_((LayoutElement)this.widgets.get((int)i).field, line.get() % 7, (2 * (line.get() / 7) + 1) % 4);
            line.getAndIncrement();
        });
        grid.m_267749_(2).m_267750_(2);
        layoutToFill.m_264188_((LayoutElement)grid, 1, 0, 1, 3);
        layoutToFill.m_264379_((LayoutElement)this.pager, 2, 0);
        layoutToFill.m_267749_(4).m_267750_(2);
    }

    private boolean insidePage(int index) {
        return index >= this.currentPage * 14 && index < (this.currentPage + 1) * 14;
    }

    private void setVisibility() {
        IntStream.range(0, 28).forEach(i -> this.widgets.get(i).setVisible(i < this.currentSize && this.insidePage(i)));
        this.pager.f_93624_ = this.currentSize > 14;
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

    record NameEnableWidget(FormattedLabel label, SmallCheckbox field) {
        public static NameEnableWidget create(Font font) {
            return new NameEnableWidget(new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"")), new SmallCheckbox(0, 0, 10, 10, (Component)Component.m_237113_((String)""), false));
        }

        public StringBoolean read() {
            String name = this.label.text.getString();
            boolean value = this.field.selected();
            return new StringBoolean(name, value);
        }

        public void write(StringBoolean ps) {
            this.label.setText((Component)Component.m_237113_((String)ps.name()).m_130938_(Converter::optionStyle));
            this.field.setSelected(ps.enabled());
        }

        public void setVisible(boolean visible) {
            this.label.f_93624_ = visible;
            this.field.f_93624_ = visible;
        }
    }
}

