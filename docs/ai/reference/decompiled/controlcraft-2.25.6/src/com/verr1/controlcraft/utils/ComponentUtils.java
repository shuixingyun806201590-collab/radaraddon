package com.verr1.controlcraft.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public class ComponentUtils {
   public static List<Component> literals(String... components) {
      ArrayList<Component> list = new ArrayList<>();

      for (String component : components) {
         list.add(Component.m_237113_(component));
      }

      return list;
   }

   public static List<Component> translatables(String... keys) {
      ArrayList<Component> list = new ArrayList<>();

      for (String key : keys) {
         list.add(Component.m_237115_(key));
      }

      return list;
   }
}
