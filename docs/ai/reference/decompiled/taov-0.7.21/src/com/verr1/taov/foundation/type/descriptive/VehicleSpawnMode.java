package com.verr1.taov.foundation.type.descriptive;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.client.api.TaovDescriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum VehicleSpawnMode implements TaovDescriptive<VehicleSpawnMode> {
   FIXED(ComponentUtils.literals(new String[]{"Fixed"})),
   POOL(ComponentUtils.literals(new String[]{"Pool"}));

   private VehicleSpawnMode(List<Component> description) {
      TaovLangUtils.registerDefaultName(VehicleSpawnMode.class, this, Component.m_237113_(this.name()));
      TaovLangUtils.registerDefaultDescription(VehicleSpawnMode.class, this, description);
   }

   public VehicleSpawnMode self() {
      return this;
   }

   public Class<VehicleSpawnMode> clazz() {
      return VehicleSpawnMode.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(VehicleSpawnMode.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
