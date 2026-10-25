package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum LockMode implements Descriptive<LockMode> {
   ON(ComponentUtils.literals("Auto Lock When:", " .Target Speed = 0", " .Target Angle Reached")),
   OFF(ComponentUtils.literals("No Lock"));

   private LockMode(List<Component> descriptions) {
      LangUtils.registerDefaultName(LockMode.class, this, Component.m_237113_(this.name()));
      LangUtils.registerDefaultDescription(LockMode.class, this, descriptions);
   }

   @NotNull
   @Override
   public Component asComponent() {
      return Component.m_237113_(this.name());
   }

   public LockMode self() {
      return this;
   }

   @Override
   public Class<LockMode> clazz() {
      return LockMode.class;
   }

   public static void register() {
      LangUtils.registerDefaultDescription(LockMode.class, ComponentUtils.literals("Clever Locking"));
   }
}
