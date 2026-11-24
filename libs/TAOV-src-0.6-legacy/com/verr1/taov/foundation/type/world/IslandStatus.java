package com.verr1.taov.foundation.type.world;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.util.TaovLangUtils;

public enum IslandStatus implements Descriptive<IslandStatus> {
   NORMAL,
   CONFLICT,
   RECONCILING;

   public IslandStatus self() {
      return this;
   }

   public Class<IslandStatus> clazz() {
      return IslandStatus.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(IslandStatus.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
