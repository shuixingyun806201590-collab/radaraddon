package com.verr1.taov.util;

import com.verr1.taov.foundation.island.names.IslandName;
import com.verr1.taov.foundation.island.names.IslandNameLoader;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import java.util.List;
import net.minecraft.network.chat.Component;

public class TaovNameUtils {
   public static final String NAME_PREF = "taov_names";

   public static String generateRandomName() {
      List<IslandName> allNames = IslandNameLoader.INSTANCE.get("taov_core:names");
      int nameCount = allNames.size();
      if (nameCount == 0) {
         return "default";
      } else {
         int selected = TaovMathUtils.randIntInclusive(0, nameCount - 1);
         return allNames.get(selected).name;
      }
   }

   public static Component getDisplayName(String a) {
      Component name = Component.m_237115_("taov_names." + a);
      return Component.m_237110_("taov_names.single", new Object[]{name});
   }

   public static Component getDisplayName(String a, String b) {
      Component nameA = Component.m_237115_("taov_names." + a);
      Component nameB = Component.m_237115_("taov_names." + b);
      return Component.m_237110_("taov_names.dual", new Object[]{nameA, nameB});
   }

   public static Component getPremadeShipTooltip(IslandShipdockUnit ship) {
      return getPremadeShipTooltip(ship.name, ship.namespace);
   }

   public static Component getPremadeShipTooltip(String ship, String namespace) {
      Component shipName = Component.m_237115_("ship." + namespace + "." + ship);
      return Component.m_237110_(namespace + ".tooltip.premade_ship", new Object[]{shipName});
   }
}
