package com.verr1.taov.foundation.type.descriptive;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.client.api.TaovDescriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum FireMode implements TaovDescriptive<FireMode> {
   DROP(ComponentUtils.literals(new String[]{"Drop Trajectory"})),
   FLAT(ComponentUtils.literals(new String[]{"Normal Trajectory"})),
   TORPEDO(ComponentUtils.literals(new String[]{"Torpedo"})),
   DEEPWATER_TORPEDO(ComponentUtils.literals(new String[]{"Deepwater Torpedo"})),
   ANTI_AIR(ComponentUtils.literals(new String[]{"Anti Air"}));

   private FireMode(List<Component> description) {
      TaovLangUtils.registerDefaultName(FireMode.class, this, Component.m_237113_(this.name()));
      TaovLangUtils.registerDefaultDescription(FireMode.class, this, description);
   }

   public FireMode self() {
      return this;
   }

   public Class<FireMode> clazz() {
      return FireMode.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(FireMode.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
