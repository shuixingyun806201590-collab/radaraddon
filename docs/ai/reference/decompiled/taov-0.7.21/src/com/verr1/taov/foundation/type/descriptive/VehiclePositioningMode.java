package com.verr1.taov.foundation.type.descriptive;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.client.api.TaovDescriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum VehiclePositioningMode implements TaovDescriptive<VehiclePositioningMode> {
   RIGID(ComponentUtils.literals(new String[]{"Rigid"})),
   AROUND_PLAYER(ComponentUtils.literals(new String[]{"Around Player"})),
   SELF_ADAPTIVE(ComponentUtils.literals(new String[]{"Self Adaptive"}));

   private VehiclePositioningMode(List<Component> description) {
      TaovLangUtils.registerDefaultName(VehiclePositioningMode.class, this, Component.m_237113_(this.name()));
      TaovLangUtils.registerDefaultDescription(VehiclePositioningMode.class, this, description);
   }

   public VehiclePositioningMode self() {
      return this;
   }

   public Class<VehiclePositioningMode> clazz() {
      return VehiclePositioningMode.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(VehiclePositioningMode.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
