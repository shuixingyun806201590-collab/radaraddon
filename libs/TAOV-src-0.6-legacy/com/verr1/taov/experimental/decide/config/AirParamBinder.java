package com.verr1.taov.experimental.decide.config;

import com.verr1.taov.experimental.decide.tree.AirTreeDefinition;
import com.verr1.taov.experimental.decide.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public class AirParamBinder {
   private AirParamBinder() {
   }

   public static void bind(AirTreeDefinition definition, AirTreeConfig config) {
      bindNode(definition.root(), definition.root().id(), config);
   }

   private static void bindNode(AirTreeNodeDef nodeDef, String nodePath, AirTreeConfig config) {
      applyNodeFields(nodeDef.node(), nodePath, config);

      for (AirTreeNodeDef child : nodeDef.children()) {
         bindNode(child, nodePath + "." + child.id(), config);
      }
   }

   private static void applyNodeFields(Node node, String nodePath, AirTreeConfig config) {
      for (Field field : node.getClass().getDeclaredFields()) {
         AIParam marker = field.getAnnotation(AIParam.class);
         if (marker != null && !Modifier.isFinal(field.getModifiers())) {
            String fieldKey = marker.key().isBlank() ? field.getName() : marker.key();
            String configKey = nodePath + "." + fieldKey;
            Object rawValue = config.get(configKey).orElse(null);
            if (rawValue != null) {
               boolean previous = field.canAccess(node);

               try {
                  field.setAccessible(true);
                  Object converted = convert(rawValue, field.getType());
                  if (converted != null) {
                     field.set(node, converted);
                  }
               } catch (IllegalAccessException var16) {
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
