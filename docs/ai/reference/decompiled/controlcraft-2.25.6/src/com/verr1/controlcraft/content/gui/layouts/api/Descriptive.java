package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

public interface Descriptive<T extends Enum<?>> extends ComponentLike {
   T self();

   Class<T> clazz();

   @Override
   default FormattedLabel toDescriptiveLabel() {
      return this.toUILabel().withToolTips(this.specific());
   }

   default Descriptive<T> convertTo(UnaryOperator<Style> specific, UnaryOperator<Style> title, UnaryOperator<Style> overall) {
      return Converter.convert(this, specific, title, overall);
   }

   @NotNull
   @Override
   default Component asComponent() {
      return LangUtils.nameOf(this.clazz(), this.self());
   }

   default List<Component> overall() {
      return LangUtils.descriptionsOf(this.clazz());
   }

   default List<Component> specific() {
      return LangUtils.descriptionsOf(this.clazz(), this.self());
   }

   default Component specificFlat() {
      return this.specific().stream().reduce(Component.m_237119_(), (a, b) -> a.m_6881_().m_7220_(b));
   }
}
