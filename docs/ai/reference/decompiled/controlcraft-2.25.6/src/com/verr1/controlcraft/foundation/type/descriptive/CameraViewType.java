package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum CameraViewType implements Descriptive<CameraViewType> {
   ROT(Component.m_237113_("Local"), ComponentUtils.literals("View Rotates With Ship")),
   STAB(Component.m_237113_("Absolute"), ComponentUtils.literals("Independent View, Does Not Rotate With Ship")),
   F5(Component.m_237113_("Absolute F5"), ComponentUtils.literals("Third Person Independent View"));

   private CameraViewType(Component name, List<Component> description) {
      LangUtils.registerDefaultName(this.clazz(), this.self(), name);
      LangUtils.registerDefaultDescription(this.clazz(), this.self(), description);
   }

   public CameraViewType self() {
      return this;
   }

   @Override
   public Class<CameraViewType> clazz() {
      return CameraViewType.class;
   }

   public static void register() {
      LangUtils.registerDefaultDescription(CameraClipType.class, ComponentUtils.literals("Camera View Settings"));
   }
}
