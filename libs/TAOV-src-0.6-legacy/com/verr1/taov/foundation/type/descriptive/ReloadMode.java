package com.verr1.taov.foundation.type.descriptive;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.client.api.TaovDescriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum ReloadMode implements TaovDescriptive<ReloadMode> {
   FIXED_TIME("Fixed Time"),
   RANGE_VARY("Range Variable"),
   FIXED_RANDOM("Fixed Random");

   public final String simpleName;

   private ReloadMode(String name) {
      this.simpleName = name;
   }

   @NotNull
   @Override
   public Component asComponent() {
      return Component.m_237113_(this.simpleName);
   }

   @Override
   public List<Component> overall() {
      return List.of();
   }

   public List<Component> specific() {
      return List.of();
   }

   public ReloadMode self() {
      return this;
   }

   public Class<ReloadMode> clazz() {
      return ReloadMode.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(ReloadMode.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
