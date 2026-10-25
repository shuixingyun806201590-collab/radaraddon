/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.element.MultipleTypedUIPort;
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
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

public class SensorUIPort
extends MultipleTypedUIPort {
    FormattedLabel title = UIContents.SENSOR_SETTINGS.convertTo(Converter::titleStyle).toUILabel();
    FormattedLabel typeTitle = UIContents.SENSOR_TYPE.convertTo(Converter::titleStyle).toUILabel();
    FormattedLabel localTitle = UIContents.SENSOR_LOCAL.convertTo(Converter::titleStyle).toUILabel();
    FormattedLabel value = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"LLLLL"));
    DescriptiveScrollInput<SensorTypes> options = new DescriptiveScrollInput<SensorTypes>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, SensorTypes.class);
    SmallCheckbox localCheckbox = new SmallCheckbox(0, 0, 10, 10, (Component)Component.m_237113_((String)""), false);

    public SensorUIPort(BlockPos boundPos) {
        super(boundPos, List.of(new MultipleTypedUIPort.KeyWithType(SensorBlockEntity.SENSOR, SensorTypes.class, SensorTypes.OMEGA), new MultipleTypedUIPort.KeyWithType(SensorBlockEntity.LOCAL, Boolean.class, false)));
        this.lateInit();
    }

    protected void lateInit() {
        this.options.valueCalling(it -> Optional.of(it).map(ComponentLike::asComponent).map(c -> c.m_6881_().m_130938_(Converter::optionStyle)).ifPresent(v -> {
            this.value.setTextOnly((Component)v);
            if (it == SensorTypes.ROTATION || it == SensorTypes.EULER_YXZ || it == SensorTypes.GPS) {
                this.localCheckbox.setSelected(false);
                this.localCheckbox.f_93624_ = false;
                this.localTitle.f_93624_ = false;
            } else {
                this.localCheckbox.f_93624_ = true;
                this.localTitle.f_93624_ = true;
            }
        }));
        this.setMaxLength();
    }

    private void setMaxLength() {
        AtomicInteger maxLen = new AtomicInteger(0);
        this.options.values().stream().map(ComponentLike::asComponent).forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c);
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
        }
        this.options.setToValue(vwt.get(0).cast(SensorTypes.class));
        this.localCheckbox.setSelected(vwt.get(1).cast(Boolean.class));
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.title, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.typeTitle, 1, 0);
        layoutToFill.m_264379_((LayoutElement)this.value, 1, 1);
        layoutToFill.m_264379_(this.options, 1, 2);
        layoutToFill.m_264379_((LayoutElement)this.localTitle, 2, 0);
        layoutToFill.m_264379_((LayoutElement)this.localCheckbox, 2, 1);
        layoutToFill.m_267749_(3).m_267750_(2);
    }

    @Override
    public List<Object> readGUI() {
        return List.of(this.valueOfOption(), Boolean.valueOf(this.localCheckbox.selected()));
    }
}

