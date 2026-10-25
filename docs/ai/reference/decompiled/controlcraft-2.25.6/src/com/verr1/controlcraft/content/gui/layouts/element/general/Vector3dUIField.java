package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.ParseUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.joml.Vector3d;

public class Vector3dUIField extends TypedUIPort<Vector3d> implements TitleLabelProvider {
   Label title;
   Label xLabel = new Label(0, 0, Component.m_237113_("x"));
   Label yLabel = new Label(0, 0, Component.m_237113_("y"));
   Label zLabel = new Label(0, 0, Component.m_237113_("z"));
   EditBox xField;
   EditBox yField;
   EditBox zField;

   public Vector3dUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleText, int fieldLength) {
      super(boundPos, key, Vector3d.class, new Vector3d());
      this.title = titleText.toDescriptiveLabel();
      Font font = Minecraft.m_91087_().f_91062_;
      this.xLabel.text = Component.m_237113_("x");
      this.yLabel.text = Component.m_237113_("y");
      this.zLabel.text = Component.m_237113_("z");
      this.xField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
      this.yField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
      this.zField = new EditBox(font, 0, 0, fieldLength, 10, Component.m_237113_(""));
   }

   @Override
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

   public Vector3d readGUI() {
      return new Vector3d(
         ParseUtils.tryParseDouble(this.xField.m_94155_()),
         ParseUtils.tryParseDouble(this.yField.m_94155_()),
         ParseUtils.tryParseDouble(this.zField.m_94155_())
      );
   }

   public void writeGUI(Vector3d value) {
      this.xField.m_94144_(value.x() + "");
      this.yField.m_94144_(value.y() + "");
      this.zField.m_94144_(value.z() + "");
   }

   @Override
   public Label title() {
      return this.title;
   }
}
