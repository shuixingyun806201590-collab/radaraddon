package com.verr1.taov.experimental_ai.config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class AirConfigReflection {
   private AirConfigReflection() {
   }

   static List<Field> instanceFields(Class<?> type) {
      if (type != null && type != Object.class) {
         List<Class<?>> hierarchy = new ArrayList<>();

         for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            hierarchy.add(cursor);
         }

         Collections.reverse(hierarchy);
         List<Field> fields = new ArrayList<>();

         for (Class<?> cursor : hierarchy) {
            for (Field field : cursor.getDeclaredFields()) {
               if (!field.isSynthetic() && !Modifier.isStatic(field.getModifiers())) {
                  fields.add(field);
               }
            }
         }

         return fields;
      } else {
         return List.of();
      }
   }
}
