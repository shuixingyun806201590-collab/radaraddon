package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum ControlChairRotationMode implements Descriptive<ControlChairRotationMode> {
   FOLLOW_SHIP(Component.m_237113_("Follow Ship"), ComponentUtils.literals("Rotate View Along With The Mounted Ship")),
   ABSOLUTE(Component.m_237113_("Absolute"), ComponentUtils.literals("Keep View Rotation Independent From The Mounted Ship"));

   private ControlChairRotationMode(Component name, List<Component> description) {
      LangUtils.registerDefaultName(this.clazz(), this.self(), name);
      LangUtils.registerDefaultDescription(this.clazz(), this.self(), description);
   }

   public ControlChairRotationMode self() {
      return this;
   }

   @Override
   public Class<ControlChairRotationMode> clazz() {
      return ControlChairRotationMode.class;
   }

   public static void register() {
      LangUtils.registerDefaultDescription(ControlChairRotationMode.class, ComponentUtils.literals("Control Chair Rotation Settings"));
   }
}
