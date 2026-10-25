/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.components.EditBox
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
import com.verr1.controlcraft.utils.ParseUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class PeripheralKeyUIField
extends TypedUIPort<PeripheralNetwork.PeripheralKey>
implements TitleLabelProvider {
    private final FormattedLabel protocolLabel = UIContents.PROTOCOL.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
    private final FormattedLabel nameLabel = UIContents.NAME.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
    private final EditBox protocolField;
    private final EditBox nameField;

    public EditBox getNameField() {
        return this.nameField;
    }

    public EditBox getProtocolField() {
        return this.protocolField;
    }

    public FormattedLabel getNameLabel() {
        return this.nameLabel;
    }

    public FormattedLabel getProtocolLabel() {
        return this.protocolLabel;
    }

    public PeripheralKeyUIField(BlockPos boundPos) {
        super(boundPos, PeripheralInterfaceBlockEntity.PERIPHERAL, PeripheralNetwork.PeripheralKey.class, PeripheralNetwork.PeripheralKey.NULL);
        this.protocolField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 60, 10, (Component)Component.m_237113_((String)""));
        this.nameField = new EditBox(Minecraft.m_91087_().f_91062_, 0, 0, 60, 10, (Component)Component.m_237113_((String)""));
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
        String name = this.nameField.m_94155_();
        long protocol = ParseUtils.tryParseLong(this.protocolField.m_94155_());
        return new PeripheralNetwork.PeripheralKey(protocol, name);
    }

    @Override
    public void writeGUI(PeripheralNetwork.PeripheralKey value) {
        this.nameField.m_94144_(value.name());
        this.protocolField.m_94144_("" + value.protocol());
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

