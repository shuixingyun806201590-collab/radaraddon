package com.verr1.taov.blocks.loader;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.client.api.TaovDescriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum ReloaderMode implements TaovDescriptive<ReloaderMode> {
   FIXED("Fixed", ComponentUtils.literals(new String[]{"Use configured positions."})),
   NEAREST("Nearest", ComponentUtils.literals(new String[]{"Use nearby requested positions."}));

   private ReloaderMode(String displayName, List<Component> description) {
      TaovLangUtils.registerDefaultName(ReloaderMode.class, this, Component.m_237113_(displayName));
      TaovLangUtils.registerDefaultDescription(ReloaderMode.class, this, description);
   }

   public ReloaderMode next() {
      return this == FIXED ? NEAREST : FIXED;
   }

   public List<Component> specific() {
      return List.of();
   }

   public ReloaderMode self() {
      return this;
   }

   public Class<ReloaderMode> clazz() {
      return ReloaderMode.class;
   }

   public static void register() {
   }
}
