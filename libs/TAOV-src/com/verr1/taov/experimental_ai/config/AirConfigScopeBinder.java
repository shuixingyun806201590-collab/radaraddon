package com.verr1.taov.experimental_ai.config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

public class AirConfigScopeBinder {
   private AirConfigScopeBinder() {
   }

   public static void bind(List<AirConfigScope> scopes, AirTreeConfig config) {
      for (AirConfigScope scope : scopes) {
         bindScope(scope, config);
      }
   }

   private static void bindScope(AirConfigScope scope, AirTreeConfig config) {
      Object target = scope.target();

      for (Field field : AirConfigReflection.instanceFields(target.getClass())) {
         AIParam marker = field.getAnnotation(AIParam.class);
         if (marker != null && !Modifier.isFinal(field.getModifiers())) {
            String fieldKey = marker.key().isBlank() ? field.getName() : marker.key();
            String configKey = scope.path() + "." + fieldKey;
            Object rawValue = config.get(configKey).orElse(null);
            if (rawValue != null) {
               boolean previous = field.canAccess(target);

               try {
                  field.setAccessible(true);
                  Object converted = convert(rawValue, field.getType());
                  if (converted != null) {
                     field.set(target, converted);
                  }
               } catch (IllegalAccessException var14) {
               } finally {
                  field.setAccessible(previous);
               }
            }
         }
      }
   }

   private static Object convert(Object value, Class<?> targetType) {
      if (value == null) {
         return null;
      } else if (targetType.isInstance(value)) {
         return value;
      } else {
         if (targetType == double.class || targetType == Double.class) {
            if (value instanceof Number number) {
               return number.doubleValue();
            }

            if (value instanceof String text) {
               try {
                  return Double.parseDouble(text);
               } catch (NumberFormatException var4) {
                  return null;
               }
            }
         }

         if (targetType == int.class || targetType == Integer.class) {
            if (value instanceof Number number) {
               return number.intValue();
            }

            if (value instanceof String text) {
               try {
                  return Integer.parseInt(text);
               } catch (NumberFormatException var5) {
                  return null;
               }
            }
         }

         if (targetType == boolean.class || targetType == Boolean.class) {
            if (value instanceof Boolean) {
               return (Boolean)value;
            }

            if (value instanceof Number number) {
               return number.intValue() != 0;
            }

            if (value instanceof String text) {
               return Boolean.parseBoolean(text);
            }
         }

         return targetType == String.class ? String.valueOf(value) : null;
      }
   }
}
