package com.verr1.taov.foundation.ui.element;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.ParseUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class BlockPosUIField extends TypedUIPort<BlockPos> implements TitleLabelProvider {
   Label title;
   Label xLabel = new Label(0, 0, Component.m_237113_("x"));
   Label yLabel = new Label(0, 0, Component.m_237113_("y"));
   Label zLabel = new Label(0, 0, Component.m_237113_("z"));
   EditBox xField;
   EditBox yField;
   EditBox zField;

   public BlockPosUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleText, int fieldLength) {
      super(boundPos, key, BlockPos.class, BlockPos.f_121853_);
      this.title = titleText.toDescriptiveLabel();
      Font font = Minecraft.m_91087_().f_91062_;
      this.xLabel.text = Component.m_237113_("x");
      this.yLabel.text = Component.m_237113_("y");
      this.zLabel.text = Component.m_237113_("z");
      this.xField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
      this.yField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
      this.zField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
   }

   public void initLayout(GridLayout layoutToFill) {
      layoutToFill.m_264379_(this.title, 0, 0);
      layoutToFill.m_264379_(this.xLabel, 0, 1);
      layoutToFill.m_264379_(this.xField, 0, 2);
      layoutToFill.m_264379_(this.yLabel, 0, 3);
      layoutToFill.m_264379_(this.yField, 0, 4);
      layoutToFill.m_264379_(this.zLabel, 0, 5);
      layoutToFill.m_264379_(this.zField, 0, 6);
      layoutToFill.m_267750_(4).m_267749_(4);
   }

   public BlockPos readGUI() {
      return new BlockPos(
         (int)ParseUtils.tryParseLong(this.xField.m_94155_()),
         (int)ParseUtils.tryParseLong(this.yField.m_94155_()),
         (int)ParseUtils.tryParseLong(this.zField.m_94155_())
      );
   }

   public void writeGUI(BlockPos value) {
      this.xField.m_94144_(value.m_123341_() + "");
      this.yField.m_94144_(value.m_123342_() + "");
      this.zField.m_94144_(value.m_123343_() + "");
   }

   public Label title() {
      return this.title;
   }
}
