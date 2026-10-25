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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class PeripheralKeyUIView extends TypedUIPort<PeripheralNetwork.PeripheralKey> implements TitleLabelProvider {
   private final FormattedLabel protocolLabel = UIContents.PROTOCOL.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
   private final FormattedLabel nameLabel = UIContents.NAME.toDescriptiveLabel().withTextStyle(Converter::titleStyle);
   private final FormattedLabel protocolField = new FormattedLabel(60, 10, Component.m_237113_(""));
   private final FormattedLabel nameField = new FormattedLabel(60, 10, Component.m_237113_(""));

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
      layoutToFill.m_264379_(this.protocolLabel, 0, 0);
      layoutToFill.m_264379_(this.protocolField, 0, 1);
      layoutToFill.m_264379_(this.nameLabel, 1, 0);
      layoutToFill.m_264379_(this.nameField, 1, 1);
      layoutToFill.m_267749_(4);
      layoutToFill.m_267750_(2);
   }

   public PeripheralNetwork.PeripheralKey readGUI() {
      return null;
   }

   public void writeGUI(PeripheralNetwork.PeripheralKey value) {
      this.nameField.setText(Component.m_237113_(value.name()));
      this.protocolField.setText(Component.m_237113_(value.protocol() + ""));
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
