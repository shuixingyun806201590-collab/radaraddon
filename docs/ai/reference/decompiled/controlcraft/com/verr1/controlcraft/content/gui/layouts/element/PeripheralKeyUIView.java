/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class PeripheralKeyUIView
extends TypedUIPort<PeripheralNetwork.PeripheralKey>
implements TitleLabelProvider {
    private final FormattedLabel protocolLabel = UIContents.PROTOCOL.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
    private final FormattedLabel nameLabel = UIContents.NAME.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
    private final FormattedLabel protocolField = new FormattedLabel(60, 10, (Component)Component.m_237113_((String)""));
    private final FormattedLabel nameField = new FormattedLabel(60, 10, (Component)Component.m_237113_((String)""));

    public FormattedLabel getNameField() {
        return this.nameField;
    }

    public FormattedLabel getProtocolField() {
        return this.protocolField;
    }

    public FormattedLabel getNameLabel() {
        return this.nameLabel;
    }

    public FormattedLabel getProtocolLabel() {
        return this.protocolLabel;
    }

    public PeripheralKeyUIView(BlockPos boundPos) {
        super(boundPos, PeripheralInterfaceBlockEntity.VALID_PERIPHERAL, PeripheralNetwork.PeripheralKey.class, PeripheralNetwork.PeripheralKey.NULL);
    }

    @Override
    public void onScreenTick() {
        this.readToLayout();
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.protocolLabel, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.protocolField, 0, 1);
        layoutToFill.m_264379_((LayoutElement)this.nameLabel, 1, 0);
        layoutToFill.m_264379_((LayoutElement)this.nameField, 1, 1);
        layoutToFill.m_267749_(4);
        layoutToFill.m_267750_(2);
    }

    @Override
    public PeripheralNetwork.PeripheralKey readGUI() {
        return null;
    }

    @Override
    public void writeGUI(PeripheralNetwork.PeripheralKey value) {
        this.nameField.setText((Component)Component.m_237113_((String)value.name()));
        this.protocolField.setText((Component)Component.m_237113_((String)("" + value.protocol())));
    }

    @Override
    public Label title() {
        return this.protocolLabel;
    }

    @Override
    public Label[] titles() {
        return new Label[]{this.protocolLabel, this.nameLabel};
    }
}

