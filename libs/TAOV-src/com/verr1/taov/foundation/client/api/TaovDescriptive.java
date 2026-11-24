package com.verr1.taov.foundation.client.api;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.taov.util.TaovLangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public interface TaovDescriptive<T extends Enum<?>> extends Descriptive<T> {
   @NotNull
   default Component asComponent() {
      return TaovLangUtils.nameOf(this.clazz(), (T)this.self());
   }

   default List<Component> overall() {
      return TaovLangUtils.descriptionsOf(this.clazz());
   }
}
